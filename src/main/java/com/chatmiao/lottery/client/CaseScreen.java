package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.logic.Roller;
import com.chatmiao.lottery.logic.ScratchRound;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 开箱转盘. A charged vault chest covers the reels; "开启" (click / Space) shakes it harder and harder and bursts it open,
 * then up to 10 vertical reels fly with staggered starts, overshoot a little and settle onto the pointer line. Rare
 * reels crawl over the last tiles. The strips come from the server; the client only animates (all timing in seconds).
 * Reel items are only registered while the reels are visible (the chest hides them because items draw above Skija).
 */
public class CaseScreen extends PlayScreen {
    private static final int RARE_TIER = 3;
    private static final float START_POS = 4.5F;
    private static final float GAP = 5, LABEL_H = 22, BANNER_H = 12;
    private static final float STAGGER_S = 0.26F, RARE_EXTRA_S = 1.1F, BUILDUP_FROM = 0.55F;
    private static final float OPEN_S = 0.85F, EFFECT_S = 1.0F, SHINE_S = 0.45F, FLASH_S = 0.25F, SETTLE_S = 0.3F;

    // set in onNewRound (called from the super constructor): no field initializers for these
    private int reelCount, lastTickN;
    private float[] startAt, stopAt, effectStart, jitter, overshoot;
    private int[] lastTile;
    private boolean[] chimed;
    private String[] bannerStr;
    private float openStart, flashStart, lastTickSound;
    private String lostLabel, hint, openLabel, skipLabel, openingLabel;
    private ItemStack chest;

    private float colW, tileSize, tileH, winH, winY, reelsX0, reelsW;
    private int rowsShown;
    private UiRect stage = UiRect.EMPTY;
    private final Runnable stageAct = this::stageClick, skipAct = this::skipSpin, openAct = this::spin;

    public CaseScreen(Source source, ScratchRound round) {
        super(source, round);
    }

    @Override
    protected void onNewRound() {
        reelCount = round.reels.length;
        startAt = new float[reelCount];
        stopAt = new float[reelCount];
        effectStart = new float[reelCount];
        jitter = new float[reelCount];
        overshoot = new float[reelCount];
        lastTile = new int[reelCount];
        chimed = new boolean[reelCount];
        bannerStr = new String[reelCount];
        for (int i = 0; i < reelCount; i++) {
            startAt[i] = NEVER;
            stopAt[i] = isRevealed(i) ? NEVER / 2 : NEVER;
            effectStart[i] = NEVER;
            jitter[i] = (rnd.nextFloat() - 0.5F) * 0.7F;
            overshoot[i] = 0.22F + rnd.nextFloat() * 0.25F;
            Draw d = i < round.draws.size() ? round.draws.get(i) : Draw.EMPTY;
            bannerStr[i] = (round.isRadiance(i) ? Component.translatable("gui.lottery.wish.badge_radiance")
                    : round.isUpWon(i) ? Component.translatable("gui.lottery.wish.badge_up") : Tier.name(d.tier())).getString();
        }
        openStart = NEVER;
        flashStart = NEVER;
        lastTickSound = NEVER;
        lostLabel = Component.translatable("gui.lottery.case.empty").getString();
        hint = Component.translatable("gui.lottery.case.hint").getString();
        openLabel = Component.translatable("gui.lottery.case.open").getString();
        skipLabel = Component.translatable("gui.lottery.case.skip").getString();
        openingLabel = Component.translatable("gui.lottery.case.opening").getString();
        chest = new ItemStack(Items.CHEST);
    }

    @Override
    protected Component buildTitle() {
        return Component.translatable("gui.lottery.case.title", round.typeName);
    }

    @Override
    protected Size designSize() {
        int n = Math.max(1, reelCount);
        float pw = Math.max(300, n * 34 + (n - 1) * GAP + 40);
        return new Size(pw, 250, pw + 200, 310);
    }

    private Draw draw(int i) {
        return i < round.draws.size() ? round.draws.get(i) : Draw.EMPTY;
    }

    private boolean rare(int i) {
        Draw d = draw(i);
        return round.rareEffect && d.won() && d.tier() >= RARE_TIER;
    }

    private boolean opening() {
        return openStart > NEVER && now() - openStart < OPEN_S && !anyStarted();
    }

    private boolean anyStarted() {
        for (int i = 0; i < reelCount; i++) if (startAt[i] > NEVER) return true;
        return false;
    }

    /** The chest still covers the reels (idle or opening). */
    private boolean chestUp() {
        return !finished && !anyStarted();
    }

