package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiInput;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.logic.ScratchRound;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.BlendMode;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 瀵瑰彿鍒锛堝埉鍒箰锛夛紝AtomLib / Skija 鐗堛€傜洿鎺ョ户鎵?{@link UiScreen}锛屽拰 {@link PlayScreen} 瑙ｈ€︺€? * 鐜╂硶涓庣綉缁滆皟鐢ㄤ笌鏃х増涓€鑷达細鐐瑰嚮缈诲紑涓€鏍硷紝鎴栨寜浣忓乏閿嫋鍔ㄥ埉寮€娑傚眰锛堝埉寮€ 55% 鑷姩鏁存牸鎻檽锛夛紝涔熷彲涓€閿叏閮ㄦ彮寮€銆? * <ul>
 *   <li>娑傚眰鏄?Skija 閲岀殑閲戝睘鐏版秱灞?+ 閫愮偣 CLEAR 绗斿埛锛屽埉寮€澶勯湶鍑轰笅闈㈢殑鍙风爜锛涚墿鍝佸浘鏍囧彧鍦ㄦ彮鏅撳悗寮瑰嚭锛?/li>
 *   <li>绗斿埛鍏夋爣銆佹秱灞傜灞戙€佹彮鏅撴稛婕€佷腑濂栨牸鍛煎惛鎻忚竟銆佷腑濂栧彿鐮佸埌濂栧搧鏍肩殑娴佸姩铏氱嚎銆佺洊绔犲姩鐢伙紱</li>
 *   <li>涓鍚庡脊鍑衡€滃鍝佲€濆脊绐楋紙鍗佽繛鏃朵负灞曠ず澧欙級锛屽悓鏃朵繚鐣欑█鏈夊鍝佺殑 {@link MythicScreen} 杩囧満銆?/li>
 * </ul>
 */
public class ScratchScreen extends UiScreen implements RoundScreen {
    private static final float BRUSH = 6.5F;
    private static final float PIX = 2.0F;              // 鍒紑鎺╃爜鍒嗚鲸鐜囷紙鍗曚綅锛
    private static final float AUTO_REVEAL = 0.55F;
    private static final float WIN_GAP = 8.0F, SIDE = 10.0F, BOTTOM_H = 30.0F;
    private static final int STAMP_DELAY = 6, STAMP_FALL = 5;
    private static final int PAPER = 0xFFF6EFDC, PAPER_WIN = 0xFFFFEDBE, INK = 0xFF2B2A30, RED = 0xFFB03020;
    private static final int MAX_PARTICLES = 220;

    // ---- 涓氬姟鐘舵€
    private final BlockPos pos;
    private PlayScreen.Source source;
    private ScratchRound round;
    private int stock;
    private boolean waiting, finished;
    private long revealed;
    private int ticks, finishedAt;
    private float finishedTime = -1.0F;
    private int summaryAt = -1;
    private boolean summaryOpen, summaryHidden, mythicPlayed, mythicAtEnd;
    private int summaryOpenTick, summaryTilesSounded;
    private float summaryOpenTime;
    private long showcased;
    private long lastScratchSound;
    private final Random rnd = new Random();

    // ---- 缃戞牸 / 娑傚眰
    private int winCount, cols, rows, cells;
    private float cellW, cellH, cellGap, winW, winH = 26.0F;
    private boolean[][] mask;
    private int[] clearedCount, maskW, maskH, strokeN;
    private float[][] strokes;
    private float[] revealT;                            // 鎻檽鏃跺埢锛坋lapsed 绉掞級锛?1 = 涓€寮€濮嬪氨宸叉彮鏅
    private String[] numText;
    private float[] pt = new float[MAX_PARTICLES * 8];  // x y vx vy life maxLife color size
    private int ptN;

    // ---- 棰勬牸寮忓寲鏂囧瓧
    private String titleText = "", subText = "", bannerText = "", progText = "", doneText = "", againText = "";
    private String hintText, loadingText, winLabel, myLabel, revealAllText, prizesText, viewTicketText, stampWon, stampLost;
    private boolean offerAgain, againShop;

    // ---- 缂撳瓨甯冨眬
    private UiRect ticketRect = UiRect.EMPTY, bottomRect = UiRect.EMPTY, gridArea = UiRect.EMPTY;
    private UiRect[] cellRects = new UiRect[0];
    private float winLabelY, myLabelY, perfY, stampCx, stampCy, stampR;

    // ---- 鎷栨嫿
    private boolean dragging;
    private float pressX, pressY, lastX, lastY, dragDist;

    public ScratchScreen(PlayScreen.Source source, ScratchRound round) {
        super(Component.translatable("gui.lottery.scratch"));
        this.pos = source.pos();
        hintText = t("gui.lottery.scratch.hint");
        loadingText = t("gui.lottery.scratch.loading");
        winLabel = t("gui.lottery.scratch.winning_numbers");
        myLabel = t("gui.lottery.scratch.my_numbers");
        revealAllText = t("gui.lottery.scratch.reveal_all");
        prizesText = t("gui.lottery.summary.show");
        viewTicketText = t("gui.lottery.summary.view");
        stampWon = t("gui.lottery.stamp.won");
        stampLost = t("gui.lottery.stamp.lost");
        applyState(source, round);
    }

