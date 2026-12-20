package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.RitualFx;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.Random;

/**
 * 附魔台符文破封仪式（AtomLib / Skija 版，全屏舞台）。
 * <p>
 * 节奏：<b>蓄力</b>（四角基座亮起，符文沿曲线汇入；符文环逐格锁定，封印颜色一档档升级）→
 * <b>爆发</b>（捕获明光时先在紫 / 琥珀处故意停顿，再由倾斜的蜡封“砸下”；否则直接破封）→
 * <b>落定</b>（火花散开，环扩散淡出，进入 {@link WishRevealScreen} / {@link PlayScreen}）。
 * 时间轴用真实时间（1 tick = 0.05s）；音效在 {@link #uiTick()} 里按同一条时间轴触发。
 * 跳过（按钮 / 空格 / 回车 / ESC）直接结束仪式；Shift+跳过 = 全部揭晓直达展示墙。
 */
public class SummonScreen extends UiScreen {
    private static final int FADE_TICKS = 6;
    private static final int PEDESTAL_TICKS = 14;
    private static final int SEAL_LOCK_END = 42;
    private static final int UNSEAL_TICKS = 14;
    private static final int STAMP_TICKS = 28;

    private final Payloads.HubState state;
    private final int best;
    private final boolean hasRadiance;
    private final int notchCount;
    private final int stampStart;
    private final int unsealStart;
    private final int endTicks;
    private final long seed;

    private final ItemStack tableStack = new ItemStack(Items.ENCHANTING_TABLE);
    private final ItemStack closedBookStack = new ItemStack(Items.WRITABLE_BOOK);
    private final ItemStack openBookStack = new ItemStack(Items.ENCHANTED_BOOK);
    private final ItemStack lapisStack = new ItemStack(Items.LAPIS_LAZULI);
    private final ItemStack amethystStack = new ItemStack(Items.AMETHYST_SHARD);

    // 预格式化文字 / 预生成数据（不在每帧里算）
    private final String header;
    private final String skipLabel;
    private final String radianceLabel;
    private final float[][] runes = RitualFx.runes(24, 0x5EA1L);
    private final float[] moteX = new float[28], moteY = new float[28], moteSpeed = new float[28];
    private final RitualFx.Sparks sparks = new RitualFx.Sparks(120);
    private final Random rnd;

    // 布局缓存
    private float cx, cy, pedDx, pedDy;

    // 状态
    /** 仪式时间轴（tick，1 tick = 0.05s），由渲染累加。 */
    private float clock;
    private float soundPrev = -1.0F;
    private int lockedSounded;
    private boolean stampBursted, unsealBursted;
    private boolean done;
    private int sealColor = 0x8C96AA;
    private int bottomColor = 0x121522;

    public SummonScreen(Payloads.HubState state) {
        super(Component.translatable("gui.lottery.summon"));
        this.state = state;
        this.hasRadiance = state.round().hasAnyRadiance();
        int b = Tier.NONE;
        for (Draw d : state.round().draws) {
            if (d.won() && d.tier() > b) b = d.tier();
        }
        this.best = b;
        this.notchCount = Math.max(6, Math.min(12, state.round().draws.size() == 1 ? 8 : 10));
        this.stampStart = SEAL_LOCK_END;
        this.unsealStart = hasRadiance ? (stampStart + STAMP_TICKS) : (SEAL_LOCK_END + 4);
        this.endTicks = unsealStart + UNSEAL_TICKS;
        this.seed = state.round().roundId * 31L + 17L;
        this.rnd = new Random(seed);
        this.header = state.round().typeName + "  ·  " + Component.translatable("anim.lottery.rune_seal").getString();
        this.skipLabel = Component.translatable("gui.lottery.summon.skip").getString();
        this.radianceLabel = Component.translatable("gui.lottery.summon.capturing_radiance").getString();
        Random r = new Random(seed ^ 0x9E37L);
        for (int i = 0; i < moteX.length; i++) {
            moteX[i] = r.nextFloat();
            moteY[i] = r.nextFloat();
            moteSpeed[i] = 0.35F + (i % 3) * 0.15F;
        }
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
        cy = viewH() * 0.50F;
        pedDx = Math.min(118.0F, viewW() * 0.30F);
        pedDy = Math.min(72.0F, viewH() * 0.28F);
    }

    // ================================================================== 流程