    private boolean spinning() {
        for (int i = 0; i < reelCount; i++) if (startAt[i] > NEVER && !isRevealed(i)) return true;
        return false;
    }

    @Override
    protected void layoutPlay(UiRect area) {
        int n = Math.max(1, reelCount);
        colW = Mth.clamp((area.w() - (n - 1) * GAP - 8) / n, 24, 42);
        reelsW = n * colW + (n - 1) * GAP;
        reelsX0 = area.cx() - reelsW / 2;
        tileSize = Math.max(18, colW - 6);
        tileH = tileSize + 3;
        float avail = area.h() - BANNER_H - LABEL_H - 8;
        rowsShown = Mth.clamp((int) (avail / tileH), 3, 5);
        if (rowsShown % 2 == 0) rowsShown--;
        winH = rowsShown * tileH + 4;
        float total = BANNER_H + winH + 4 + LABEL_H;
        winY = area.y() + Math.max(0, (area.h() - total) / 2) + BANNER_H;
        stage = new UiRect(reelsX0 - 4, winY, reelsW + 8, winH);
    }

    private float reelX(int i) {
        return reelsX0 + i * (colW + GAP);
    }

    private float pointerY() {
        return winY + winH / 2;
    }

    // ------------------------------------------------------------------ actions

    private void stageClick() {
        if (waiting || finished) return;
        if (opening()) {
            openStart = now() - OPEN_S; // skip the charge-up
        } else if (spinning()) {
            skipSpin();
        } else if (openStart <= NEVER) {
            spin();
        }
    }

    private void spin() {
        if (openStart > NEVER || waiting || finished) return;
        openStart = now();
        play(SoundEvents.CHEST_LOCKED, 1.0F, 0.6F);
    }

    private void startReels() {
        float now = now();
        int k = 0;
        for (int i = 0; i < reelCount; i++) {
            if (isRevealed(i) || startAt[i] > NEVER) continue;
            startAt[i] = now + k * 0.09F;
            k++;
        }
        flashStart = now;
        play(SoundEvents.CHEST_OPEN, 1.1F, 0.8F);
        play(SoundEvents.FIREWORK_ROCKET_BLAST, 1.2F, 0.5F);
        burstAt(reelsX0 + reelsW / 2 - 30, winY + winH / 2 - 20, 60, 40, 40, 0xFFC94A);
    }