    private static String t(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    // ================================================================== 瀵瑰鎺ュ彛锛堜笌鏃?PlayScreen 涓€鑷达級

    public BlockPos pos() {
        return pos;
    }

    public boolean isHub() {
        return source.hub();
    }

    public boolean accepts(Payloads.ScratchState state) {
        return !source.hub() && pos.equals(state.pos()) && state.round() != null && state.round().style == round.style;
    }

    public boolean accepts(Payloads.HubState state) {
        return source.hub() && state.round().style == round.style;
    }

    public void setState(Payloads.ScratchState state) {
        applyState(PlayScreen.Source.of(state), state.round());
        invalidateLayout();
    }

    public void setState(Payloads.HubState state) {
        applyState(PlayScreen.Source.of(state), state.round());
        invalidateLayout();
    }

    private void applyState(PlayScreen.Source source, ScratchRound round) {
        this.source = source;
        this.round = round;
        stock = source.stock();
        waiting = false;
        ptN = 0;
        revealed = round.revealedMask & round.allMask();
        summaryAt = -1;
        summaryOpen = false;
        summaryHidden = false;
        summaryTilesSounded = 0;
        mythicPlayed = false;
        showcased = 0;
        dragging = false;

        winCount = round.winning.length;
        cols = Math.max(1, round.cols);
        cells = round.board.length;
        rows = Math.max(1, (cells + cols - 1) / cols);
        cellGap = cols > 5 ? 4.0F : 6.0F;
        cellW = cols > 5 ? 44.0F : 52.0F;
        cellH = rows <= 3 ? 28.0F : rows == 4 ? 26.0F : 22.0F;
        winW = winCount > 6 ? 34.0F : 44.0F;
        int n = winCount + cells;
        mask = new boolean[n][];
        clearedCount = new int[n];
        maskW = new int[n];
        maskH = new int[n];
        strokeN = new int[n];
        strokes = new float[n][];
        revealT = new float[n];
        numText = new String[n];
        cellRects = new UiRect[n];
        for (int i = 0; i < n; i++) {
            boolean w = i < winCount;
            maskW[i] = (int) Math.ceil((w ? winW : cellW) / PIX);
            maskH[i] = (int) Math.ceil((w ? winH : cellH) / PIX);
            mask[i] = new boolean[maskW[i] * maskH[i]];
            strokes[i] = new float[64];
            revealT[i] = (revealed & (1L << i)) != 0 ? -1.0F : Float.NaN;
            numText[i] = String.valueOf(w ? round.winning[i] : round.board[i - winCount]);
            cellRects[i] = UiRect.EMPTY;
        }
        finished = allRevealed();
        finishedAt = -10_000;
        finishedTime = finished ? -1.0F : -1.0F;
        if (finished && round.won()) summaryAt = ticks;
        rebuildTexts();
    }

    private void rebuildTexts() {
        titleText = t("gui.lottery.scratch.title", round.typeName);
        subText = source.hub() ? t("gui.lottery.hub.sub", round.typeId, round.draws.size())
                : t("gui.lottery.scratch.sub", round.typeId, stock);
        progText = Long.bitCount(revealed & round.allMask()) + "/" + Long.bitCount(round.allMask());
        if (!round.won()) {
            bannerText = t("gui.lottery.scratch.lost");
        } else {
            var prizes = round.prizes();
            bannerText = prizes.size() == 1 ? t("gui.lottery.scratch.won", prizes.get(0).describe().getString())
                    : t("gui.lottery.scratch.won_many", prizes.size());
        }
        doneText = !round.won() ? t("gui.lottery.scratch.thanks")
                : source.hub() && source.direct() ? t("gui.lottery.hub.collect") : t("gui.lottery.scratch.collect");
        offerAgain = source.hub() ? (source.voucherId() > 0 || source.directCurrency()) : stock > 0;
        againShop = false;
        if (source.hub()) {
            if (source.shopLoaded() && source.directCurrency()) {
                againText = t("gui.lottery.hub.again_coin", source.againCoinCost(), source.currencyName());
                againShop = true;
            } else if (source.shopLoaded() && source.againCoinCost() > 0L) {
                againText = t("gui.lottery.hub.again_topup", source.againCoinCost(), source.currencyName());
                againShop = true;
            } else {
                againText = t("gui.lottery.hub.again", source.againCost());
            }
        } else {
            againText = t("gui.lottery.scratch.again", stock);
        }
    }

    // ================================================================== 閫昏緫

    private boolean isRevealed(int bit) {
        return (revealed & (1L << bit)) != 0;
    }

    private boolean allRevealed() {
        long all = round.allMask();
        return (revealed & all) == all;
    }

    private Draw drawAt(int i) {
        if (i < winCount) return null;
        int d = round.drawAtCell(i - winCount);
        return d >= 0 ? round.draws.get(d) : null;
    }

    private int winningCellFor(int i) {
        int v = round.board[i - winCount];
        for (int w = 0; w < winCount; w++) if (round.winning[w] == v) return w;
        return -1;
    }

    private void play(SoundEvent sound, float pitch, float volume) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void play(Holder<SoundEvent> sound, float pitch, float volume) {
        play(sound.value(), pitch, volume);
    }

    private void markRevealed(long m) {
        long fresh = m & ~revealed & round.allMask();
        if (fresh == 0) return;
        revealed |= fresh;
        ClientPacketDistributor.sendToServer(source.hub()
                ? new Payloads.HubReveal(round.roundId, fresh)
                : new Payloads.Reveal(pos, round.roundId, fresh));
        progText = Long.bitCount(revealed & round.allMask()) + "/" + Long.bitCount(round.allMask());
        checkFinished();
    }

    private void checkFinished() {
        if (finished || !allRevealed()) return;
        finished = true;
        finishedAt = ticks;
        finishedTime = elapsed();
        if (round.won()) summaryAt = ticks + STAMP_DELAY + STAMP_FALL + 18;
        if (round.won()) play(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);
        else play(SoundEvents.VILLAGER_NO, 1.0F, 0.6F);
        for (int i = winCount; i < winCount + cells; i++) if (drawAt(i) != null) burst(i, 26);
    }

    private void reveal(int i) {
        if (isRevealed(i)) return;
        revealT[i] = elapsed();
        burst(i, 10);
        play(SoundEvents.BOOK_PAGE_TURN, 1.2F, 0.8F);
        markRevealed(1L << i);
    }

    private void revealAll() {
        long m = 0;
        int k = 0;
        for (int i = 0; i < winCount + cells; i++) {
            if (isRevealed(i)) continue;
            m |= 1L << i;
            revealT[i] = elapsed() + k++ * 0.035F;
            burst(i, 6);
        }
        if (m != 0) play(SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F);
        markRevealed(m);
    }

    private void finish(boolean next, boolean allowShopPay) {
        if (waiting) return;
        waiting = true;
        if (source.hub()) {
            ClientPacketDistributor.sendToServer(new Payloads.HubFinish(round.roundId, next, allowShopPay, GachaClientState.animPreference()));
            return;
        }
        ClientPacketDistributor.sendToServer(new Payloads.Finish(pos, round.roundId, next));
        if (!next) onClose();
    }

    private boolean isMythic(int drawIndex) {
        if (!round.rareEffect) return false;
        Draw d = drawIndex < round.draws.size() ? round.draws.get(drawIndex) : Draw.EMPTY;
        int threshold = round.michiMode ? 4 : MythicScreen.MYTHIC;
        return d.won() && d.tier() >= threshold;
    }

    private void showMythic(List<Integer> idx) {
        List<MythicScreen.Entry> entries = new ArrayList<>();
        for (int i : idx) {
            showcased |= 1L << i;
            entries.add(new MythicScreen.Entry(round.draws.get(i), round.isUpWon(i), round.isRadiance(i), round.isFate(i)));
        }
        mythicAtEnd = true;
        minecraft.gui.setScreen(new MythicScreen(this, entries, this::afterMythic));
    }

    private void afterMythic() {
        if (mythicAtEnd && finished && round.won()) summaryAt = ticks;
    }

    private boolean wallMode() {
        return source.hub() && round.draws.size() > 1;
    }

    private List<Integer> order() {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < round.draws.size(); i++) if (round.draws.get(i).won() || wallMode()) idx.add(i);
        idx.sort((a, b) -> {
            int tc = Integer.compare(round.draws.get(b).tier(), round.draws.get(a).tier());
            return tc != 0 ? tc : Boolean.compare(round.isUpWon(b), round.isUpWon(a));
        });
        return idx;
    }