    private void finish(boolean skipped) {
        if (done) return;
        done = true;
        boolean automatedDemo = Boolean.getBoolean("lottery.demo") || Boolean.getBoolean("lottery.record");
        if (skipped && shiftDown()) {
            long all = state.round().allMask();
            state.round().revealedMask = all;
            ClientPacketDistributor.sendToServer(new Payloads.HubReveal(state.round().roundId, all));
            minecraft.gui.setScreen(PlayScreen.create(state));
        } else if (state.round().michiMode && !automatedDemo) {
            minecraft.gui.setScreen(new WishRevealScreen(state));
        } else {
            minecraft.gui.setScreen(PlayScreen.create(state));
        }
    }

    /** ESC / 关闭 = 跳过仪式（不能把结果丢掉）。 */
    @Override
    public void onClose() {
        finish(true);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_SPACE || keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            finish(true);
            return true;
        }
        return super.keyPressed(event);
    }

    /** Suspenseful tier color progression across the rune seal before unsealing. */
    private int targetSealColor(float t) {
        if (hasRadiance && t >= stampStart + 5) return 0xFF7EB6;
        if (t < PEDESTAL_TICKS) return 0x8C96AA;
        float p = Mth.clamp((t - PEDESTAL_TICKS) / (SEAL_LOCK_END - PEDESTAL_TICKS), 0.0F, 1.0F);
        if (best <= 2) return p < 0.35F ? 0x8C96AA : 0x4B8BFF;
        if (best == 3) return p < 0.35F ? 0x4B8BFF : 0xB05CFF;
        if (hasRadiance) {
            // 故意的假象：停在紫 / 偏离横幅的暗琥珀，直到蜡封砸下
            return p < 0.45F ? 0x4B8BFF : (p < 0.82F ? 0xB05CFF : 0xA87C4F);
        }
        if (p < 0.32F) return 0x4B8BFF;
        if (p < 0.68F) return 0xB05CFF;
        return best >= 5 ? 0xFF4848 : 0xFFB000;
    }

    private boolean crossed(float th) {
        return soundPrev < th && clock >= th;
    }

    @Override
    protected void uiTick() {
        if (done) return;
        float cur = clock;
        if (cur >= 2 && crossed(2)) play(SoundEvents.ENCHANTMENT_TABLE_USE, 0.75F, 0.95F);
        if (crossed(6)) play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.75F, 0.9F + 6 * 0.03F);
        if (crossed(10)) play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.75F, 0.9F + 10 * 0.03F);

        if (cur >= PEDESTAL_TICKS && cur <= SEAL_LOCK_END + 1) {
            int locked = Mth.clamp((int) ((cur - PEDESTAL_TICKS) * notchCount / Math.max(1, SEAL_LOCK_END - PEDESTAL_TICKS)), 0, notchCount);
            while (lockedSounded < locked) {
                play(SoundEvents.CHISELED_BOOKSHELF_INSERT_ENCHANTED, 0.7F, 0.85F + lockedSounded * 0.06F);
                play(SoundEvents.NOTE_BLOCK_HAT, 0.35F, 1.3F + lockedSounded * 0.04F);
                lockedSounded++;
            }
            if (crossed(PEDESTAL_TICKS + 12) && best >= 3) play(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.85F, 1.05F);
            if (crossed(SEAL_LOCK_END - 4) && best >= 4 && !hasRadiance) play(SoundEvents.BEACON_ACTIVATE, 0.75F, 1.25F);
        }
        if (hasRadiance) {
            if (crossed(stampStart)) play(SoundEvents.BOOK_PAGE_TURN, 0.8F, 0.75F);
            if (crossed(stampStart + 5)) {
                play(SoundEvents.ANVIL_LAND, 0.52F, 1.35F);
                play(SoundEvents.BEACON_POWER_SELECT, 0.9F, 1.3F);
                play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8F, 1.15F);
            }
        }
        if (crossed(unsealStart)) {
            play(SoundEvents.ENCHANTMENT_TABLE_USE, 0.9F, best >= 4 ? 1.25F : 1.05F);
            if (best >= 4 && !hasRadiance) play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.7F, 1.0F);
        }
        soundPrev = cur;
        if (cur >= endTicks) finish(false);
    }

    /** 注意：参数顺序沿用旧版 (pitch, volume) 的调用习惯——这里统一为 (sound, volume, pitch)。 */
    private void play(SoundEvent sound, float volume, float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void play(net.minecraft.core.Holder<SoundEvent> sound, float volume, float pitch) {
        play(sound.value(), volume, pitch);
    }

    // ================================================================== 绘制

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        Canvas c = f.canvas();
        float dt = f.dt();
        if (!done) clock += dt * 20.0F;
        float t = clock;
        float vw = viewW(), vh = viewH();

        sealColor = RitualFx.approachColor(sealColor, targetSealColor(t), dt, 0.10F);
        int col = sealColor;
        boolean radActive = hasRadiance && t >= stampStart + 5;
        float unseal = t >= unsealStart ? Mth.clamp((t - unsealStart) / UNSEAL_TICKS, 0.0F, 1.0F) : 0.0F;
        float fade = 1.0F - unseal;

        // 背景：不透明渐变，底色随阶段平滑变化
        int botTarget = radActive ? 0x241224 : (best >= 4 && t >= SEAL_LOCK_END - 4 && !hasRadiance ? 0x221A0D : 0x121522);
        bottomColor = RitualFx.approachColor(bottomColor, botTarget, dt, 0.25F);
        float bgA = 0.97F * Mth.clamp(t / FADE_TICKS, 0.0F, 1.0F);
        UiDraw.gradient(c, new UiRect(0, 0, vw, vh), 0, UiTheme.withAlpha(0x090B12, Math.round(255 * bgA)),
                UiTheme.withAlpha(bottomColor, Math.round(255 * bgA)), true);

        drawMotes(c, t, col, vw, vh);

        // 事件：只在跨过时间点的那一帧发一次视觉爆发
        if (hasRadiance && !stampBursted && t >= stampStart + 5) {
            stampBursted = true;
            sparks.burst(rnd, cx, cy, 42, 40, 150, 1.3F, 2.6F, 0.6F, 1.1F, 0xFFFF7EB6, 0xFFFFDF70);
        }
        if (!unsealBursted && t >= unsealStart) {
            unsealBursted = true;
            sparks.burst(rnd, cx, cy, best >= 4 ? 36 : 22, 40, 130, 1.3F, 2.6F, 0.6F, 1.1F, UiTheme.opaque(col), 0xFFFFE6A0);
        }
        sparks.update(dt);

        drawSealRings(c, t, unseal, col, radActive);
        drawPedestalsAndStreams(f, c, t, fade, col);
        drawWheel(c, t, unseal, col, radActive);
        drawCenterAltar(f, c, t, unseal, col, fade);
        if (hasRadiance && t >= stampStart) drawWaxStamp(c, t - stampStart, fade);
        sparks.draw(c);

        // 破封闪光（克制：alpha ≤ 0.5，6 tick 内褪去）
        if (t >= unsealStart && t < unsealStart + 6) {
            float k = 1.0F - (t - unsealStart) / 6.0F;
            UiDraw.fill(c, 0, 0, vw, vh, 0, UiTheme.withAlpha(radActive ? 0xFFD4EC : col, Math.round(k * (best >= 4 ? 125 : 80))));
        }
        // 蜡封落下的冲击闪光
        if (hasRadiance && t >= stampStart + 5 && t < stampStart + 11) {
            float k = 1.0F - (t - stampStart - 5) / 6.0F;
            UiDraw.fill(c, 0, 0, vw, vh, 0, UiTheme.withAlpha(0xFFB8E2, Math.round(k * 80)));
        }

        // 标题与进度
        UiText.center(c, header, false, UiTheme.FS_BODY, UiTheme.alpha(UiTheme.TEXT_DIM, Math.min(1.0F, t / 8.0F)), cx, 16, vw - 40);
        float prog = Mth.clamp(t / endTicks, 0.0F, 1.0F);
        UiDraw.fill(c, 0, vh - 1.5F, vw * prog, 1.5F, 0, UiTheme.withAlpha(col, 150));

        float bw = Math.max(52.0F, UiText.width(skipLabel, true, UiTheme.FS_BODY) + 18.0F);
        UiWidgets.button(f, "skip", new UiRect(vw - bw - 10, vh - 28, bw, UiTheme.CTRL_H), skipLabel,
                UiWidgets.Kind.GHOST, !done, () -> finish(true));
    }

    private void drawMotes(Canvas c, float t, int col, float vw, float vh) {
        for (int i = 0; i < moteX.length; i++) {
            float y = (moteY[i] * vh - t * moteSpeed[i]) % vh;
            if (y < 0) y += vh;
            float a = 0.14F + 0.22F * (0.5F + 0.5F * Mth.sin(t * 0.15F + i));
            UiDraw.fill(c, moteX[i] * vw, y, 1.0F, 1.0F, 0, UiTheme.withAlpha((i % 4 == 0) ? col : 0x9AA6C4, Math.round(255 * a)));
        }
    }

    private void drawSealRings(Canvas c, float t, float unseal, int col, boolean radActive) {
        float expand = 1.0F + unseal * 0.42F;
        float fade = 1.0F - unseal * 0.85F;
        float lockedF = t < PEDESTAL_TICKS ? 0.0F
                : Mth.clamp((t - PEDESTAL_TICKS) / (SEAL_LOCK_END - PEDESTAL_TICKS), 0.0F, 1.0F) * notchCount;
        UiDraw.ring(c, cx, cy, 68.0F * expand, 1.2F, UiTheme.withAlpha(col, Math.round(fade * 150)));
        int innerCol = radActive ? 0xFFDF70 : col;
        UiDraw.ring(c, cx, cy, 44.0F * expand, 0.8F, UiTheme.withAlpha(innerCol, Math.round(fade * 90)));
        // 锁定进度弧：内环上随“逐格锁定”扫过
        if (lockedF > 0.05F && fade > 0.05F) {
            UiDraw.arc(c, cx, cy, 44.0F * expand, -90.0F, Math.min(360.0F, lockedF / notchCount * 360.0F), 2.0F,
                    UiTheme.withAlpha(innerCol, Math.round(fade * 230)));
        }
        // 外环刻度
        float rot = t * 0.5F;
        for (int i = 0; i < 36; i++) {
            double a = Math.toRadians(rot + i * 10.0);
            float r0 = 68.0F * expand + 2.0F, r1 = r0 + (i % 3 == 0 ? 4.0F : 2.0F);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            UiDraw.line(c, cx + ca * r0, cy + sa * r0, cx + ca * r1, cy + sa * r1, 0.8F,
                    UiTheme.withAlpha(col, Math.round(fade * (i % 3 == 0 ? 120 : 60))));
        }
    }

    private void drawPedestalsAndStreams(UiFrame f, Canvas c, float t, float fade, int col) {
        if (fade <= 0.05F) return;
        float[][] corners = {{cx - pedDx, cy - pedDy}, {cx + pedDx, cy - pedDy}, {cx - pedDx, cy + pedDy}, {cx + pedDx, cy + pedDy}};
        for (int i = 0; i < 4; i++) {
            float px = corners[i][0], py = corners[i][1];
            float litT = t - (2 + i * 2);
            boolean lit = litT >= 0;
            UiRect r = new UiRect(Math.round(px) - 11, Math.round(py) - 11, 22, 22);
            UiDraw.fill(c, r, 3.0F, UiTheme.withAlpha(0x141720, Math.round(fade * 200)));
            UiDraw.stroke(c, r, 3.0F, 1.0F, lit ? UiTheme.withAlpha(col, Math.round(fade * 190)) : UiTheme.withAlpha(0x383E4C, Math.round(fade * 130)));
            if (lit && litT < 8) { // 点亮时的一圈扩散
                float k = litT / 8.0F;
                UiDraw.stroke(c, r.outset(k * 6.0F), 3.0F + k * 4.0F, 1.0F, UiTheme.withAlpha(col, Math.round((1 - k) * 110 * fade)));
            }
            ItemStack icon = (i % 2 == 0) ? lapisStack : amethystStack;
            float s = lit ? 1.0F + 0.12F * (1.0F - UiMotion.clamp01(litT / 6.0F)) : 0.9F;
            f.items().addXf(icon, r.cx(), r.cy(), 16, s, 0.0F, fade * (lit ? 1.0F : 0.55F));

            if (lit && t < unsealStart) {
                float ctrlX = (px + cx) * 0.5F + (i % 2 == 0 ? -18.0F : 18.0F);
                float ctrlY = (py + cy) * 0.5F - 16.0F;
                for (int k = 0; k < 3; k++) {
                    float prog = (t * 0.045F + i * 0.21F + k * 0.33F) % 1.0F;
                    float u = 1.0F - prog;
                    float gx = u * u * px + 2 * u * prog * ctrlX + prog * prog * cx;
                    float gy = u * u * py + 2 * u * prog * ctrlY + prog * prog * cy;
                    float ga = fade * Mth.sin(prog * Mth.PI) * 0.85F;
                    if (ga > 0.06F) {
                        RitualFx.rune(c, runes[(i * 5 + k * 3 + (int) (t / 4)) % runes.length], gx, gy, 6.5F, prog * 160.0F, 0.8F,
                                UiTheme.withAlpha(col, Math.round(ga * 255)));
                    }
                }
            }
        }
    }

    private void drawWheel(Canvas c, float t, float unseal, int col, boolean radActive) {
        float expand = 1.0F + unseal * 0.45F;
        float fade = 1.0F - unseal * 0.9F;
        if (fade <= 0.05F) return;
        float outerR = 57.0F * expand;
        int glyphCount = 12;
        int locked = t < PEDESTAL_TICKS ? 0
                : Mth.clamp((int) ((t - PEDESTAL_TICKS) * notchCount / Math.max(1.0F, SEAL_LOCK_END - PEDESTAL_TICKS)), 0, notchCount);
        for (int i = 0; i < glyphCount; i++) {
            float ang = t * 0.035F + i * (Mth.TWO_PI / glyphCount);
            float gx = cx + Mth.cos(ang) * outerR, gy = cy + Mth.sin(ang) * outerR;
            boolean active = i < locked * glyphCount / Math.max(1, notchCount);
            int gc = active ? (radActive && i % 2 == 0 ? 0xFFDF70 : col) : 0x566074;
            RitualFx.rune(c, runes[(i * 2) % runes.length], gx, gy, 8.0F, ang * 57.2958F + 90.0F, active ? 1.0F : 0.8F,
                    UiTheme.withAlpha(gc, Math.round(fade * (active ? 235 : 120))));
        }
        float pipR = 35.0F * expand;
        for (int i = 0; i < notchCount; i++) {
            float ang = -t * 0.025F + i * (Mth.TWO_PI / notchCount);
            boolean isLocked = i < locked;
            int pc = isLocked ? (radActive ? 0xFFDF70 : col) : 0x3A4050;
            UiDraw.circle(c, cx + Mth.cos(ang) * pipR, cy + Mth.sin(ang) * pipR, isLocked ? 2.2F : 1.8F,
                    UiTheme.withAlpha(pc, Math.round(fade * (isLocked ? 240 : 130))));
        }
    }

    private void drawCenterAltar(UiFrame f, Canvas c, float t, float unseal, int col, float fade) {
        float bob = Mth.sin(t * 0.14F) * 2.5F;
        float bookScale = 1.65F + unseal * 0.65F;
        boolean open = t >= SEAL_LOCK_END - 4 || (hasRadiance && t >= stampStart + 5);
        // 光画在物品下方（物品永远在 Skija 之上），很淡
        float lockP = Mth.clamp((t - PEDESTAL_TICKS) / (SEAL_LOCK_END - PEDESTAL_TICKS), 0.0F, 1.0F);
        UiDraw.glow(c, cx, cy - 4, 46.0F + 8.0F * unseal, UiTheme.withAlpha(col, Math.round((0.10F + 0.10F * lockP) * 255 * (1.0F - unseal * 0.6F))));
        f.items().addXf(tableStack, cx, cy + 15.0F, 16, 1.4F, 0.0F, 1.0F);
        f.items().addXf(open ? openBookStack : closedBookStack, cx, cy - 10.0F + bob, 16, bookScale, 0.0F, 1.0F);
    }

    private void drawWaxStamp(Canvas c, float rt, float fade) {
        if (fade <= 0.05F) return;
        float st = Mth.clamp(rt / 5.0F, 0.0F, 1.0F);
        float scale = st < 1.0F ? (2.8F - 1.8F * st * st) : 1.0F;
        float a = fade * Math.min(1.0F, st * 2.0F);
        float sy = cy - 82.0F; // 放在符文环之外，物品层不会盖住它
        float bw = UiText.width(radianceLabel, true, UiTheme.FS_BODY) + 22.0F, bh = 20.0F;
        int saved = c.save();
        c.translate(cx, sy);
        c.rotate(-14.0F);
        c.scale(scale, scale);
        UiDraw.fill(c, -bw / 2 - 2, -bh / 2 - 2, bw + 4, bh + 4, 3.0F, UiTheme.withAlpha(0xFFDF70, Math.round(a * 245)));
        UiDraw.fill(c, -bw / 2, -bh / 2, bw, bh, 2.0F, UiTheme.withAlpha(0x361024, Math.round(a * 235)));
        UiDraw.stroke(c, -bw / 2 + 2, -bh / 2 + 2, bw - 4, bh - 4, 1.5F, 0.8F, UiTheme.withAlpha(0xFF7EB6, Math.round(a * 255)));
        UiText.center(c, radianceLabel, true, UiTheme.FS_BODY, UiTheme.withAlpha(0xFFF4FA, Math.round(a * 255)), 0, 0, bw - 4);
        c.restoreToCount(saved);
        if (rt >= 5.0F && rt < 14.0F) { // 落下后一圈冲击波
            float k = (rt - 5.0F) / 9.0F;
            UiDraw.ring(c, cx, sy, 14.0F + k * 70.0F, 1.4F, UiTheme.withAlpha(0xFFB8E2, Math.round((1 - k) * 150)));
        }
    }
}
