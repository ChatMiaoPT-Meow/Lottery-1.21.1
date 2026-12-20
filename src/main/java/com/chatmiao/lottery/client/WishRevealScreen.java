package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.RitualFx;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.logic.ScratchRound;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 祈愿单品揭晓立绘（AtomLib / Skija 版，全屏舞台）。
 * <p>
 * 在 {@link SummonScreen} 之后播放（{@code RUNE_SEAL}）。★5 / 神话先切到 {@link MythicScreen}，回来后落到立绘：
 * 收缩光环（蓄力）→ 物品弹出 + 火花 + 淡闪（爆发）→ 光带 / 星级 / 徽章依次落定。
 * 点击 / 空格 / 回车：未落定先直接到落定态，再次点击下一件，最后一件进入展示墙。
 * 时间轴用真实时间（1 tick = 0.05s），音效在 {@link #uiTick()} 按同一条时间轴触发。
 */
public class WishRevealScreen extends UiScreen {
    private static final int SILHOUETTE_TICKS = 6;
    private static final int FLASH_TICKS = 6;

    private record Badge(String text, int color, float w) {}

    private final Payloads.HubState state;
    private final ScratchRound round;
    private final PlayScreen.Source source;
    private int index = 0;
    private boolean finished = false;
    private long mythicPlayedMask = 0L;
    private boolean pendingMythicOpen = false;

    // 时间轴
    private float clock;
    private float soundPrev = -1.0F;
    private int starsSounded = 0;
    private boolean impactSounded = false;

    // 预生成 / 预格式化（换件时重建，不在每帧里算）
    private int builtIndex = -1;
    private String progressText = "";
    private String titleText = "";
    private float titleSize = 14.0F;
    private final List<Badge> badges = new ArrayList<>();
    private List<Component> tooltipLines = List.of();
    private Component byproductLine;
    private float byproductW;
    private ItemStack byproductStack = ItemStack.EMPTY;
    private final String skipLabel, skip3Label, hintNext, hintSummary, emptyText;
    private final float[] dustX = new float[48], dustY = new float[48];
    private final RitualFx.Sparks sparks = new RitualFx.Sparks(64);
    private final Random rnd = new Random();
    private int bgBottom = 0x0A0C14;

    private float cx, cy;

    public WishRevealScreen(Payloads.HubState state) {
        super(Component.translatable("gui.lottery.wish.title"));
        this.state = state;
        this.round = state.round();
        this.source = PlayScreen.Source.of(state);
        this.skipLabel = Component.translatable("gui.lottery.summon.skip").getString();
        this.skip3Label = Component.translatable("gui.lottery.wish.skip_3star").getString();
        this.hintNext = Component.translatable("gui.lottery.wish.click_next").getString();
        this.hintSummary = Component.translatable("gui.lottery.wish.click_summary").getString();
        this.emptyText = Component.translatable("gui.lottery.cards.empty").getString();
        Random r = new Random(round.roundId * 97L + 13);
        for (int i = 0; i < dustX.length; i++) {
            dustX[i] = r.nextFloat();
            dustY[i] = r.nextFloat();
        }
        prepareCurrentItem();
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
        cy = viewH() * 0.45F;
        builtIndex = -1; // 标题字号依赖视口宽度
    }

    // ================================================================== 流程

    private boolean qualifiesForMythicEntrance(int idx) {
        if (!round.rareEffect || idx < 0 || idx >= round.draws.size() || idx >= 64) return false;
        if ((mythicPlayedMask & (1L << idx)) != 0L) return false;
        Draw d = round.draws.get(idx);
        int threshold = round.michiMode ? 4 : MythicScreen.MYTHIC;
        return d.won() && d.tier() >= threshold;
    }

    private void launchMythicForCurrent() {
        Draw d = currentDraw();
        mythicPlayedMask |= (1L << index);
        MythicScreen.Entry entry = new MythicScreen.Entry(
                d, round.isUpWon(index), round.isRadiance(index), round.isFate(index));
        Minecraft mc = minecraft != null ? minecraft : Minecraft.getInstance();
        mc.gui.setScreen(new MythicScreen(this, List.of(entry), () -> {
            clock = SILHOUETTE_TICKS;
            soundPrev = clock;
            triggerImpact();
        }));
    }

    private Draw currentDraw() {
        return index >= 0 && index < round.draws.size() ? round.draws.get(index) : Draw.EMPTY;
    }

    private int starCount(int tier) {
        if (tier < 0) return 0;
        if (tier <= 2) return 3;
        if (tier == 3) return 4;
        if (tier == 4) return 5;
        return 6;
    }

    private int themeColor(int idx) {
        if (round.isRadiance(idx)) return 0xFF7EB6;
        Draw d = idx < round.draws.size() ? round.draws.get(idx) : Draw.EMPTY;
        if (!d.won()) return 0x6A7080;
        if (d.tier() <= 2) return 0x4B9BFF;
        if (d.tier() == 3) return 0xB86BFF;
        if (d.tier() == 4) return 0xFFC238;
        return 0xFF4858;
    }

    private void prepareCurrentItem() {
        clock = 0;
        soundPrev = -1.0F;
        starsSounded = 0;
        impactSounded = false;
        builtIndex = -1;
        sparks.clear();
        if (index < round.draws.size() && index < 64) {
            ClientPacketDistributor.sendToServer(new Payloads.HubReveal(round.roundId, 1L << index));
            round.revealedMask |= (1L << index) & round.allMask();
        }
        if (qualifiesForMythicEntrance(index)) {
            if (minecraft != null) {
                launchMythicForCurrent();
            } else {
                pendingMythicOpen = true;
            }
            return;
        }
        if (minecraft != null) {
            play(SoundEvents.BOOK_PAGE_TURN, 1.15F, 0.55F);
        }
    }

    /** 换件 / 改窗口后重建文字与徽章。 */
    private void buildView() {
        builtIndex = index;
        Draw d = currentDraw();
        progressText = (index + 1) + " / " + round.draws.size() + "  ·  " + round.typeName;
        badges.clear();
        if (round.isRadiance(index)) addBadge("gui.lottery.wish.badge_radiance", 0xFF5FA2);
        if (round.isFate(index)) addBadge("gui.lottery.wish.badge_fate", 0x2EA8C8);
        if (round.isUpWon(index)) addBadge("gui.lottery.wish.badge_up", 0xE69500);
        if (source.isNew(index)) addBadge("gui.lottery.summary.new", 0xE04A2C);
        byproductLine = null;
        byproductStack = ItemStack.EMPTY;
        tooltipLines = List.of();
        titleText = "";
        if (!d.won()) return;
        ItemStack st = d.prize().item();
        titleText = st.getHoverName().getString() + (d.prize().count() > 1 ? " ×" + d.prize().count() : "");
        float full = UiText.width(titleText, true, 15.0F);
        float max = viewW() - 60.0F;
        titleSize = full > max ? Math.max(9.0F, 15.0F * max / full) : 15.0F;
        if (minecraft != null) tooltipLines = Screen.getTooltipFromItem(minecraft, st);
        if (!round.byproducts.isEmpty()) {
            Prize bp = d.tier() >= 3 ? round.byproducts.get(0) : round.byproducts.get(round.byproducts.size() - 1);
            if (bp != null) {
                int amt = d.tier() >= 4 ? 10 : d.tier() == 3 ? 2 : 15;
                byproductStack = bp.item();
                byproductLine = Component.translatable("gui.lottery.wish.byproduct", bp.item().getHoverName(), amt);
                byproductW = UiText.width(byproductLine.getString(), false, UiTheme.FS_SMALL) + 30.0F;
            }
        }
    }

    private void addBadge(String key, int color) {
        String s = Component.translatable(key).getString();
        badges.add(new Badge(s, color, UiText.width(s, true, UiTheme.FS_SMALL) + 10.0F));
    }

    private void nextItem() {
        if (finished) return;
        if (clock < SILHOUETTE_TICKS) {
            clock = SILHOUETTE_TICKS;
            soundPrev = clock;
            triggerImpact();
            return;
        }
        if (index + 1 < round.draws.size()) {
            index++;
            prepareCurrentItem();
        } else {
            finishToWall();
        }
    }

    private void skipLowRarity() {
        if (finished) return;
        while (index + 1 < round.draws.size()) {
            index++;
            if (index < 64) round.revealedMask |= (1L << index) & round.allMask();
            Draw d = round.draws.get(index);
            if (d.won() && d.tier() >= 3) {
                ClientPacketDistributor.sendToServer(new Payloads.HubReveal(round.roundId, round.revealedMask));
                prepareCurrentItem();
                return;
            }
        }
        skipAll();
    }

    private void skipAll() {
        if (finished) return;
        finishToWall();
    }

    private void finishToWall() {
        if (finished) return;
        finished = true;
        long all = round.allMask();
        round.revealedMask = all;
        ClientPacketDistributor.sendToServer(new Payloads.HubReveal(round.roundId, all));
        minecraft.gui.setScreen(PlayScreen.create(state));
    }

    private void triggerImpact() {
        if (impactSounded) return;
        impactSounded = true;
        Draw d = currentDraw();
        int c = themeColor(index);
        int tier = d.tier();
        int burstCount = tier >= 4 ? 40 : tier == 3 ? 26 : 14;
        if (d.won()) {
            sparks.burst(rnd, cx, cy, burstCount, 40, tier >= 4 ? 150 : 110, 1.4F, 2.6F, 0.5F, 1.0F,
                    UiTheme.opaque(c), round.isRadiance(index) ? 0xFFFFDF70 : 0xFFFFFFFF);
        }
        if (minecraft == null) return;
        if (round.isRadiance(index)) {
            play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.15F, 0.8F);
            play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.0F);
        } else if (tier >= 4) {
            play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 0.7F);
            play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.05F, 0.95F);
        } else if (tier == 3) {
            play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.1F, 1.0F);
            play(SoundEvents.NOTE_BLOCK_CHIME, 1.2F, 0.8F);
        } else if (d.won()) {
            play(SoundEvents.NOTE_BLOCK_CHIME, 0.95F, 0.65F);
        } else {
            play(SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.4F);
        }
    }

    @Override
    protected void uiTick() {
        if (finished) return;
        if (pendingMythicOpen && minecraft != null) {
            pendingMythicOpen = false;
            launchMythicForCurrent();
            return;
        }
        if (soundPrev < SILHOUETTE_TICKS && clock >= SILHOUETTE_TICKS) triggerImpact();
        if (clock > SILHOUETTE_TICKS) {
            int stars = starCount(currentDraw().tier());
            int targetSounded = Mth.clamp((int) ((clock - SILHOUETTE_TICKS) / 2), 0, stars);
            while (starsSounded < targetSounded) {
                play(SoundEvents.NOTE_BLOCK_PLING, 1.0F, 0.45F + starsSounded * 0.14F);
                starsSounded++;
            }
        }
        soundPrev = clock;
    }

    @Override
    public void onClose() {
        skipAll();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (super.mouseClicked(event, isDoubleClick)) return true;
        if (mouseButton(event) == 0) {
            nextItem();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_SPACE || keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            nextItem();
            return true;
        }
        return super.keyPressed(event);
    }

    /** 注意参数顺序 (sound, volume, pitch)。 */
    private void play(SoundEvent sound, float volume, float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
        }
    }

    private void play(net.minecraft.core.Holder<SoundEvent> sound, float volume, float pitch) {
        play(sound.value(), volume, pitch);
    }

    // ================================================================== 绘制

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        if (finished) return;
        if (builtIndex != index) buildView();
        Canvas c = f.canvas();
        float dt = f.dt();
        float vw = viewW(), vh = viewH();
        if (!pendingMythicOpen) clock += dt * 20.0F;
        float t = clock;
        Draw d = currentDraw();
        int col = themeColor(index);
        boolean isRad = round.isRadiance(index);

        // 背景：不透明渐变，底色随当前件平滑变化
        int darkBottom = ((col >> 16 & 0xFF) / 6 << 16) | ((col >> 8 & 0xFF) / 6 << 8) | ((col & 0xFF) / 6);
        bgBottom = RitualFx.approachColor(bgBottom, darkBottom, dt, 0.18F);
        UiDraw.gradient(c, new UiRect(0, 0, vw, vh), 0, 0xFF0A0C14, UiTheme.opaque(bgBottom), true);
        for (int i = 0; i < dustX.length; i++) {
            float tw = 0.5F + 0.5F * Mth.sin(elapsed() * 2.8F + i);
            float sz = i % 9 == 0 ? 2.0F : 1.0F;
            UiDraw.fill(c, dustX[i] * vw, dustY[i] * vh, sz, sz, 0, UiTheme.withAlpha(0xE8ECFA, Math.round(30 + 90 * tw)));
        }

        UiText.left(c, progressText, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, 12, 16, vw * 0.5F);

        float iS = Mth.clamp(vh / 80.0F, 2.2F, 4.2F); // 物品放大倍数（16 单位基准）
        float after = t - SILHOUETTE_TICKS;

        if (t < SILHOUETTE_TICKS) {
            // 蓄力：光环向中心收缩
            float p = t / SILHOUETTE_TICKS;
            UiDraw.ring(c, cx, cy, (1 - p) * 62 + 20, 1.2F, UiTheme.withAlpha(col, Math.round(60 + 110 * p)));
            UiDraw.circle(c, cx, cy, 3 + 5 * p, UiTheme.withAlpha(col, Math.round(60 + 140 * p)));
        } else {
            float expand = Mth.clamp(after / 5.0F, 0, 1);
            float sashH = 54.0F * expand;
            UiDraw.fill(c, 0, cy - sashH / 2, vw, sashH, 0, UiTheme.withAlpha(col, 0x38));
            UiDraw.fill(c, 0, cy - sashH / 2, vw, 1.5F, 0, UiTheme.withAlpha(isRad ? 0xFFDF70 : col, 0xB8));
            UiDraw.fill(c, 0, cy + sashH / 2 - 1.5F, vw, 1.5F, 0, UiTheme.withAlpha(col, 0xB8));
            if (d.won() && d.tier() >= 3) {
                int rays = d.tier() >= 4 ? 14 : 10;
                RitualFx.rays(c, cx, cy, 18.0F, (d.tier() >= 4 ? 88.0F : 60.0F) * expand, rays,
                        elapsed() * (isRad ? 36.0F : 18.0F), 3.0F, col, 0.6F);
            }
        }

        if (d.won()) {
            if (t >= SILHOUETTE_TICKS) {
                float over = RitualFx.pop(Mth.clamp(after / 6.0F, 0, 1));
                float s = iS * (0.55F + 0.45F * over);
                UiDraw.glow(c, cx, cy, 14.0F * iS, UiTheme.withAlpha(col, 60));
                f.items().addXf(d.prize().item(), cx, cy, 16, s, 0.0F, 1.0F);
                drawInfo(f, c, d, col, isRad, after, iS, vw);
            }
        } else if (t >= SILHOUETTE_TICKS) {
            UiText.center(c, emptyText, false, UiTheme.FS_LABEL, UiTheme.TEXT_DIM, cx, cy, vw - 40);
        }

        sparks.update(dt);
        sparks.draw(c);

        if (t >= SILHOUETTE_TICKS && t < SILHOUETTE_TICKS + FLASH_TICKS) {
            float k = 1 - (t - SILHOUETTE_TICKS) / FLASH_TICKS;
            UiDraw.fill(c, 0, 0, vw, vh, 0, UiTheme.withAlpha(isRad ? 0xFFCCE8 : 0xFFFFFF, Math.round(k * (d.tier() >= 4 ? 110 : 70))));
        }

        String hint = index + 1 < round.draws.size() ? hintNext : hintSummary;
        UiText.center(c, hint, false, UiTheme.FS_BODY, UiTheme.withAlpha(0xFFFFFF, 130), cx, vh - 20, vw - 220);

        float bw = Math.max(52.0F, UiText.width(skipLabel, true, UiTheme.FS_BODY) + 18.0F);
        float x = vw - bw - 10;
        UiWidgets.button(f, "skip", new UiRect(x, 10, bw, UiTheme.CTRL_H), skipLabel,
                UiWidgets.Kind.GHOST, true, this::skipAll);
        if (round.draws.size() > 1) {
            float bw2 = Math.max(60.0F, UiText.width(skip3Label, true, UiTheme.FS_BODY) + 18.0F);
            UiWidgets.button(f, "skip3", new UiRect(x - bw2 - 6, 10, bw2, UiTheme.CTRL_H), skip3Label,
                    UiWidgets.Kind.GHOST, true, this::skipLowRarity);
        }
    }

    private void drawInfo(UiFrame f, Canvas c, Draw d, int col, boolean isRad, float after, float iS, float vw) {
        float infoY = cy + 8.0F * iS + 14.0F;
        float a = Mth.clamp(after / 5.0F, 0, 1);
        UiText.center(c, titleText, true, titleSize, UiTheme.withAlpha(0xFFFFFF, Math.round(255 * a)), cx, infoY, vw - 40);

        // 星级（字体子集没有 ★，用路径画）
        int stars = starCount(d.tier());
        int shown = Mth.clamp((int) (after / 1.8F) + 1, 0, stars);
        int starCol = isRad ? 0xFF9AD5 : (d.tier() >= 4 ? 0xFFD447 : d.tier() == 3 ? 0xD28CFF : 0x6BB5FF);
        float gap = 15.0F;
        float sx = cx - (stars - 1) * gap / 2.0F;
        for (int i = 0; i < stars; i++) {
            drawStar(c, sx + i * gap, infoY + 19.0F, 6.0F, i < shown ? UiTheme.opaque(starCol) : UiTheme.withAlpha(starCol, 55));
        }

        // 徽章
        if (!badges.isEmpty()) {
            float total = -4.0F;
            for (Badge b : badges) total += b.w + 4.0F;
            float bx = cx - total / 2.0F, by = cy - 52.0F;
            for (Badge b : badges) {
                UiDraw.fill(c, bx, by, b.w, 13.0F, 3.0F, UiTheme.opaque(b.color));
                UiDraw.stroke(c, bx, by, b.w, 13.0F, 3.0F, 1.0F, UiTheme.withAlpha(0xFFFFFF, 200));
                UiText.center(c, b.text, true, UiTheme.FS_SMALL, 0xFFFFFFFF, bx + b.w / 2.0F, by + 6.5F, b.w);
                bx += b.w + 4.0F;
            }
        }

        // 副产物
        if (byproductLine != null) {
            float bpx = cx - byproductW / 2.0F, bpy = infoY + 34.0F;
            UiDraw.fill(c, bpx, bpy, byproductW, 20.0F, 4.0F, UiTheme.withAlpha(0x181C28, 0xB0));
            f.items().add(byproductStack, bpx + 3.0F, bpy + 2.0F, 16);
            UiText.left(c, byproductLine.getString(), false, UiTheme.FS_SMALL, 0xFFE0E6F0, bpx + 24.0F, bpy + 10.0F, byproductW - 26.0F);
        }

        // 悬停物品：完整物品提示
        if (!tooltipLines.isEmpty() && f.hover(new UiRect(cx - 8.0F * iS, cy - 8.0F * iS, 16.0F * iS, 16.0F * iS))) {
            f.tooltip(tooltipLines.toArray(new Component[0]));
        }
    }

    private static void drawStar(Canvas c, float x, float y, float r, int color) {
        try (PathBuilder pb = new PathBuilder()) {
            for (int i = 0; i < 10; i++) {
                double ang = -Math.PI / 2 + i * Math.PI / 5;
                float rr = (i & 1) == 0 ? r : r * 0.42F;
                float px = x + (float) Math.cos(ang) * rr, py = y + (float) Math.sin(ang) * rr;
                if (i == 0) pb.moveTo(px, py); else pb.lineTo(px, py);
            }
            pb.closePath();
            try (Path p = pb.detach()) {
                UiDraw.path(c, p, color);
            }
        }
    }
}
