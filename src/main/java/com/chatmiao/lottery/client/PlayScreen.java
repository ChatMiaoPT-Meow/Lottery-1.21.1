package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.logic.ScratchRound;
import com.chatmiao.lottery.network.Payloads;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * AtomLib base of the card / case ticket GUIs and the result wall (展示墙: 看票面 / 奖品 switch).
 * <p>
 * Layout: header (title, subtitle, wall tabs, close) / play area / note line / bottom bar. Subclasses implement
 * {@link #layoutPlay}, {@link #drawPlay}, {@link #drawPlayBar}. All animation is time based ({@link #now()} seconds),
 * the 20 Hz {@link #uiTick()} only drives logic, sounds and network.
 */
public abstract class PlayScreen extends UiScreen implements RoundScreen {
    protected static final float NEVER = -1.0e9F;
    private static final int WALL_W = 36, WALL_H = 64, TILE = 28;

    public record Source(BlockPos pos, int stock, boolean hub, boolean direct, int voucherId, int againCost, boolean canAgain,
                         long newMask, boolean shopLoaded, String currencyName, boolean directCurrency, long againCoinCost) {
        public static Source of(Payloads.ScratchState s) {
            return new Source(s.pos(), s.stock(), false, false, 0, 0, false, 0,
                    false, ShopCompat.DEFAULT_CURRENCY, false, 0L);
        }

        public static Source of(Payloads.HubState s) {
            String cur = (s.currencyName() == null || s.currencyName().isBlank())
                    ? ShopCompat.DEFAULT_CURRENCY : s.currencyName();
            return new Source(BlockPos.ZERO, 0, true, s.direct(), s.voucherId(), s.againCost(), s.canAgain(), s.newMask(),
                    s.shopLoaded(), cur, s.directCurrency(), s.againCoinCost());
        }

        public boolean isNew(int index) {
            return index >= 0 && index < 64 && (newMask & (1L << index)) != 0;
        }
    }

    protected final BlockPos pos;
    protected Source source;
    protected ScratchRound round;
    protected int stock;
    protected boolean waiting;
    protected boolean finished;
    protected long revealed;
    protected long showcased;
    protected final Random rnd = new Random();

    /** Seconds when the round finished ({@link #NEVER} = not finished / loaded finished). */
    protected float finishedAt = NEVER;
    private float summaryAt = NEVER, summaryShownAt = NEVER;
    private boolean summaryHidden, mythicPlayed, mythicAtEnd;
    private int summaryTilesSounded;

    // layout cache
    protected UiRect area = UiRect.EMPTY, noteRect = UiRect.EMPTY, barRect = UiRect.EMPTY;
    private UiRect sumBox = UiRect.EMPTY;
    private int sumCols;

    // pre-formatted strings
    private String title = "", subtitle = "", doneLabel = "", againLabel = "", bannerText = "", headline = "", sumSub = "", bpText = "", sumTitle = "";
    protected String[] amountStr = new String[0], tierStr = new String[0], badgeStr = new String[0];
    private String newStr = "", loadingStr = "", noWinStr = "—";
    private String[] tabLabels = new String[0];
    private int[] order = new int[0];
    private int bestTier;
    private boolean offerAgain, allowShop;

    private final Runnable doneAct = () -> finish(false, false);
    private final Runnable againAct = () -> finish(true, allowShop);

    // particles (view units, seconds)
    private static final int MAX_P = 260;
    private final float[] ppx = new float[MAX_P], ppy = new float[MAX_P], pvx = new float[MAX_P], pvy = new float[MAX_P],
            plife = new float[MAX_P], psz = new float[MAX_P];
    private final int[] pcol = new int[MAX_P];
    private int pn;

    protected PlayScreen(Source source, ScratchRound round) {
        super(Component.translatable("gui.lottery.scratch"));
        this.pos = source.pos();
        applyState(source, round);
    }

    public static Screen create(Payloads.ScratchState state) {
        return create(Source.of(state), state.round());
    }

    public static Screen create(Payloads.HubState state) {
        return create(Source.of(state), state.round());
    }

    private static Screen create(Source source, ScratchRound round) {
        return switch (round.playStyle()) {
            case MATCH -> new ScratchScreen(source, round);
            case CASE -> new CaseScreen(source, round);
            case CARDS -> new CardScreen(source, round);
        };
    }

    // ------------------------------------------------------------------ RoundScreen

    @Override public BlockPos pos() { return pos; }

    @Override public boolean isHub() { return source.hub(); }

    @Override
    public boolean accepts(Payloads.ScratchState state) {
        return !source.hub() && pos.equals(state.pos()) && state.round() != null && state.round().style == round.style;
    }

    @Override
    public boolean accepts(Payloads.HubState state) {
        return source.hub() && state.round().style == round.style;
    }

    @Override
    public void setState(Payloads.ScratchState state) {
        applyState(Source.of(state), state.round());
        invalidateLayout();
    }

    @Override
    public void setState(Payloads.HubState state) {
        applyState(Source.of(state), state.round());
        invalidateLayout();
    }

    private void applyState(Source source, ScratchRound round) {
        this.source = source;
        this.round = round;
        stock = source.stock();
        waiting = false;
        pn = 0;
        revealed = round.revealedMask & round.allMask();
        summaryAt = NEVER;
        summaryShownAt = NEVER;
        summaryHidden = false;
        summaryTilesSounded = 0;
        mythicPlayed = false;
        showcased = 0;
        onNewRound();
        finished = allRevealed();
        finishedAt = NEVER;
        if (finished && round.won()) summaryAt = now();
        buildStrings();
    }

    private void buildStrings() {
        title = buildTitle().getString();
        subtitle = (source.hub()
                ? Component.translatable("gui.lottery.hub.sub", round.typeId, round.draws.size())
                : Component.translatable("gui.lottery.scratch.sub", round.typeId, stock)).getString();
        loadingStr = Component.translatable("gui.lottery.scratch.loading").getString();
        newStr = Component.translatable("gui.lottery.summary.new").getString();
        tabLabels = new String[]{Component.translatable("gui.lottery.summary.view").getString(),
                Component.translatable("gui.lottery.summary.show").getString()};
        doneLabel = (!round.won() ? Component.translatable("gui.lottery.scratch.thanks")
                : source.hub() && source.direct() ? Component.translatable("gui.lottery.hub.collect")
                : Component.translatable("gui.lottery.scratch.collect")).getString();
        offerAgain = source.hub() ? (source.voucherId() > 0 || source.directCurrency()) : stock > 0;
        allowShop = false;
        if (!offerAgain) {
            againLabel = "";
        } else if (source.hub()) {
            if (source.shopLoaded() && source.directCurrency()) {
                againLabel = Component.translatable("gui.lottery.hub.again_coin", source.againCoinCost(), source.currencyName()).getString();
                allowShop = true;
            } else if (source.shopLoaded() && source.againCoinCost() > 0L) {
                againLabel = Component.translatable("gui.lottery.hub.again_topup", source.againCoinCost(), source.currencyName()).getString();
                allowShop = true;
            } else {
                againLabel = Component.translatable("gui.lottery.hub.again", source.againCost()).getString();
            }
        } else {
            againLabel = Component.translatable("gui.lottery.scratch.again", stock).getString();
        }
        bannerText = resultBanner().getString();
        int n = round.draws.size();
        amountStr = new String[n];
        tierStr = new String[n];
        badgeStr = new String[n];
        for (int i = 0; i < n; i++) {
            Draw d = round.draws.get(i);
            amountStr[i] = d.won() ? "×" + d.prize().count() : "";
            tierStr[i] = d.won() ? Tier.name(d.tier()).getString() : "";
            badgeStr[i] = round.isRadiance(i) ? "★明光" : round.isFate(i) ? "定轨" : round.isUpWon(i) ? "UP" : null;
        }
        // wall order: tier desc, UP first
        boolean wall = wallMode();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) if (round.draws.get(i).won() || wall) idx.add(i);
        idx.sort((a, b) -> {
            int tc = Integer.compare(round.draws.get(b).tier(), round.draws.get(a).tier());
            return tc != 0 ? tc : Boolean.compare(round.isUpWon(b), round.isUpWon(a));
        });
        order = idx.stream().mapToInt(Integer::intValue).toArray();
        int wins = 0;
        bestTier = 0;
        for (Draw d : round.draws) if (d.won()) { wins++; bestTier = Math.max(bestTier, d.tier()); }
        headline = Component.translatable(round.hasAnyRadiance() ? "gui.lottery.summary.headline_radiance" : "gui.lottery.summary.headline").getString();
        sumSub = Component.translatable("gui.lottery.summary.sub", wins, Tier.name(bestTier)).getString();
        sumTitle = Component.translatable("gui.lottery.summary.title", round.typeName).getString();
        bpText = round.byproducts.isEmpty() ? ""
                : Component.translatable("gui.lottery.summary.byproducts", Prize.summary(round.byproducts)).getString();
    }

    // ------------------------------------------------------------------ subclass hooks

    protected abstract void onNewRound();
    protected abstract Component buildTitle();
    /** Compute rectangles inside {@code area} (play area between header and note line). */
    protected abstract void layoutPlay(UiRect area);
    /** Per-frame: draw the play area and register hits / items. */
    protected abstract void drawPlay(UiFrame f, UiRect area);
    /** Per-frame: bottom bar while the round is not finished. */
    protected abstract void drawPlayBar(UiFrame f, UiRect bar);
    protected void playTick() {}
    /** Hint line while playing (pre-formatted, may be null). */
    protected String hintLine() { return null; }
    /** Screen flash alpha 0..1 over the whole panel (white), 0 = none. */
    protected float flashAlpha() { return 0; }

    protected float summaryDelay() { return 1.0F; }
    protected float mythicDelay() { return 0.7F; }

    protected final float now() { return elapsed(); }

    // ------------------------------------------------------------------ round logic

    protected boolean isMythic(int drawIndex) {
        if (!round.rareEffect) return false;
        Draw d = drawIndex < round.draws.size() ? round.draws.get(drawIndex) : Draw.EMPTY;
        int threshold = round.michiMode ? 4 : MythicScreen.MYTHIC;
        return d.won() && d.tier() >= threshold;
    }

    private List<Integer> pendingMythics() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < round.draws.size() && i < 64; i++) {
            if (isMythic(i) && (showcased & (1L << i)) == 0) out.add(i);
        }
        return out;
    }

    protected void showMythic(List<Integer> drawIndices, boolean atEnd) {
        List<MythicScreen.Entry> entries = new ArrayList<>();
        for (int i : drawIndices) {
            showcased |= 1L << i;
            entries.add(new MythicScreen.Entry(
                    round.draws.get(i), round.isUpWon(i), round.isRadiance(i), round.isFate(i)));
        }
        mythicAtEnd = atEnd;
        minecraft.gui.setScreen(new MythicScreen(this, entries, this::afterMythic));
    }

    void afterMythic() {
        if (mythicAtEnd && finished && round.won()) {
            summaryAt = now();
            summaryShownAt = NEVER;
            summaryHidden = false;
            summaryTilesSounded = 0;
        }
        onMythicDone();
    }

    protected void onMythicDone() {}

    protected boolean isRevealed(int bit) {
        return (revealed & (1L << bit)) != 0;
    }

    protected boolean allRevealed() {
        long all = round.allMask();
        return (revealed & all) == all;
    }

    protected void markRevealed(long mask) {
        long fresh = mask & ~revealed & round.allMask();
        if (fresh == 0) return;
        revealed |= fresh;
        ClientPacketDistributor.sendToServer(source.hub()
                ? new Payloads.HubReveal(round.roundId, fresh)
                : new Payloads.Reveal(pos, round.roundId, fresh));
        checkFinished();
    }

    protected void checkFinished() {
        if (finished || !allRevealed()) return;
        finished = true;
        finishedAt = now();
        if (round.won()) summaryAt = now() + summaryDelay();
        onFinished();
    }

    protected void onFinished() {
        if (round.won()) {
            play(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);
        } else {
            play(SoundEvents.VILLAGER_NO, 1.0F, 0.6F);
        }
    }

    private boolean summaryReady() {
        return finished && round.won() && summaryAt > NEVER && now() >= summaryAt;
    }

    private boolean summaryVisible() {
        return summaryReady() && !summaryHidden;
    }

    private void finish(boolean next, boolean allowShopPay) {
        if (waiting) return;
        waiting = true;
        if (source.hub()) {
            ClientPacketDistributor.sendToServer(new Payloads.HubFinish(
                    round.roundId, next, allowShopPay, GachaClientState.animPreference()));
            return;
        }
        ClientPacketDistributor.sendToServer(new Payloads.Finish(pos, round.roundId, next));
        if (!next) onClose();
    }

    protected Component resultBanner() {
        if (!round.won()) return Component.translatable("gui.lottery.scratch.lost");
        var prizes = round.prizes();
        return prizes.size() == 1
                ? Component.translatable("gui.lottery.scratch.won", prizes.get(0).describe())
                : Component.translatable("gui.lottery.scratch.won_many", prizes.size());
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void layout(UiRect panel) {
        UiRect body = panel.inset(8, HEADER_H + 6, 8, 8);
        barRect = body.bottom(UiTheme.CTRL_H);
        noteRect = new UiRect(body.x(), barRect.y() - 15, body.w(), 13);
        area = new UiRect(body.x(), body.y(), body.w(), Math.max(10, noteRect.y() - 2 - body.y()));
        layoutPlay(area);
        layoutSummary();
    }

    private boolean wallMode() {
        return source.hub() && round.draws.size() > 1;
    }

    private float cellW() { return wallMode() ? WALL_W : TILE; }
    private float cellH() { return wallMode() ? WALL_H : TILE; }
    private float cellGap() { return wallMode() ? 5 : 6; }

    private void layoutSummary() {
        int n = order.length;
        float gap = cellGap();
        sumCols = wallMode() ? n : Math.min(5, Math.max(1, n));
        if (wallMode() && n * (cellW() + gap) + 40 > viewW() - 16) sumCols = (n + 1) / 2;
        int rows = Math.max(1, (n + sumCols - 1) / sumCols);
        float w = Math.max(250, sumCols * (cellW() + gap) - gap + 40);
        float h = 24 + 40 + rows * (cellH() + 6) + (bpText.isEmpty() ? 0 : 14) + 8 + UiTheme.CTRL_H + 10;
        sumBox = new UiRect(0, 0, w, h);
        sumBox = new UiRect((viewW() - w) / 2, (viewH() - h) / 2, w, h).snap(ui());
    }

    // ------------------------------------------------------------------ page

    @Override
    protected final void drawContent(UiFrame f, UiRect panel) {
        var c = f.canvas();
        UiRect body = drawWindow(f, panel, "", UiTheme.ACCENT);
        UiRect head = headerRect(panel);
        boolean tabs = summaryReady();
        float tabsW = tabs ? 104 : 0;
        float tx = head.x() + 4, maxW = head.w() - 4 - 24 - (tabs ? tabsW + 8 : 0);
        UiText.left(c, title, true, UiTheme.FS_TITLE, UiTheme.ACCENT, tx, head.cy() - 4.5F, maxW);
        UiText.left(c, subtitle, false, UiTheme.FS_CAPTION, UiTheme.TEXT_MUTE, tx, head.cy() + 7.5F, maxW);
        if (tabs) {
            UiRect tr = new UiRect(closeButtonRect(panel).x() - 8 - tabsW, panel.y() + (HEADER_H - 16) / 2, tabsW, 16);
            UiWidgets.tabs(f, "tabs.page", tr, tabLabels, summaryHidden ? 0 : 1, i -> showWall(i == 1));
        }

        drawPlay(f, area);
        drawParticles(c, f.dt());

        String note = waiting ? loadingStr : finished ? bannerText : hintLine();
        if (note != null && !note.isEmpty()) {
            int col = waiting ? UiTheme.TEXT_DIM : finished ? (round.won() ? UiTheme.ACCENT : UiTheme.TEXT_DIM) : UiTheme.TEXT_DIM;
            UiText.center(c, note, false, UiTheme.FS_BODY, col, noteRect.cx(), noteRect.cy(), noteRect.w());
        }
        if (finished) {
            if (!summaryVisible()) resultRow(f, barRect, false);
        } else {
            drawPlayBar(f, barRect);
        }
        float fl = flashAlpha();
        if (fl > 0.01F) UiDraw.fill(c, panel, UiTheme.R_LG, (Math.min(160, Math.round(fl * 160)) << 24) | 0xFFFFFF);
    }

    private void showWall(boolean show) {
        if (show == !summaryHidden) return;
        summaryHidden = !show;
        if (show) {
            summaryShownAt = now();
            summaryTilesSounded = 0;
        }
    }

    private static final Object K_DONE = "res.done", K_AGAIN = "res.again", K_DONE_M = "resm.done", K_AGAIN_M = "resm.again";

    private void resultRow(UiFrame f, UiRect row, boolean modal) {
        float h = UiTheme.CTRL_H;
        float dw = Math.max(76, UiText.width(doneLabel, true, UiTheme.FS_BODY) + 16);
        float aw = offerAgain ? Math.max(76, UiText.width(againLabel, true, UiTheme.FS_BODY) + 16) : 0;
        float total = dw + (offerAgain ? aw + 8 : 0);
        float x = row.cx() - total / 2, y = row.y();
        UiWidgets.button(f, modal ? K_DONE_M : K_DONE, new UiRect(x, y, dw, h), doneLabel,
                UiWidgets.Kind.PRIMARY, !waiting, doneAct);
        if (offerAgain) {
            boolean en = !waiting && (!source.hub() || source.canAgain());
            UiWidgets.button(f, modal ? K_AGAIN_M : K_AGAIN, new UiRect(x + dw + 8, y, aw, h), againLabel,
                    UiWidgets.Kind.SECONDARY, en, againAct);
        }
    }

    // ------------------------------------------------------------------ result wall (modal layer)

    @Override protected boolean modalOpen() { return summaryVisible(); }

    @Override protected void closeModal() { summaryHidden = true; }

    @Override
    protected void drawModal(UiFrame f, UiRect panel) {
        var c = f.canvas();
        float t = summaryShownAt <= NEVER ? 0 : now() - summaryShownAt;
        int best = round.hasAnyRadiance() ? UiTheme.PINK : (0xFF000000 | Tier.color(bestTier));
        UiRect inner = UiWidgets.modalFrame(f, sumBox, sumTitle, best, this::closeModal);
        UiRect tr = new UiRect(sumBox.r() - 22 - 6 - 104, sumBox.y() + 4, 104, 16);
        UiWidgets.tabs(f, "tabs.modal", tr, tabLabels, 1, i -> showWall(i == 1));
        // (tabs: index 0 = back to ticket)
        float cx = sumBox.cx();
        UiText.center(c, headline, true, UiTheme.FS_HERO, round.hasAnyRadiance() ? 0xFFFF9AD5 : 0xFFFFC94A, cx, sumBox.y() + 40, sumBox.w() - 20);
        UiText.center(c, sumSub, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, cx, sumBox.y() + 56, sumBox.w() - 20);

        boolean wall = wallMode();
        float w = cellW(), h = cellH(), gap = cellGap();
        int rows = Math.max(1, (order.length + sumCols - 1) / sumCols);
        for (int i = 0; i < order.length; i++) {
            float appear = UiMotion.clamp01((t - 0.12F - i * 0.045F) / 0.24F);
            if (appear <= 0) continue;
            int row = i / sumCols, col = i % sumCols;
            int inRow = Math.min(sumCols, order.length - row * sumCols);
            float x = cx - (inRow * (w + gap) - gap) / 2 + col * (w + gap);
            float y = sumBox.y() + 64 + row * (h + 6);
            drawCell(f, order[i], x, y, w, h, wall, appear);
        }
        float yb = sumBox.y() + 64 + rows * (h + 6);
        if (!bpText.isEmpty()) {
            UiText.center(c, bpText, false, UiTheme.FS_SMALL, UiTheme.CYAN, cx, yb + 5, sumBox.w() - 20);
            yb += 14;
        }
        resultRow(f, new UiRect(sumBox.x(), sumBox.b() - 10 - UiTheme.CTRL_H, sumBox.w(), UiTheme.CTRL_H), true);
    }

    private void drawCell(UiFrame f, int idx, float x, float y, float w, float h, boolean wall, float appear) {
        var c = f.canvas();
        Draw d = round.draws.get(idx);
        float s = UiMotion.easeOutBack(appear);
        float cx = x + w / 2, cy = y + h / 2;
        float lift = (1 - appear) * 10;
        int saved = c.save();
        c.translate(cx, cy + lift);
        c.scale(s, s);
        c.translate(-cx, -cy);
        UiRect r = new UiRect(x, y, w, h);
        boolean rad = round.isRadiance(idx);
        int tc = rad ? UiTheme.PINK : (0xFF000000 | Tier.color(d.tier()));
        if (!d.won()) {
            UiDraw.fill(c, r, UiTheme.R_SM, 0xFF202228);
            UiDraw.stroke(c, r, UiTheme.R_SM, f.hair(), 0xFF3A3E46);
            UiText.center(c, noWinStr, false, UiTheme.FS_BODY, 0xFF5A5E66, cx, cy, w);
            c.restoreToCount(saved);
            return;
        }
        float pulse = 0.5F + 0.5F * (float) Math.sin((now() + idx * 0.2F) * 4.5F);
        if (d.tier() >= 4) UiDraw.glow(c, cx, cy, Math.max(w, h) * 0.75F, UiTheme.withAlpha(tc, (int) (40 + 40 * pulse)));
        UiDraw.fill(c, r, UiTheme.R_SM, tc);
        UiRect in = r.inset(f.hair());
        UiDraw.gradient(c, in, UiTheme.R_SM, 0xFF15171C, UiTheme.withAlpha(tc, 0xD0), true);
        if (wall && d.tier() >= 3) UiDraw.gradient(c, new UiRect(x + 3, y + 2, w - 6, h - 14), 0, UiTheme.withAlpha(tc, 0), UiTheme.withAlpha(tc, (int) (70 + 50 * pulse)), true);
        UiDraw.fill(c, in.top(2.5F), 0, tc);
        if (wall) {
            UiText.center(c, amountStr[idx], true, UiTheme.FS_SMALL, 0xFFFFFFFF, cx, y + h - 18, w);
            int stars = d.tier() <= 2 ? 3 : d.tier() == 3 ? 4 : d.tier() == 4 ? 5 : 6;
            float pw = stars * 4 - 1.5F;
            int sc = rad ? 0xFFFFB8E2 : (d.tier() >= 4 ? 0xFFFFDF60 : 0xFFFFFFFF);
            for (int k = 0; k < stars; k++) UiDraw.fill(c, cx - pw / 2 + k * 4, y + h - 8, 2.5F, 2.5F, 0, sc);
        }
        String badge = badgeStr[idx];
        if (badge != null) {
            float bw = UiText.width(badge, true, UiTheme.FS_CAPTION) + 5;
            UiRect br = new UiRect(x - 1, y - 3, bw, 8);
            UiDraw.fill(c, br, 2, rad ? 0xFFFF4D94 : round.isFate(idx) ? 0xFF2EA8C8 : 0xFFE69500);
            UiText.center(c, badge, true, UiTheme.FS_CAPTION, 0xFFFFFFFF, br.cx(), br.cy(), bw);
        }
        if (source.isNew(idx)) {
            float bw = UiText.width(newStr, true, UiTheme.FS_CAPTION) + 5;
            UiRect br = new UiRect(x + w - bw + 1, y - 3, bw, 8);
            UiDraw.fill(c, br, 2, 0xFFFF5A3C);
            UiText.center(c, newStr, true, UiTheme.FS_CAPTION, 0xFFFFFFFF, br.cx(), br.cy(), bw);
        }
        c.restoreToCount(saved);

        ItemStack stack = d.prize().item();
        float iconScale = (wall ? 1.5F : 1.0F) * s;
        float iy = wall ? y + h * 0.40F + lift : cy + lift;
        f.items().addXf(stack, cx, iy, UiTheme.ICON_ITEM, iconScale, iconScale, 0, appear, !wall && d.prize().count() > 1);
        if (appear >= 1 && f.hover(r)) f.items().setHovered(stack);
    }

    // ------------------------------------------------------------------ tick / sounds

    @Override
    protected void uiTick() {
        playTick();
        float now = now();
        if (finished && !mythicPlayed && finishedAt > NEVER && now - finishedAt >= mythicDelay()) {
            mythicPlayed = true;
            List<Integer> pending = pendingMythics();
            if (!pending.isEmpty()) {
                showMythic(pending, true);
                return;
            }
        }
        if (summaryVisible()) {
            if (summaryShownAt <= NEVER) summaryShownAt = now;
            int shown = (int) Math.max(0, Math.min(order.length, (now - summaryShownAt - 0.12F) / 0.045F + 1));
            while (summaryTilesSounded < shown) {
                int index = order[summaryTilesSounded];
                Draw d = round.draws.get(index);
                if (!d.won()) {
                    play(SoundEvents.UI_BUTTON_CLICK, 1.6F, 0.2F);
                } else {
                    play(SoundEvents.NOTE_BLOCK_PLING, 0.9F + d.tier() * 0.15F, 0.5F);
                    if (d.tier() >= 4) play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
                    if (source.isNew(index)) play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4F, 0.4F);
                }
                summaryTilesSounded++;
            }
        }
    }

    protected void play(SoundEvent sound, float pitch, float volume) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    protected void play(net.minecraft.core.Holder<SoundEvent> sound, float pitch, float volume) {
        play(sound.value(), pitch, volume);
    }

    // ------------------------------------------------------------------ helpers for subclasses

    protected static float popScale(float t) {
        if (t >= 1) return 1;
        if (t <= 0) return 0;
        float c1 = 1.70158F, c3 = c1 + 1;
        float u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    protected static int tierColor(ScratchRound round, int drawIdx, int tier) {
        return round.isRadiance(drawIdx) ? 0xFFFF7EB6 : (0xFF000000 | Tier.color(tier));
    }

    /** Soft light column fading in towards the bottom. */
    protected static void pillar(UiFrame f, UiRect r, int rgbaColor, float strength) {
        int a = Math.max(0, Math.min(255, (int) (strength * 200)));
        UiDraw.gradient(f.canvas(), r, 0, UiTheme.withAlpha(rgbaColor, 0), UiTheme.withAlpha(rgbaColor, a), true);
    }

    protected void burstAt(double x, double y, double w, double h, int n, int color) {
        for (int k = 0; k < n && pn < MAX_P; k++) {
            int i = pn++;
            ppx[i] = (float) (x + rnd.nextDouble() * w);
            ppy[i] = (float) (y + rnd.nextDouble() * h);
            pvx[i] = (float) rnd.nextGaussian() * 30;
            pvy[i] = (float) (-20 - rnd.nextDouble() * 50);
            plife[i] = 0.55F + rnd.nextFloat() * 0.35F;
            pcol[i] = rnd.nextInt(3) == 0 ? 0xFFFFFF : (color & 0xFFFFFF);
            psz[i] = 1.2F + rnd.nextFloat() * 1.3F;
        }
    }

    private void drawParticles(io.github.humbleui.skija.Canvas c, float dt) {
        for (int i = 0; i < pn; ) {
            plife[i] -= dt;
            if (plife[i] <= 0) {
                int l = --pn;
                ppx[i] = ppx[l]; ppy[i] = ppy[l]; pvx[i] = pvx[l]; pvy[i] = pvy[l];
                plife[i] = plife[l]; pcol[i] = pcol[l]; psz[i] = psz[l];
                continue;
            }
            ppx[i] += pvx[i] * dt;
            ppy[i] += pvy[i] * dt;
            pvx[i] *= (float) Math.pow(0.05, dt);
            pvy[i] += 140 * dt;
            int a = Math.max(0, Math.min(255, (int) (255 * Math.min(1, plife[i] / 0.5F))));
            UiDraw.fill(c, ppx[i], ppy[i], psz[i], psz[i], 0, (a << 24) | pcol[i]);
            i++;
        }
    }
}
