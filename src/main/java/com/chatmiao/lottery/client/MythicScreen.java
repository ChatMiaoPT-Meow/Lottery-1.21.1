package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.RitualFx;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiIcons;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Tier;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 神话降临（AtomLib / Skija 版，全屏舞台）：黑屏心跳 → 闪电裂屏 → 帷幕拉开 → 巨型物品旋转升起 → 打字机标题 + 徽章。
 * <p>
 * 节奏：<b>蓄力</b>（黑屏两声心跳，暗红脉动）→ <b>爆发</b>（锯齿裂缝向两侧撕开，帷幕拉开露出光束 / 符文环 / 上升余烬；
 * 物品弹出 + 落地冲击）→ <b>落定</b>（打字机标题、副标题、星级、徽章）。时间轴用真实时间（1 tick = 0.05s），音效在
 * {@link #uiTick()} 里按同一条时间轴触发。点击 / 空格 / 回车：未落定时直接跳到落定态，落定后进入下一件；
 * ESC / 右上「跳过」关闭整段仪式。与 {@link PlayScreen}、卡牌 / 货柜界面的 public 构造器与 {@link Entry} 保持不变。
 */
public class MythicScreen extends UiScreen {
    public static final int MYTHIC = Tier.COUNT - 1;
    private static final int BLACK = 10, CRACK = 8, OPEN = 10, RISE = 16, TEXT_START = 40, AUTO_NEXT = 110;
    private static final int JAG = 32, EMBERS = 48;

    public record Entry(Draw draw, boolean featuredUp, boolean radiance, boolean epitomizedFate) {
        public Entry(Draw draw) {
            this(draw, false, false, false);
        }
    }

    private record Badge(String text, int color, float w) {}

    private final net.minecraft.client.gui.screens.Screen returnScreen;
    private final Runnable onDone;
    private final List<Entry> entries;
    private int index;
    private boolean closing;

    // 时间轴（tick，1 tick = 0.05s），由渲染累加；音效在 uiTick 按同一时间轴触发
    private float clock;
    private float soundPrev = -1.0F;
    private int soundedTyped;

    // 预生成 / 预格式化
    private final float[] jag = new float[JAG + 1];
    private final float[] emberX = new float[EMBERS], emberSpeed = new float[EMBERS], emberOff = new float[EMBERS],
            emberSize = new float[EMBERS], emberPhase = new float[EMBERS];
    private final int[] emberAlpha = new int[EMBERS];
    private final RitualFx.Sparks sparks = new RitualFx.Sparks(60);
    private final Random rnd = new Random(0xA17C0DEL);
    private boolean landed;
    private int preparedIndex = -1;
    private float preparedVw = -1.0F;
    private String name = "";
    private String[] prefixes = new String[]{""};
    private float nameSize = 22.0F, nameW;
    private String subtitle = "";
    private String countText = "";
    private final List<Badge> badges = new ArrayList<>();
    private int settledAt = TEXT_START + 20;
    private ItemStack stack = ItemStack.EMPTY;
    private final String skipLabel;
    private final String hintText;

    private float cx, cy;

    /** Classic constructor preserved for 100% compatibility with {@link PlayScreen}. */
    public MythicScreen(PlayScreen parent, List<Draw> mythics) {
        this(parent, wrapPlain(mythics), parent::afterMythic);
    }

    public MythicScreen(net.minecraft.client.gui.screens.Screen returnScreen, List<Entry> entries, Runnable onDone) {
        super(Component.translatable("gui.lottery.mythic"));
        this.returnScreen = returnScreen;
        this.entries = entries == null ? List.of() : List.copyOf(entries);
        this.onDone = onDone;
        this.skipLabel = Component.translatable("gui.lottery.summon.skip").getString();
        this.hintText = Component.translatable("gui.lottery.mythic.continue").getString();
        Random r = new Random(1234);
        for (int i = 0; i <= JAG; i++) jag[i] = r.nextFloat() * 2.0F - 1.0F;
        for (int k = 0; k < EMBERS; k++) {
            emberX[k] = r.nextFloat();
            emberSpeed[k] = 0.8F + r.nextFloat() * 2.2F;
            emberOff[k] = r.nextFloat();
            emberSize[k] = 1.0F + r.nextInt(2);
            emberPhase[k] = r.nextFloat() * 6.28F;
            emberAlpha[k] = 120 + r.nextInt(120);
        }
    }

    private static List<Entry> wrapPlain(List<Draw> mythics) {
        List<Entry> out = new ArrayList<>(mythics.size());
        for (Draw d : mythics) out.add(new Entry(d));
        return out;
    }

    // ================================================================== 界面骨架

    @Override
    protected Size designSize() {
        return new Size(480, 270, 960, 540);
    }

    @Override
    protected boolean fullStage() {
        return true;
    }

    @Override
    protected void layout(UiRect panel) {
        cx = viewW() / 2.0F;
        cy = viewH() / 2.0F;
        preparedVw = -1.0F; // 标题字号依赖视口宽度
    }

    // ================================================================== 流程

    private int black() {
        return index == 0 ? BLACK : 2;
    }

    private Entry current() {
        return entries.get(Mth.clamp(index, 0, Math.max(0, entries.size() - 1)));
    }

    private int themeColor(Entry e, float l, int b) {
        int tier = e.draw().tier();
        if (e.radiance()) {
            // 裂缝期是偏离横幅的暗琥珀，之后反转为明光玫瑰金
            return l < b + CRACK + 3 ? 0xC88A38 : 0xFF7EB6;
        }
        if (tier >= MYTHIC) return Tier.color(MYTHIC) & 0xFFFFFF; // 经典 #FF4848 绯红
        return Tier.color(Math.max(4, tier)) & 0xFFFFFF;          // Michi 5★ 辉金
    }

    private void next() {
        if (index + 1 < entries.size()) {
            index++;
            clock = 0;
            soundPrev = -1.0F;
            soundedTyped = 0;
            landed = false;
            sparks.clear();
        } else {
            close();
        }
    }

    private void close() {
        if (closing) return;
        closing = true;
        minecraft.gui.setScreen(returnScreen);
        if (onDone != null) onDone.run();
    }

    /** ESC = 关闭整段仪式（与旧版一致）。 */
    @Override
    public void onClose() {
        close();
    }

    /** 未落定：直接到落定态（干净，不补播中间音效）；已落定：下一件。 */
    private void advance() {
        if (closing || entries.isEmpty()) return;
        if (clock < settledAt) {
            clock = settledAt;
            soundPrev = clock;
            soundedTyped = prefixes.length - 1;
            landed = true;
            sparks.clear();
        } else {
            next();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (super.mouseClicked(event, isDoubleClick)) return true;
        if (mouseButton(event) == 0) advance();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_SPACE || keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            advance();
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean crossed(float th) {
        return soundPrev < th && clock >= th;
    }

    @Override
    protected void uiTick() {
        if (closing) return;
        if (entries.isEmpty()) {
            close();
            return;
        }
        ensurePrepared();
        float l = clock;
        int b = black();
        Entry cur = current();
        if (index == 0 && crossed(2)) play(SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.6F);
        if (index == 0 && crossed(7)) play(SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.55F);
        if (crossed(b)) play(SoundEvents.LIGHTNING_BOLT_IMPACT, 0.6F, 0.7F);
        if (crossed(b + CRACK)) play(SoundEvents.END_PORTAL_SPAWN, 0.45F, 1.2F);
        if (cur.radiance() && crossed(b + CRACK + 3)) {
            play(SoundEvents.ANVIL_LAND, 0.48F, 1.35F);
            play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.45F);
        }
        if (crossed(b + CRACK + OPEN + RISE - 4)) {
            play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8F, cur.radiance() ? 1.15F : 0.9F);
            play(SoundEvents.BEACON_POWER_SELECT, 0.8F, cur.radiance() ? 1.25F : 0.7F);
        }
        if (l >= TEXT_START) {
            int typed = Mth.clamp((int) ((l - TEXT_START) / 2) + 1, 0, prefixes.length - 1);
            if (soundedTyped < typed) {
                play(SoundEvents.NOTE_BLOCK_HAT, 0.25F, 1.8F);
                soundedTyped = typed;
            }
        }
        soundPrev = l;
        if (l >= Math.max(AUTO_NEXT, settledAt + 30)) next();
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void play(net.minecraft.core.Holder<SoundEvent> sound, float volume, float pitch) {
        play(sound.value(), volume, pitch);
    }

    // ================================================================== 预格式化

    private void ensurePrepared() {
        float vw = viewW();
        if (preparedIndex == index && preparedVw == vw) return;
        Entry cur = current();
        Draw d = cur.draw();
        stack = d.prize().item();
        if (preparedIndex != index) {
            name = stack.getHoverName().getString();
            prefixes = new String[name.length() + 1];
            for (int i = 0; i <= name.length(); i++) prefixes[i] = name.substring(0, i);
            int shownTier = Math.max(0, d.tier());
            subtitle = Component.translatable("gui.lottery.mythic.subtitle", Tier.name(shownTier), d.prize().count()).getString();
            countText = (index + 1) + " / " + entries.size();
            settledAt = TEXT_START + name.length() * 2 + 8;
            badges.clear();
            addBadge(cur.radiance(), "gui.lottery.wish.badge_radiance", 0xFF5FA2);
            addBadge(cur.epitomizedFate(), "gui.lottery.wish.badge_fate", 0x2EA8C8);
            addBadge(cur.featuredUp(), "gui.lottery.wish.badge_up", 0xE69500);
        }
        float full = UiText.width(name, true, 22.0F);
        nameSize = Math.min(22.0F, 22.0F * (vw - 40.0F) / Math.max(1.0F, full));
        nameW = UiText.width(name, true, nameSize);
        preparedIndex = index;
        preparedVw = vw;
    }

    private void addBadge(boolean on, String key, int color) {
        if (!on) return;
        String s = Component.translatable(key).getString();
        badges.add(new Badge(s, color, UiText.width(s, true, UiTheme.FS_SMALL) + 10.0F));
    }

    // ================================================================== 绘制

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        Canvas c = f.canvas();
        float vw = viewW(), vh = viewH();
        UiDraw.fill(c, 0, 0, vw, vh, 0, 0xFF000000);
        if (entries.isEmpty() || closing) return;
        ensurePrepared();
        clock += f.dt() * 20.0F;
        float l = clock;
        sparks.update(f.dt());

        int b = black();
        Entry cur = current();
        Draw d = cur.draw();
        int accent = themeColor(cur, l, b);
        boolean radReversed = cur.radiance() && l >= b + CRACK + 3;

        // 心跳：黑屏里两次暗红脉动
        if (index == 0 && l < b) {
            for (int beat : new int[]{2, 7}) {
                float k = 1.0F - (l - beat) / 3.5F;
                if (l >= beat && k > 0) {
                    UiDraw.glow(c, cx, cy, 130.0F + 40.0F * (1 - k), UiTheme.withAlpha(0x8A1018, Math.round(60 * k * k + 18 * k)));
                }
            }
        }

        float open = 0.0F, openE = 0.0F;
        if (l >= b) {
            float crack = Mth.clamp((l - b) / CRACK, 0, 1);
            open = Mth.clamp((l - b - CRACK) / OPEN, 0, 1);
            openE = 1 - (1 - open) * (1 - open);
            float gapHalf = openE * vh / 2F;

            if (gapHalf > 0.5F) {
                int saved = c.save();
                UiDraw.clip(c, new UiRect(0, cy - gapHalf, vw, gapHalf * 2));
                drawRift(c, l, accent, d.tier(), radReversed, openE, vw, vh);
                c.restoreToCount(saved);
            }
            float half = vw / 2F * (1 - (1 - crack) * (1 - crack) * (1 - crack));
            float glowA = Mth.clamp(1 - open * 0.7F, 0, 1);
            int core = radReversed ? 0xFFF0D0 : (d.tier() >= MYTHIC ? 0xFFE0E0 : 0xFFF4D0);
            drawEdge(c, cy - gapHalf, half, open, glowA, accent, core);
            if (gapHalf > 0.5F) drawEdge(c, cy + gapHalf, half, open, glowA, accent, core);
        }

        // 捕获明光：裂缝中途的反转闪光
        if (cur.radiance() && l >= b + CRACK + 3 && l < b + CRACK + 8) {
            float k = 1.0F - (l - (b + CRACK + 3)) / 5.0F;
            UiDraw.fill(c, 0, 0, vw, vh, 0, UiTheme.withAlpha(0xFFC4E8, Math.round(k * 100)));
        }

        // 物品从裂缝中升起（物品永远在 Skija 之上：光画在它下方）
        float rise = Mth.clamp((l - b - CRACK - OPEN / 2F) / RISE, 0, 1);
        float landT = l - (b + CRACK + OPEN + RISE - 4);
        if (rise > 0) {
            float smax = Mth.clamp((vh * 0.70F - 30.0F - (cy - 16.0F) - 10.0F) / 8.0F, 2.0F, 6.0F);
            float s = 0.6F + (smax - 0.6F) * RitualFx.pop(rise);
            float sway = Mth.sin(l * 0.08F) * 6.0F;
            float bob = Mth.sin(l * 0.12F) * 4.0F;
            float iy = cy - 16.0F + bob;
            UiDraw.glow(c, cx, iy, 20.0F + 8.0F * s, UiTheme.withAlpha(accent, Math.round(70 * rise)));
            if (landT >= 0 && landT < 12) { // 落地冲击环
                float k = landT / 12.0F;
                UiDraw.ring(c, cx, iy, 20.0F + k * 80.0F, 1.6F, UiTheme.withAlpha(accent, Math.round((1 - k) * 170)));
            }
            f.items().addXf(stack, cx, iy, 16, s, s, sway, 1.0F, false);
        }
        if (!landed && landT >= 0) {
            landed = true;
            sparks.burst(rnd, cx, cy - 16.0F, 22, 50, 140, 1.4F, 2.6F, 0.7F, 1.2F,
                    UiTheme.opaque(accent), radReversed ? 0xFFFFDF70 : 0xFFFFE8D0);
        }
        sparks.draw(c);

        // 落地闪光（克制：≤0.6，8 tick 褪去）
        if (landT >= 0 && landT < 8) {
            float k = 1 - landT / 8;
            UiDraw.fill(c, 0, 0, vw, vh, 0, UiTheme.withAlpha(landT < 2 ? 0xFFFFFF : accent, Math.round(k * 150)));
        }

        if (l >= TEXT_START) drawTitle(c, cur, l - TEXT_START, accent, radReversed, vw, vh);

        float bw = Math.max(52.0F, UiText.width(skipLabel, true, UiTheme.FS_BODY) + 18.0F);
        UiWidgets.button(f, "skip", new UiRect(vw - bw - 10, vh - 28, bw, UiTheme.CTRL_H), skipLabel,
                UiWidgets.Kind.GHOST, true, this::close);
    }

    /** 裂缝 / 帷幕边缘：锯齿折线，随拉开逐渐拉直。 */
    private void drawEdge(Canvas c, float y, float half, float open, float glowA, int accent, int core) {
        if (half < 1.0F || glowA <= 0.01F) return;
        if (open >= 1.0F) {
            UiDraw.fill(c, cx - half, y - 1.5F, half * 2, 3.0F, 0, UiTheme.withAlpha(accent, Math.round(glowA * 100)));
            UiDraw.fill(c, cx - half, y - 0.5F, half * 2, 1.0F, 0, UiTheme.withAlpha(core, Math.round(glowA * 200)));
            return;
        }
        float amp = 4.0F * (1.0F - open);
        float px = cx - half, py = y;
        for (int i = 1; i <= JAG; i++) {
            float u = i / (float) JAG;
            float x = cx - half + 2 * half * u;
            float yy = y + jag[i] * amp * Mth.sin(u * Mth.PI);
            UiDraw.line(c, px, py, x, yy, 4.0F, UiTheme.withAlpha(accent, Math.round(glowA * 70)));
            UiDraw.line(c, px, py, x, yy, 1.2F, UiTheme.withAlpha(core, Math.round(glowA * 230)));
            px = x;
            py = yy;
        }
    }

    private void drawRift(Canvas c, float l, int accent, int tier, boolean radReversed, float openE, float vw, float vh) {
        int topBg = radReversed ? 0xFF28081C : (tier >= MYTHIC ? 0xFF2A0306 : 0xFF261504);
        int botBg = radReversed ? 0xFF54123A : (tier >= MYTHIC ? 0xFF5A0A10 : 0xFF522E08);
        UiDraw.gradient(c, new UiRect(0, 0, vw, vh), 0, topBg, botBg, true);
        // 涌动的波纹带
        for (float y = 0; y < vh; y += 6.0F) {
            float wave = Mth.sin(y * 0.045F * 2.0F + l * 0.18F) + Mth.sin(y * 0.11F * 2.0F - l * 0.07F);
            int a = (int) Mth.clamp(40 + wave * 35, 0, 140);
            UiDraw.fill(c, 0, y, vw, 3.0F, 0, UiTheme.withAlpha(accent, a / 2));
        }
        float ry = cy - 16.0F;
        float pulse = 1.0F + 0.06F * Mth.sin(l * 0.15F);
        int tint = radReversed ? 0xFFD4EC : (tier >= MYTHIC ? 0xFFB0B0 : 0xFFE8B0);
        UiDraw.glow(c, cx, ry, 150.0F * pulse, UiTheme.withAlpha(tint, 70));
        UiDraw.glow(c, cx, ry, 70.0F * pulse, UiTheme.withAlpha(tint, 50));

        int alt = radReversed ? 0xFFDF70 : 0xFFE8D8;
        RitualFx.rays(c, cx, ry, 30.0F, Math.max(vw, vh), 20, l * 0.8F, 2.0F, alt, 0.8F * openE);

        // 符文环：24 个刻点 + 一圈细点环，反向缓转
        float r = Math.min(vw, vh) * 0.30F;
        int majorCol = radReversed ? 0xFFDF70 : 0xFFF0E0;
        int saved = c.save();
        c.translate(cx, ry);
        c.scale(1.0F, 0.9F);
        UiDraw.ring(c, 0, 0, r + 8.0F, 0.8F, UiTheme.withAlpha(majorCol, Math.round(openE * 60)));
        for (int k = 0; k < 24; k++) {
            double ang = Math.toRadians(k * 15.0 - l * 1.5);
            boolean major = k % 3 == 0;
            float s = major ? 2.2F : 1.2F;
            UiDraw.circle(c, (float) Math.cos(ang) * r, (float) Math.sin(ang) * r, s,
                    UiTheme.withAlpha(major ? majorCol : accent, Math.round(openE * (major ? 230 : 140))));
        }
        c.restoreToCount(saved);

        // 上升余烬
        float span = vh + 40.0F;
        for (int k = 0; k < EMBERS; k++) {
            float y = vh + 20.0F - ((l * emberSpeed[k] + emberOff[k] * span) % span);
            float x = emberX[k] * vw + Mth.sin(l * 0.1F + emberPhase[k]) * 6.0F;
            UiDraw.fill(c, x, y, emberSize[k], emberSize[k], 0,
                    UiTheme.withAlpha(k % 3 == 0 ? alt : accent, Math.round(emberAlpha[k] * openE)));
        }
    }

    private void drawTitle(Canvas c, Entry cur, float tt, int accent, boolean radReversed, float vw, float vh) {
        Draw d = cur.draw();
        float y = vh * 0.70F;
        float nameCy = y + nameSize * 0.5F + 2.0F;
        float subCy = nameCy + nameSize * 0.5F + 12.0F;
        float pipCy = subCy + 14.0F;
        float cntCy = pipCy + 12.0F;

        // 标题底带
        float bandA = Mth.clamp(tt / 6, 0, 1);
        float top = y - 30.0F, bot = cntCy + 14.0F, mid = (top + bot) / 2;
        UiDraw.gradient(c, new UiRect(0, top, vw, mid - top), 0, 0x00000000, UiTheme.withAlpha(0x000000, Math.round(bandA * 160)), true);
        UiDraw.gradient(c, new UiRect(0, mid, vw, bot - mid), 0, UiTheme.withAlpha(0x000000, Math.round(bandA * 160)), 0x00000000, true);

        // 徽章（在标题上方依次弹出）
        if (!badges.isEmpty()) {
            float total = -4.0F;
            for (Badge bg : badges) total += bg.w + 4.0F;
            float bx = cx - total / 2;
            float by = y - 14.0F;
            for (int i = 0; i < badges.size(); i++) {
                Badge bg = badges.get(i);
                float k = RitualFx.pop((tt - 2 - i * 3) / 5.0F);
                if (k > 0.02F) {
                    int saved = c.save();
                    c.translate(bx + bg.w / 2, by);
                    c.scale(k, k);
                    UiDraw.fill(c, -bg.w / 2 - 1, -6.5F, bg.w + 2, 13.0F, 3.0F, 0xE0FFF4D0);
                    UiDraw.fill(c, -bg.w / 2, -5.5F, bg.w, 11.0F, 2.5F, UiTheme.opaque(bg.color));
                    UiText.center(c, bg.text, true, UiTheme.FS_SMALL, 0xFFFFFFFF, 0, 0, bg.w);
                    c.restoreToCount(saved);
                }
                bx += bg.w + 4.0F;
            }
        }

        // 打字机标题：按完整名字居中定位，逐字显示
        int shown = Mth.clamp((int) (tt / 2) + 1, 0, name.length());
        float nx = cx - nameW / 2;
        String part = prefixes[shown];
        UiText.left(c, part, true, nameSize, UiTheme.withAlpha((accent >> 1) & 0x7F7F7F, 255), nx + 1, nameCy + 1, nameW + 4);
        UiText.left(c, part, true, nameSize, 0xFFFFFFFF, nx, nameCy, nameW + 4);
        if (shown < name.length()) return;

        float after = tt - name.length() * 2;
        float a = Mth.clamp(after / 6, 0, 1);
        if (a <= 0.02F) return;
        float rise = (1 - UiMotion.easeOutCubic(a)) * 4.0F;
        UiText.center(c, subtitle, false, UiTheme.FS_LABEL, UiTheme.withAlpha(radReversed ? 0xFFD8EC : 0xFFE4C4, Math.round(a * 255)),
                cx, subCy + rise, vw - 40);
        int shownTier = Math.max(0, d.tier());
        int pips = shownTier + 1;
        float pw = pips * 9.0F - 2.0F;
        for (int k = 0; k < pips; k++) {
            float pk = RitualFx.pop((after - k * 1.5F) / 5.0F);
            int pipCol = (radReversed && k % 2 == 1) ? 0xFFDF70 : accent;
            UiIcons.star(c, cx - pw / 2 + 3.5F + k * 9.0F, pipCy, 8.0F * pk, UiTheme.withAlpha(pipCol, Math.round(a * 255)));
        }
        if (entries.size() > 1) {
            UiText.center(c, countText, false, UiTheme.FS_SMALL, UiTheme.withAlpha(0xFFFFFF, Math.round(a * 120)), cx, cntCy, 80);
        }
        if (after > 14 && clock >= settledAt) {
            float pulse = 0.45F + 0.35F * Mth.sin(clock * 0.2F);
            UiText.center(c, hintText, false, UiTheme.FS_BODY, UiTheme.withAlpha(0xFFFFFF, Math.round(pulse * 255)), cx, vh - 20, vw - 120);
        }
    }
}