    private void openSummary() {
        summaryOpen = true;
        summaryHidden = false;
        summaryOpenTick = ticks;
        summaryOpenTime = elapsed();
        summaryTilesSounded = 0;
        sumOrder = order();
    }

    private List<Integer> sumOrder = List.of();

    @Override
    protected void uiTick() {
        ticks++;
        if (finished && finishedAt > -10_000) {
            if (ticks - finishedAt == STAMP_DELAY + STAMP_FALL) {
                play(SoundEvents.ANVIL_LAND, round.won() ? 1.7F : 1.4F, 0.25F);
                burstAt(stampCx - 30, stampCy - 30, 60, 60, round.won() ? 24 : 8, round.won() ? 0xFFD03030 : 0xFF909098);
            }
            if (!mythicPlayed && ticks - finishedAt >= 14) {
                mythicPlayed = true;
                List<Integer> pending = new ArrayList<>();
                for (int i = 0; i < round.draws.size() && i < 64; i++) {
                    if (isMythic(i) && (showcased & (1L << i)) == 0) pending.add(i);
                }
                if (!pending.isEmpty()) {
                    showMythic(pending);
                    return;
                }
            }
        }
        if (finished && round.won() && summaryAt >= 0 && ticks >= summaryAt && !summaryOpen && !summaryHidden && !waiting) {
            openSummary();
            summaryAt = -1;
        }
        if (summaryOpen) {
            int shown = Mth.clamp((ticks - summaryOpenTick - 6) / 3 + 1, 0, sumOrder.size());
            while (summaryTilesSounded < shown) {
                int index = sumOrder.get(summaryTilesSounded);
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

    @Override
    protected boolean modalOpen() {
        return summaryOpen;
    }

    @Override
    protected void closeModal() {
        summaryOpen = false;
        summaryHidden = true;
    }

    // ================================================================== 鍒紑

    /** Screenshot hook: scratch roughly {@code frac} of every unrevealed cell (horizontal sweeps). */
    public void demoScratch(float frac) {
        for (int i = 0; i < cells + winCount; i++) {
            if (isRevealed(i)) continue;
            UiRect r = cellRects[i];
            for (float y = r.y(); y < r.y() + r.h(); y += BRUSH) {
                for (float x = r.x(); x < r.x() + r.w() * frac; x += BRUSH * 0.6F) scratchAt(x, y);
            }
        }
    }

    private void scratchAt(float x, float y) {
        boolean any = false;
        for (int i = 0; i < cells + winCount; i++) {
            if (isRevealed(i)) continue;
            UiRect r = cellRects[i];
            float lx = x - r.x(), ly = y - r.y();
            if (lx < -BRUSH || ly < -BRUSH || lx > r.w() + BRUSH || ly > r.h() + BRUSH) continue;
            int cw = maskW[i], ch = maskH[i];
            int cx0 = Math.max(0, (int) ((lx - BRUSH) / PIX)), cx1 = Math.min(cw - 1, (int) ((lx + BRUSH) / PIX));
            int cy0 = Math.max(0, (int) ((ly - BRUSH) / PIX)), cy1 = Math.min(ch - 1, (int) ((ly + BRUSH) / PIX));
            boolean[] m = mask[i];
            for (int cy = cy0; cy <= cy1; cy++) {
                for (int cx = cx0; cx <= cx1; cx++) {
                    float ddx = cx * PIX + PIX / 2 - lx, ddy = cy * PIX + PIX / 2 - ly;
                    if (ddx * ddx + ddy * ddy > BRUSH * BRUSH) continue;
                    int idx = cy * cw + cx;
                    if (!m[idx]) {
                        m[idx] = true;
                        clearedCount[i]++;
                        any = true;
                        if (rnd.nextInt(3) == 0) {
                            spawn(r.x() + cx * PIX, r.y() + cy * PIX, rnd.nextFloat() * 40 - 20, -20 - rnd.nextFloat() * 40,
                                    0.4F + rnd.nextFloat() * 0.3F, rnd.nextBoolean() ? 0xFFC1C1CA : 0xFFA9A9B3, 1.0F + rnd.nextInt(2));
                        }
                    }
                }
            }
            addStroke(i, lx, ly);
            if ((float) clearedCount[i] / Math.max(1, m.length) >= AUTO_REVEAL) reveal(i);
        }
        if (any) {
            long now = System.currentTimeMillis();
            if (now - lastScratchSound > 90) {
                lastScratchSound = now;
                play(SoundEvents.BRUSH_GENERIC, 1.3F + rnd.nextFloat() * 0.3F, 0.35F);
            }
        }
    }

    private void addStroke(int i, float lx, float ly) {
        int n = strokeN[i];
        float[] s = strokes[i];
        if (n > 0) {
            float dx = s[n * 2 - 2] - lx, dy = s[n * 2 - 1] - ly;
            if (dx * dx + dy * dy < 2.0F * 2.0F) return;
        }
        if (n * 2 + 2 > s.length) {
            if (s.length >= 2400) return; // 澶熶簡锛氬啀寰€鍚庡熀鏈凡缁忓埉寮€
            s = strokes[i] = java.util.Arrays.copyOf(s, s.length * 2);
        }
        s[n * 2] = lx;
        s[n * 2 + 1] = ly;
        strokeN[i] = n + 1;
    }

    private final UiInput.Drag drag = new UiInput.Drag() {
        @Override
        public void down(float x, float y) {
            dragging = true;
            pressX = lastX = x;
            pressY = lastY = y;
            dragDist = 0;
        }

        @Override
        public void move(float x, float y) {
            if (!dragging) return;
            dragDist += Math.abs(x - lastX) + Math.abs(y - lastY);
            float dist = (float) Math.hypot(x - lastX, y - lastY);
            int steps = Math.max(1, (int) (dist / 2));
            for (int s = 1; s <= steps; s++) scratchAt(lastX + (x - lastX) * s / steps, lastY + (y - lastY) * s / steps);
            lastX = x;
            lastY = y;
        }

        @Override
        public void up(float x, float y) {
            if (!dragging) return;
            dragging = false;
            if (dragDist < 3.0F) {
                for (int i = 0; i < cellRects.length; i++) {
                    if (cellRects[i].contains(pressX, pressY)) {
                        reveal(i);
                        break;
                    }
                }
            }
        }
    };

    // ================================================================== 绮掑瓙锛堣瑙夛紝鎸夌湡瀹炴椂闂达級

    private void spawn(float x, float y, float vx, float vy, float life, int color, float size) {
        if (ptN >= MAX_PARTICLES) return;
        int o = ptN++ * 8;
        pt[o] = x; pt[o + 1] = y; pt[o + 2] = vx; pt[o + 3] = vy;
        pt[o + 4] = life; pt[o + 5] = life; pt[o + 6] = Float.intBitsToFloat(color); pt[o + 7] = size;
    }

    private void burstAt(float x, float y, float w, float h, int n, int color) {
        for (int k = 0; k < n; k++) {
            int c = rnd.nextInt(3) == 0 ? 0xFFFFFFFF : color;
            spawn(x + rnd.nextFloat() * w, y + rnd.nextFloat() * h, (float) rnd.nextGaussian() * 40,
                    -30 - rnd.nextFloat() * 60, 0.5F + rnd.nextFloat() * 0.3F, c, 1.0F + rnd.nextInt(2));
        }
    }

    private void burst(int cell, int n) {
        UiRect r = cellRects[cell];
        Draw d = drawAt(cell);
        int color = d != null ? UiTheme.opaque(Tier.color(d.tier())) : 0xFFB8B8C2;
        burstAt(r.x(), r.y(), r.w(), r.h(), n, color);
    }

    private void drawParticles(UiFrame f) {
        float dt = f.dt();
        Canvas c = f.canvas();
        for (int i = 0; i < ptN; ) {
            int o = i * 8;
            pt[o + 4] -= dt;
            if (pt[o + 4] <= 0) {
                System.arraycopy(pt, (ptN - 1) * 8, pt, o, 8);
                ptN--;
                continue;
            }
            pt[o] += pt[o + 2] * dt;
            pt[o + 1] += pt[o + 3] * dt;
            pt[o + 2] *= 1.0F - 2.0F * dt;
            pt[o + 3] += 260.0F * dt;
            float a = Mth.clamp(pt[o + 4] / pt[o + 5], 0, 1);
            UiDraw.fill(c, pt[o], pt[o + 1], pt[o + 7], pt[o + 7], 0, UiTheme.alpha(Float.floatToRawIntBits(pt[o + 6]), a));
            i++;
        }
    }

    // ================================================================== 甯冨眬

    private float contentW() {
        float gridW = cols * cellW + (cols - 1) * cellGap;
        float winRow = winCount * winW + (winCount - 1) * WIN_GAP;
        return Math.max(gridW, winRow);
    }

    private float gridH() {
        return rows * cellH + (rows - 1) * cellGap;
    }

    private float ticketNeeded() {
        return 8 + 12 + winH + 8 + 6 + 8 + 12 + gridH() + 10;
    }

    @Override
    protected Size designSize() {
        float w = Math.max(300.0F, contentW() + 2 * (8.0F + SIDE));
        float h = HEADER_H + 6 + ticketNeeded() + 6 + BOTTOM_H + 8;
        return new Size(w, h, w, h);
    }

    @Override
    protected void layout(UiRect panel) {
        ticketRect = panel.inset(8.0F, HEADER_H + 6.0F, 8.0F, 8.0F + BOTTOM_H + 6.0F);
        bottomRect = panel.inset(8.0F, 0, 8.0F, 8.0F).bottom(BOTTOM_H);
        float y = ticketRect.y() + Math.max(0, (ticketRect.h() - ticketNeeded()) / 2) + 8;
        winLabelY = y + 5;
        y += 12;
        float winRowW = winCount * winW + (winCount - 1) * WIN_GAP;
        float wx = ticketRect.cx() - winRowW / 2;
        float winY = y;
        for (int i = 0; i < winCount; i++) cellRects[i] = new UiRect(wx + i * (winW + WIN_GAP), winY, winW, winH).snap(ui());
        y += winH + 8;
        perfY = y + 3;
        y += 6 + 8;
        myLabelY = y + 5;
        y += 12;
        float gridW = cols * cellW + (cols - 1) * cellGap;
        float gx = ticketRect.cx() - gridW / 2;
        for (int b = 0; b < cells; b++) {
            cellRects[winCount + b] = new UiRect(gx + (b % cols) * (cellW + cellGap), y + (b / cols) * (cellH + cellGap), cellW, cellH)
                    .snap(ui());
        }
        float gridBottom = y + gridH();
        gridArea = new UiRect(ticketRect.x(), winY - 3, ticketRect.w(), gridBottom - winY + 6);
        stampCx = ticketRect.cx();
        stampCy = y + gridH() / 2;
        stampR = Mth.clamp(Math.min(gridH(), gridW / 3) / 2 + 6, 20.0F, 34.0F);
    }

    // ================================================================== 缁樺埗

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        int tc = UiTheme.opaque(TicketColors.of(round.typeId));
        int dark = UiTheme.opaque(TicketColors.dark(round.typeId));
        drawWindow(f, panel, titleText, tc);
        Canvas c = f.canvas();
        UiRect head = headerRect(panel);
        UiText.right(c, subText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, closeButtonRect(panel).x() - 6.0F, head.cy(), 150.0F);

        // ---- 褰╃エ鍗￠潰
        UiRect tk = ticketRect;
        UiDraw.gradient(c, tk, UiTheme.R_MD, UiTheme.lerp(dark, UiTheme.SURFACE, 0.55F), UiTheme.lerp(dark, UiTheme.INSET, 0.4F), true);
        UiDraw.fill(c, tk.x() + 1, tk.y(), tk.w() - 2, 3.0F, 1.5F, tc);
        UiDraw.stroke(c, tk, UiTheme.R_MD, f.hair(), UiTheme.alpha(tc, 0.45F));

        UiText.center(c, winLabel, true, UiTheme.FS_SMALL, UiTheme.lerp(tc, 0xFFFFFFFF, 0.55F), tk.cx(), winLabelY, tk.w() - 16);
        // 鎵撳瓟绾?+ 涓や晶缂哄彛
        for (float x = tk.x() + 12; x < tk.r() - 10; x += 6) UiDraw.fill(c, x, perfY, 3.0F, f.hair(), 0, UiTheme.alpha(tc, 0.5F));
        UiDraw.circle(c, tk.x(), perfY, 4.0F, 0xFF181B23);
        UiDraw.circle(c, tk.r(), perfY, 4.0F, 0xFF181B23);
        if (finished) {
            UiText.center(c, bannerText, true, UiTheme.FS_BODY, round.won() ? UiTheme.ACCENT : UiTheme.TEXT_DIM, tk.cx(), myLabelY, tk.w() - 16);
        } else {
            UiText.center(c, myLabel, true, UiTheme.FS_SMALL, UiTheme.lerp(tc, 0xFFFFFFFF, 0.55F), tk.cx(), myLabelY, tk.w() - 16);
        }

        // ---- 鎷栨嫿鍖哄煙蹇呴』鍏堢櫥璁帮紙鍚庣櫥璁扮殑鎺т欢浼樺厛鍛戒腑锛
        boolean canScratch = !finished && f.inputEnabled();
        if (canScratch) f.input().addDrag("scratch.area", gridArea, drag);

        for (int i = 0; i < cellRects.length; i++) drawCell(f, i);
        drawLinks(f);
        drawStamp(f);
        drawParticles(f);
        if (canScratch && f.hover(gridArea)) drawBrush(f);

        drawBottom(f, panel);
    }

    private float revealAge(int i, float now) {
        float t = revealT[i];
        if (t < 0.0F) return 99.0F; // 涓€寮€濮嬪氨宸叉彮鏅
        if (Float.isNaN(t)) return -1.0F;
        return now - t;
    }

    private void drawCell(UiFrame f, int i) {
        Canvas c = f.canvas();
        UiRect r = cellRects[i];
        boolean winCell = i < winCount;
        Draw d = drawAt(i);
        boolean rev = isRevealed(i);
        float now = f.time();
        float age = rev ? revealAge(i, now) : -1.0F;
        boolean shown = rev && age >= 0.0F;           // 宸插紑濮嬫彮鏅擄紙鍚秱灞傛笎闅愰樁娈碉級
        boolean hit = d != null && shown;
        int tier = d != null ? UiTheme.opaque(Tier.color(d.tier())) : 0;
        boolean linked = winCell && shown && winHitColor(i) != 0;

        float pulse = 0.5F + 0.5F * Mth.sin(now * 5.0F);
        int bg = winCell ? PAPER_WIN : PAPER;
        if (hit) bg = UiTheme.lerp(0xFFFFF0A8, tier, 0.18F + 0.14F * pulse);
        UiDraw.fill(c, r, UiTheme.R_SM, bg);
        int border = winCell ? 0xFFC9A44A : 0xFFB0A890;
        if (hit) border = UiTheme.lerp(tier, 0xFFFFB300, pulse * 0.5F);
        if (linked) border = winHitColor(i);
        UiDraw.stroke(c, r, UiTheme.R_SM, hit || linked ? f.hair() * 2 : f.hair(), border);

        // 鍙风爜
        float tcx = hit ? r.x() + (r.w() - 18.0F) / 2 : r.cx();
        float size = r.h() >= 26 ? 12.0F : 9.5F;
        UiText.center(c, numText[i], true, size, winCell || hit ? RED : INK, tcx, r.cy(), r.w() - (hit ? 22 : 6));

        // 濂栧搧鍥炬爣锛氭彮鏅撳悗寮瑰嚭
        if (hit) {
            float pa = (age - 0.10F) / 0.28F;
            if (pa > 0) {
                float s = UiMotion.easeOutBack(UiMotion.clamp01(pa));
                float icx = r.r() - 11.0F, icy = r.cy();
                f.items().addXf(d.prize().item(), icx, icy, 16.0F, s, 0.0F, 1.0F);
                if (d.prize().count() > 1 && pa >= 1.0F) {
                    String cnt = "×" + d.prize().count();
                    UiText.right(c, cnt, true, 6.0F, INK, r.r() - 2.5F, r.b() - 4.0F, 24.0F);
                }
                if (f.hover(new UiRect(icx - 8, icy - 8, 16, 16))) f.items().setHovered(d.prize().item());
            }
            // 鎻檽娑熸吉
            if (age < 0.5F) {
                float k = age / 0.5F;
                UiDraw.ring(c, r.cx(), r.cy(), r.w() * 0.35F + r.w() * 0.35F * UiMotion.easeOutCubic(k), 1.2F, UiTheme.alpha(tier, 1.0F - k));
            }
        }

        // 娑傚眰
        if (!rev || (age >= 0.0F && age < 0.24F)) {
            float fade = rev ? 1.0F - UiMotion.easeOutCubic(age / 0.24F) : 1.0F;
            drawCoating(f, i, r, fade);
        }
    }

    private int winHitColor(int winCell) {
        for (int i = winCount; i < winCount + cells; i++) {
            Draw d = drawAt(i);
            if (d != null && isRevealed(i) && winningCellFor(i) == winCell) return UiTheme.opaque(Tier.color(d.tier()));
        }
        return 0;
    }

    private void drawCoating(UiFrame f, int i, UiRect r, float alpha) {
        Canvas c = f.canvas();
        boolean hov = f.hover(r) && !finished;
        int saved = c.save();
        UiDraw.clipRound(c, r, UiTheme.R_SM);
        c.saveLayerAlpha(null, Math.round(255 * alpha));
        int top = hov ? 0xFFDDDEE6 : 0xFFD2D3DB, bot = hov ? 0xFFB6B8C4 : 0xFFA9ABB7;
        UiDraw.gradient(c, r, UiTheme.R_SM, top, bot, true);
        // 鎷変笣楂樺厜
        for (float x = r.x() - r.h(); x < r.r(); x += 9.0F) {
            UiDraw.line(c, x, r.b(), x + r.h() * 0.7F, r.y(), 0.8F, 0x1CFFFFFF);
        }
        if (clearedCount[i] == 0) {
            UiText.center(c, "?", true, r.h() >= 26 ? 11.0F : 9.0F, hov ? 0xFFFFFFFF : 0xFF7C7C88, r.cx(), r.cy(), r.w());
        }
        int n = strokeN[i];
        if (n > 0) {
            try (Paint p = new Paint()) {
                p.setAntiAlias(true);
                p.setBlendMode(BlendMode.CLEAR);
                float[] s = strokes[i];
                for (int k = 0; k < n; k++) c.drawCircle(r.x() + s[k * 2], r.y() + s[k * 2 + 1], BRUSH, p);
            }
        }
        c.restoreToCount(saved);
        // 娑傚眰杈圭紭涓€鍦堢粏绾匡紝璁╂病鍒紑鐨勬牸瀛愬儚涓€灞傚疄浣
        if (clearedCount[i] == 0) UiDraw.stroke(c, r, UiTheme.R_SM, f.hair(), 0x55FFFFFF);
    }

    /** 绗斿埛鍏夋爣锛氭偓鍋滄椂涓€鍦堢粏鐜紝鎸変綇鏃舵洿瀹炪€?*/
    private void drawBrush(UiFrame f) {
        float k = f.anims().hover("brush.press", dragging);
        UiDraw.ring(f.canvas(), f.mouseX(), f.mouseY(), BRUSH, f.hair(), UiTheme.alpha(0xFFFFFFFF, 0.35F + 0.4F * k));
    }

    /** 涓鍙风爜 鈫?濂栧搧鏍肩殑娴佸姩铏氱嚎銆?*/
    private void drawLinks(UiFrame f) {
        Canvas c = f.canvas();
        float flow = f.time() * 14.0F;
        for (int i = winCount; i < winCount + cells; i++) {
            Draw d = drawAt(i);
            if (d == null || !isRevealed(i)) continue;
            int w = winningCellFor(i);
            if (w < 0 || !isRevealed(w)) continue;
            if (revealAge(i, f.time()) < 0.2F) continue;
            UiRect a = cellRects[w], b = cellRects[i];
            float x0 = a.cx(), y0 = a.b(), x1 = b.cx(), y1 = b.y();
            int col = UiTheme.alpha(UiTheme.opaque(Tier.color(d.tier())), 0.75F);
            float len = (float) Math.hypot(x1 - x0, y1 - y0);
            if (len < 1) continue;
            float ux = (x1 - x0) / len, uy = (y1 - y0) / len;
            for (float s = -(flow % 8.0F); s < len; s += 8.0F) {
                float s0 = Math.max(0, s), s1 = Math.min(len, s + 4.0F);
                if (s1 <= s0) continue;
                UiDraw.line(c, x0 + ux * s0, y0 + uy * s0, x0 + ux * s1, y0 + uy * s1, 1.0F, col);
            }
        }
    }

    /** 鐩栫珷锛氣€滀腑濂栤€濈孩 / 鈥滄湭涓鈥濈伆锛岀牳鍦ㄧエ闈笂銆?*/
    private void drawStamp(UiFrame f) {
        if (!finished || finishedTime < 0) return;
        float t = (f.time() - finishedTime - STAMP_DELAY * 0.05F) / (STAMP_FALL * 0.05F);
        if (t <= 0) return;
        float fall = Mth.clamp(t, 0, 1);
        float scale = 2.6F - 1.6F * fall * fall;
        boolean won = round.won();
        int col = won ? 0xFFD03030 : 0xFF8A8A92;
        float a = Mth.clamp(fall * 1.5F, 0, 1) * (won ? 0.82F : 0.6F);
        Canvas c = f.canvas();
        int saved = c.save();
        c.translate(stampCx, stampCy);
        c.rotate(-14.0F);
        c.scale(scale, scale);
        UiDraw.ring(c, 0, 0, stampR - 1.5F, 3.0F, UiTheme.alpha(col, a));
        UiDraw.ring(c, 0, 0, stampR - 6.0F, 1.0F, UiTheme.alpha(col, a));
        String text = won ? stampWon : stampLost;
        float size = Math.min(14.0F, (stampR - 8.0F) * 2.0F / Math.max(1, text.length()) * 0.95F);
        UiText.center(c, text, true, size, UiTheme.alpha(col, a), 0, 0, stampR * 2);
        c.restoreToCount(saved);
        // 钀界偣娑熸吉
        float land = (f.time() - finishedTime - (STAMP_DELAY + STAMP_FALL) * 0.05F) / 0.4F;
        if (land > 0 && land < 1) UiDraw.ring(c, stampCx, stampCy, stampR + 30.0F * UiMotion.easeOutCubic(land), 1.2F, UiTheme.alpha(col, 0.5F * (1 - land)));
    }

    // ---- 搴曟爮

    private void drawBottom(UiFrame f, UiRect panel) {
        Canvas c = f.canvas();
        UiRect b = bottomRect;
        float total = Long.bitCount(round.allMask());
        float done = Long.bitCount(revealed & round.allMask());
        UiRect bar = new UiRect(b.x() + 2, b.y() + 3, b.w() - 4 - 34, 4.0F);
        UiWidgets.progress(f, "scratch.prog", bar, total > 0 ? done / total : 1.0F, finished ? UiTheme.SUCCESS : UiTheme.ACCENT, -1.0F, false);
        UiText.right(c, progText, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, b.r() - 2, bar.cy(), 32.0F);
        UiRect row = b.bottom(UiTheme.CTRL_H);
        if (!finished) {
            UiText.left(c, waiting ? loadingText : hintText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, row.x() + 2, row.cy(), row.w() - 110.0F);
            float w = UiText.width(revealAllText, true, UiTheme.FS_BODY) + 16.0F;
            UiWidgets.button(f, "reveal.all", row.right(w), revealAllText, Kind.SECONDARY, !waiting, this::revealAll);
            return;
        }
        drawActionButtons(f, row, "p.", true);
    }

    /** 缁撴灉鎸夐挳锛歔濂栧搧]锛堝彲閫夛級[瀹屾垚] [鍐嶆潵涓€寮燷锛屽彸瀵归綈銆俶odal=true 鏃剁敤鈥滅湅绁ㄩ潰鈥濅唬鏇库€滃鍝佲€濄€?*/
    private void drawActionButtons(UiFrame f, UiRect row, String prefix, boolean page) {
        Canvas c = f.canvas();
        float gap = 4.0F;
        float x = row.r();
        if (offerAgain) {
            float w = Math.max(70.0F, UiText.width(againText, true, UiTheme.FS_BODY) + 16.0F);
            x -= w;
            UiWidgets.button(f, prefix + "again", new UiRect(x, row.y(), w, row.h()), againText, Kind.PRIMARY,
                    !waiting && (!source.hub() || source.canAgain()), () -> finish(true, againShop));
            x -= gap;
        }
        float w = Math.max(70.0F, UiText.width(doneText, true, UiTheme.FS_BODY) + 16.0F);
        x -= w;
        UiWidgets.button(f, prefix + "done", new UiRect(x, row.y(), w, row.h()), doneText, offerAgain ? Kind.SECONDARY : Kind.PRIMARY,
                !waiting, () -> finish(false, false));
        x -= gap;
        String side = page ? prizesText : viewTicketText;
        if ((page && round.won()) || !page) {
            float sw = UiText.width(side, true, UiTheme.FS_BODY) + 16.0F;
            x -= sw;
            if (x > row.x()) {
                UiWidgets.button(f, prefix + "side", new UiRect(x, row.y(), sw, row.h()), side, Kind.GHOST, true,
                        page ? this::openSummary : this::closeModal);
            }
        }
        if (waiting) UiText.left(c, loadingText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, row.x() + 2, row.cy(), Math.max(10.0F, x - row.x() - 6.0F));
    }

    // ================================================================== 濂栧搧寮圭獥锛堝崄杩炴椂涓哄睍绀哄锛?
    @Override
    protected void drawModal(UiFrame f, UiRect panel) {
        if (!summaryOpen && sumOrder.isEmpty()) return;
        Canvas c = f.canvas();
        List<Draw> wins = new ArrayList<>();
        for (Draw d : round.draws) if (d.won()) wins.add(d);
        wins.sort(Comparator.comparingInt(Draw::tier).reversed());
        int best = wins.isEmpty() ? 0 : wins.get(0).tier();
        boolean rad = round.hasAnyRadiance();
        int accent = rad ? UiTheme.PINK : UiTheme.opaque(Tier.color(best));

        float tile = 28.0F, gap = 5.0F;
        int n = sumOrder.size();
        int maxCols = Math.max(1, (int) ((panel.w() - 40.0F + gap) / (tile + gap)));
        int sc = Mth.clamp(wallMode() ? (n > 5 ? (n + 1) / 2 : n) : n, 1, Math.min(8, maxCols));
        int srows = (n + sc - 1) / sc;
        boolean hasBp = !round.byproducts.isEmpty();
        float boxW = Math.max(260.0F, sc * (tile + gap) - gap + 28.0F);
        float boxH = 28 + 40 + srows * (tile + gap) + (hasBp ? 14 : 0) + 6 + UiTheme.CTRL_H + 10;
        boxW = Math.min(boxW, panel.w() - 8.0F);
        boxH = Math.min(boxH, panel.h() - 4.0F);
        UiRect box = new UiRect(panel.cx() - boxW / 2, panel.cy() - boxH / 2, boxW, boxH).snap(f.ui());
        UiRect in = UiWidgets.modalFrame(f, box, t("gui.lottery.summary.title", round.typeName), accent, this::closeModal);

        float since = f.time() - summaryOpenTime;
        UiText.center(c, rad ? t("gui.lottery.summary.headline_radiance") : t("gui.lottery.summary.headline"), true, UiTheme.FS_HERO,
                rad ? 0xFFFF9AD5 : UiTheme.ACCENT, in.cx(), in.y() + 9.0F, in.w());
        UiText.center(c, t("gui.lottery.summary.sub", wins.size(), Tier.name(best)), false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM,
                in.cx(), in.y() + 24.0F, in.w());

        float gy = in.y() + 34.0F;
        for (int i = 0; i < n; i++) {
            int row = i / sc, col = i % sc;
            int inRow = Math.min(sc, n - row * sc);
            float x = in.cx() - (inRow * (tile + gap) - gap) / 2 + col * (tile + gap);
            UiRect r = new UiRect(x, gy + row * (tile + gap), tile, tile);
            int index = sumOrder.get(i);
            Draw d = round.draws.get(index);
            float enter = UiMotion.stagger(since - 0.12F, i, 0.05F, UiTheme.ENTER_S);
            if (d.won()) {
                int tcol = round.isRadiance(index) ? 0xFFFF7EB6 : Tier.color(d.tier());
                UiWidgets.itemSlot(f, UiMotion.Anims.key("sum", i), r, d.prize().item(), tcol, round.isUpWon(index), enter);
                if (enter >= 0.9F && d.prize().count() > 1) {
                    UiText.right(c, "×" + d.prize().count(), true, 6.0F, UiTheme.TEXT, r.r() - 2, r.b() - 5.0F, 24.0F);
                }
                if (source.isNew(index) && enter > 0.5F) UiWidgets.pill(f, r.r() - 17.0F, r.y(), "NEW", 0xFFFF5A3C, true);
            } else if (enter > 0.01F) {
                UiDraw.fill(c, r, UiTheme.R_SM, UiTheme.alpha(UiTheme.INSET, enter));
                UiText.center(c, "...", false, UiTheme.FS_BODY, UiTheme.alpha(UiTheme.TEXT_MUTE, enter), r.cx(), r.cy(), tile);
            }
        }
        float by = gy + srows * (tile + gap);
        if (hasBp) {
            UiText.center(c, bpText(), false, UiTheme.FS_SMALL, UiTheme.CYAN, in.cx(), by + 3.0F, in.w());
        }
        drawActionButtons(f, in.bottom(UiTheme.CTRL_H), "m.", false);
    }

    private String bp;

    private String bpText() {
        if (bp == null) bp = t("gui.lottery.summary.byproducts", Prize.summary(round.byproducts));
        return bp;
    }
}