    private void skipSpin() {
        for (int i = 0; i < reelCount; i++) if (!isRevealed(i)) stop(i);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if ((keyCode == InputConstants.KEY_SPACE || keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && !finished) {
            stageClick();
            return true;
        }
        return super.keyPressed(event);
    }

    private float duration(int i) {
        return round.spinSeconds + i * STAGGER_S + (rare(i) ? RARE_EXTRA_S : 0);
    }

    private float progress(int i, float now) {
        if (isRevealed(i) || startAt[i] <= NEVER || now < startAt[i]) return -1;
        return Mth.clamp((now - startAt[i]) / duration(i), 0, 1);
    }

    private float position(int i, float now) {
        float target = Roller.REEL_STOP + jitter[i];
        if (isRevealed(i)) return target;
        float p = progress(i, now);
        if (p < 0) return START_POS;
        float over = overshoot[i];
        float settle = rare(i) ? 0.80F : 0.86F;
        if (p < settle) {
            float q = p / settle;
            float eased = rare(i) ? 1 - (float) Math.pow(1 - q, 4) : 1 - (1 - q) * (1 - q) * (1 - q);
            return START_POS + (target + over - START_POS) * eased;
        }
        float q = (p - settle) / (1 - settle);
        return target + over - over * (q * q * (3 - 2 * q));
    }

    private void stop(int i) {
        if (isRevealed(i)) return;
        Draw d = draw(i);
        float x = reelX(i), py = pointerY(), now = now();
        stopAt[i] = now;
        if (rare(i)) {
            effectStart[i] = now;
            burstAt(x - 6, py - tileH, colW + 12, tileH * 2, 40 + d.tier() * 12, Tier.color(d.tier()));
            burstAt(x, py - tileH / 2.0, colW, tileH, 16, 0xFFFFFF);
            if (d.tier() >= 4) {
                flashStart = now;
                play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 0.6F);
                play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 1.0F);
            } else {
                play(SoundEvents.PLAYER_LEVELUP, 1.4F, 0.6F);
                play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
            }
        } else {
            burstAt(x, py - tileH / 2.0, colW, tileH, d.won() ? 10 + d.tier() * 4 : 3, Tier.color(d.tier()));
            if (!d.won()) {
                play(SoundEvents.NOTE_BLOCK_BASS, 0.7F, 0.6F);
            } else if (d.tier() >= 4) {
                play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 0.5F);
            } else if (d.tier() >= 2) {
                play(SoundEvents.NOTE_BLOCK_CHIME, 1.2F, 0.8F);
            } else {
                play(SoundEvents.NOTE_BLOCK_PLING, 1.4F, 0.6F);
            }
        }
        markRevealed(1L << i);
    }

    @Override
    protected void playTick() {
        float now = now();
        lastTickN++;
        if (source.hub() && round.michiMode && openStart <= NEVER && !finished && !waiting && now > 0.45F) spin();
        if (openStart > NEVER && !finished && !anyStarted()) {
            float t = now - openStart;
            if (t < OPEN_S && lastTickN % 3 == 0) play(SoundEvents.NOTE_BLOCK_SNARE, 0.8F + t * 0.8F, 0.4F);
            if (t >= OPEN_S) startReels();
        }
        boolean crossed = false;
        for (int i = 0; i < reelCount; i++) {
            if (startAt[i] > NEVER && !isRevealed(i) && now - startAt[i] >= duration(i)) {
                stop(i);
                continue;
            }
            float p = progress(i, now);
            if (p < 0) continue;
            int tile = Math.round(position(i, now));
            if (tile != lastTile[i]) {
                lastTile[i] = tile;
                crossed = true;
            }
            if (p >= BUILDUP_FROM && rare(i)) {
                int color = round.isRadiance(i) ? 0xFF7EB6 : Tier.color(draw(i).tier());
                if (!chimed[i]) {
                    chimed[i] = true;
                    play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1.0F);
                    play(SoundEvents.BEACON_ACTIVATE, 1.6F, 0.4F);
                }
                if (lastTickN % 3 == 0) burstAt(reelX(i), winY + winH - 4, colW, 4, 2 + (int) (p * 4), color);
            }
        }
        if (crossed && now - lastTickSound > 0.045F) {
            lastTickSound = now;
            play(SoundEvents.NOTE_BLOCK_HAT, 1.6F, 0.35F);
        }
    }

    @Override
    protected String hintLine() {
        return chestUp() && openStart <= NEVER ? hint : null;
    }

    @Override
    protected float flashAlpha() {
        float age = now() - flashStart;
        return age < 0 || age > FLASH_S ? 0 : 1 - age / FLASH_S;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void drawPlay(UiFrame f, UiRect area) {
        Canvas c = f.canvas();
        float now = now();
        boolean covered = chestUp();
        if (!waiting && !finished) f.input().add("case.stage", stage, stageAct);

        // pointer line under everything
        float py = pointerY();
        if (!covered) {
            UiDraw.hairline(c, reelsX0 - 6, py, reelsW + 12, 1, 0x90FFC94A);
            UiDraw.circle(c, reelsX0 - 7, py, 2.4F, 0xFFFFC94A);
            UiDraw.circle(c, reelsX0 + reelsW + 7, py, 2.4F, 0xFFFFC94A);
        }
        for (int i = 0; i < reelCount; i++) drawReel(f, i, now, covered);
        if (covered) drawChest(f, now);
        for (int i = 0; i < reelCount; i++) drawRareReveal(f, i, now);
    }

    private void drawChest(UiFrame f, float now) {
        Canvas c = f.canvas();
        float t = openStart > NEVER ? Mth.clamp((now - openStart) / OPEN_S, 0, 1) : 0;
        UiRect veil = stage.inset(2);
        UiDraw.fill(c, veil, UiTheme.R_MD, 0xEE101216);
        int tc = 0xFF000000 | TicketColors.of(round.typeId);
        pillar(f, new UiRect(veil.cx() - 28, veil.y(), 56, veil.h()), tc & 0xFFFFFF, 0.15F + t * 0.6F);
        UiDraw.glow(c, veil.cx(), veil.cy(), 30 + t * 22, UiTheme.withAlpha(tc & 0xFFFFFF, (int) (40 + 90 * t)));
        float idle = (float) Math.sin(now * 2.2F) * 0.04F;
        float shake = openStart > NEVER ? (float) Math.sin(now * 55) * 1.8F * t * t : 0;
        float scale = Math.min(3.0F, Math.min(veil.h() / 24F, veil.w() / 24F)) * (1 + idle + (t > 0.85F ? (t - 0.85F) * 3.2F : 0));
        f.items().addXf(chest, veil.cx() + shake, veil.cy(), UiTheme.ICON_ITEM, scale, shake * 2.5F, 1);
        if (openStart > NEVER) UiText.center(c, openingLabel, false, UiTheme.FS_SMALL, 0xFFFFE6A0, veil.cx(), veil.b() - 8, veil.w());
    }

    private void drawReel(UiFrame f, int i, float now, boolean covered) {
        Canvas c = f.canvas();
        float x = reelX(i), py = pointerY();
        UiRect win = new UiRect(x, winY, colW, winH);
        Draw d = draw(i);
        boolean stopped = isRevealed(i);
        float p = progress(i, now);
        int border = 0xFF3A4150;
        if (rare(i) && p >= BUILDUP_FROM) {
            float k = (p - BUILDUP_FROM) / (1 - BUILDUP_FROM);
            float pulse = 0.5F + 0.5F * (float) Math.sin(now * (6 + k * 12));
            int rgb = round.isRadiance(i) ? 0xFF7EB6 : Tier.color(d.tier());
            int a = Mth.clamp((int) ((0.3F + 0.6F * k) * (0.45F + 0.55F * pulse) * 255), 0, 255);
            UiDraw.glow(c, win.cx(), win.cy(), winH * 0.62F, UiTheme.withAlpha(rgb, a / 3));
            border = UiTheme.withAlpha(rgb, 255);
        }
        UiDraw.fill(c, win, UiTheme.R_SM, 0xFF14161A);
        UiDraw.stroke(c, win, UiTheme.R_SM, f.hair(), border);
        float ly = winY + winH + 4;
        UiRect label = new UiRect(x, ly, colW, LABEL_H - 3);
        if (covered) {
            UiDraw.fill(c, label, UiTheme.R_SM, 0x60101216);
            return;
        }

        float pos = position(i, now);
        float settle = stopped && stopAt[i] > NEVER / 4 ? Mth.clamp((now - stopAt[i]) / SETTLE_S, 0, 1) : (stopped ? 1 : 0);
        int[] strip = round.reels[i];
        int half = rowsShown / 2 + 2;
        int first = Math.max(0, (int) Math.floor(pos) - half), last = Math.min(strip.length - 1, (int) Math.ceil(pos) + half);
        f.clipPush(win.inset(1));
        float hw = winH / 2;
        float itemK = Mth.clamp(tileSize * 0.62F / 16F, 1F, 2F);
        for (int k = first; k <= last; k++) {
            float ty = py + (pos - k) * tileH - tileSize / 2.0F;
            drawTile(f, i, strip[k], x + (colW - tileSize) / 2, ty, py, hw, itemK, settle, stopped && Math.abs(pos - k) < 0.5F);
        }
        f.clipPop();
        // soft vignette at the window edges
        UiDraw.gradient(c, new UiRect(x + 1, winY + 1, colW - 2, tileH / 2), 0, 0xE014161A, 0x0014161A, true);
        UiDraw.gradient(c, new UiRect(x + 1, winY + winH - tileH / 2, colW - 2, tileH / 2 - 1), 0, 0x0014161A, 0xE014161A, true);

        int tc = 0xFF000000 | Tier.color(d.tier());
        if (stopped) {
            UiRect tile = new UiRect(x, py - tileH / 2, colW, tileH);
            UiDraw.stroke(c, tile.inset(1), UiTheme.R_SM, f.hair() * 1.2F, UiTheme.withAlpha(tc & 0xFFFFFF, (int) (255 * settle)));
            UiDraw.fill(c, label, UiTheme.R_SM, 0xF0101216);
            UiDraw.fill(c, label.top(1.2F), 0, tc);
            if (d.won()) {
                UiText.center(c, tierStr[i], true, UiTheme.FS_CAPTION, tc, label.cx(), label.y() + 6, colW);
                UiText.center(c, amountStr[i], false, UiTheme.FS_SMALL, 0xFFE8E8E8, label.cx(), label.y() + 14, colW);
                if (f.hover(tile) || f.hover(label)) {
                    ItemStack s = d.prize().item();
                    f.items().setHovered(s.copyWithCount(Math.min(d.prize().count(), 99)));
                }
            } else {
                UiText.center(c, lostLabel, false, UiTheme.FS_CAPTION, 0xFF6A6E78, label.cx(), label.cy(), colW);
            }
        } else {
            UiDraw.fill(c, label, UiTheme.R_SM, 0x60101216);
        }
    }

    private void drawTile(UiFrame f, int reel, int tile, float x, float y, float py, float hw, float itemK,
                          float settle, boolean isPrizeTile) {
        Canvas c = f.canvas();
        float s = tileSize;
        ItemStack item;
        int tier;
        if (tile == Roller.TILE_RESULT) {
            Draw d = draw(reel);
            item = d.won() ? d.prize().item() : ItemStack.EMPTY;
            tier = d.tier();
        } else if (tile >= 0 && tile < round.palette.size()) {
            item = round.palette.get(tile);
            tier = round.tileTier(reel, tile);
        } else {
            item = ItemStack.EMPTY;
            tier = Tier.NONE;
        }
        boolean dim = settle > 0 && !isPrizeTile;
        float fade = Mth.clamp(Math.abs(y + s / 2 - py) / hw, 0, 1);
        float vis = (1 - 0.45F * fade * fade) * (dim ? 1 - 0.7F * settle : 1);
        int tc = Tier.color(tier);
        UiRect r = new UiRect(x, y, s, s);
        UiDraw.fill(c, r, UiTheme.R_SM, UiTheme.alpha(item.isEmpty() ? 0xFF24262B : 0xFF2C3038, vis));
        UiDraw.fill(c, new UiRect(x + 1, y + s - 3, s - 2, 2.5F), 1, UiTheme.alpha(0xFF000000 | tc, vis));
        if (item.isEmpty()) {
            UiText.center(c, lostLabel, false, UiTheme.FS_CAPTION, UiTheme.alpha(0xFF6A6E78, vis), x + s / 2, y + (s - 3) / 2, s - 2);
            return;
        }
        float k = itemK * (1 - 0.3F * fade * fade) * (dim ? 1 - settle : 1) * (isPrizeTile && settle > 0 ? 1 + 0.12F * settle : 1);
        if (k > 0.05F) f.items().addXf(item, x + s / 2, y + (s - 3) / 2, UiTheme.ICON_ITEM, k, 0, vis);
    }

    private void drawRareReveal(UiFrame f, int i, float now) {
        if (effectStart[i] <= NEVER) return;
        float age = now - effectStart[i];
        if (age > EFFECT_S) return;
        Canvas c = f.canvas();
        Draw d = draw(i);
        boolean rad = round.isRadiance(i);
        int rgb = rad ? 0xFF7EB6 : Tier.color(d.tier());
        float x = reelX(i), py = pointerY();
        float fade = 1 - age / EFFECT_S;
        pillar(f, new UiRect(x, winY - BANNER_H + 2, colW, py - tileH / 2 - winY + BANNER_H - 2), rgb, fade * (d.tier() >= 4 ? 1.0F : 0.7F));
        if (age < SHINE_S) {
            float s = age / SHINE_S;
            UiRect tile = new UiRect(x + (colW - tileSize) / 2, py - tileSize / 2, tileSize, tileSize);
            float band = Math.max(3, tileSize / 4);
            int saved = c.save();
            UiDraw.clip(c, tile);
            UiDraw.gradient(c, new UiRect(tile.x(), tile.y() - band + s * (tileSize + band), tileSize, band), 0, 0x00FFFFFF, 0xC0FFFFFF, true);
            c.restoreToCount(saved);
        }
        float pop = popScale(Math.min(1, age / 0.25F));
        float sc = (colW >= 38 ? 1.15F : 0.95F) * pop;
        if (sc < 0.05F) return;
        String name = bannerStr[i];
        float tw = UiText.width(name, true, UiTheme.FS_CAPTION) + 8;
        int a = Mth.clamp((int) (Math.min(1, fade * 3) * 255), 0, 255);
        int saved = c.save();
        c.translate(x + colW / 2, winY - 6);
        c.scale(sc, sc);
        UiDraw.fill(c, -tw / 2, -5, tw, 10, 3, UiTheme.withAlpha(0x101216, Math.min(a, 225)));
        UiText.center(c, name, true, UiTheme.FS_CAPTION, UiTheme.withAlpha(rgb, a), 0, 0, tw + 20);
        c.restoreToCount(saved);
    }

    @Override
    protected void drawPlayBar(UiFrame f, UiRect bar) {
        float w = Math.max(90, UiText.width(openLabel, true, UiTheme.FS_BODY) + 24);
        UiRect r = bar.centered(w, UiTheme.CTRL_H);
        if (opening()) {
            UiWidgets.button(f, "case.btn", r, openingLabel, UiWidgets.Kind.PRIMARY, false, stageAct);
        } else if (spinning()) {
            UiWidgets.button(f, "case.btn", r, skipLabel, UiWidgets.Kind.SECONDARY, true, skipAct);
        } else {
            UiWidgets.button(f, "case.btn", r, openLabel, UiWidgets.Kind.PRIMARY, !waiting && openStart <= NEVER, openAct);
        }
    }
}
