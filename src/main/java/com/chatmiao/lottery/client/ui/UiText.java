package com.chatmiao.lottery.client.ui;

import com.atom.lib.font.FontId;
import com.atom.lib.layout.Constraints;
import com.atom.lib.text.TextLayout;
import com.atom.lib.text.TextRequest;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.TextLine;
import io.github.humbleui.skija.shaper.Shaper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Skija 文字：测量 + 绘制（单位：UI 单位），在 AtomLib {@code TextService} 之上加了三层省事 / 省帧的东西：
 * <ol>
 *   <li><b>颜色不进布局</b>：TextRequest 的颜色是缓存键的一部分，悬停渐变色每帧不同就会每帧重新排版。
 *       这里排版一律用白色，绘制时再给颜色，所以动画颜色 / 透明度不会破坏缓存；</li>
 *   <li><b>排版结果再缓存成 TextLine</b>：AtomLib 的 {@code draw} 每次都重新 shape（新建 Paint / Shaper / Font），
 *       这里按布局对象缓存 shape 结果，静态文字每帧只剩一次 drawTextLine；</li>
 *   <li><b>清洗输入</b>：TextRequest 拒绝控制字符 / 双向文本；字体子集没有的符号（✦ ✉ ◀ ▶ ↳ 等）换成有的近似字符。</li>
 * </ol>
 * 限宽会被量化到 0.25 单位，动画中的宽度变化不会撑爆缓存。全部在渲染线程使用。
 */
public final class UiText {
    public enum Align { LEFT, CENTER, RIGHT }

    private static final int MAX_LENGTH = 4096;
    private static final int SHAPED_CAPACITY = 640;
    private static final Paint PAINT = new Paint().setAntiAlias(true);
    private static Shaper shaper;
    private static float pixelScale = 1.0F;
    private static long shapedGeneration = Long.MIN_VALUE;

    private record Shaped(TextLine[] lines, float[] xs, float[] ys) {
        void close() {
            for (TextLine l : lines) {
                try { l.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static final LinkedHashMap<TextLayout, Shaped> SHAPED = new LinkedHashMap<>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<TextLayout, Shaped> eldest) {
            if (size() > SHAPED_CAPACITY) {
                eldest.getValue().close();
                return true;
            }
            return false;
        }
    };

    /** 一级缓存：同样的 (文字, 字重, 字号, 限宽, 行数) 直接取回排版，省掉 TextRequest 构造时对每个码点的校验。 */
    private record Key(String s, boolean bold, float size, float maxW, int lines) {}

    private static final LinkedHashMap<Key, TextLayout> LAYOUTS = new LinkedHashMap<>(512, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, TextLayout> eldest) {
            return size() > 2048;
        }
    };

    private UiText() {}

    /**
     * 每帧开始由 UiScreen 调用一次：记录物理像素 / 单位（把文字原点吸附到物理像素，避免发虚），
     * 并检查字体是否重载过（重载后所有缓存作废）。
     */
    static void beginFrame(float ui) {
        pixelScale = Math.max(0.25F, ui);
        long gen = UiRuntime.text().fontGeneration();
        if (gen != shapedGeneration) {
            for (Shaped sh : SHAPED.values()) sh.close();
            SHAPED.clear();
            LAYOUTS.clear();
            shapedGeneration = gen;
        }
    }

    static void releaseNative() {
        for (Shaped s : SHAPED.values()) s.close();
        SHAPED.clear();
        LAYOUTS.clear();
        shapedGeneration = Long.MIN_VALUE;
        if (shaper != null) {
            try { shaper.close(); } catch (Throwable ignored) {}
            shaper = null;
        }
    }

    // ------------------------------------------------------------------ 清洗

    /** 没有需要处理的字符时原样返回同一个 String（零分配）。 */
    public static String sanitize(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        int n = Math.min(raw.length(), MAX_LENGTH);
        boolean dirty = raw.length() > MAX_LENGTH;
        for (int i = 0; i < n && !dirty; i++) {
            char c = raw.charAt(i);
            if (c < 0x20 && c != '\n') dirty = true;
            else if (c == '§' || c == 0x7F || (c >= 0x80 && c < 0xA0)) dirty = true;
            else if (c >= 0x590 || c == 0x2726 || c == 0x2709 || c == 0x2714) {
                if (needsFix(c) || Character.isSurrogate(c)) dirty = true;
            }
        }
        if (!dirty) return raw;
        StringBuilder out = new StringBuilder(n);
        int i = 0;
        while (i < raw.length() && out.length() < MAX_LENGTH) {
            char c = raw.charAt(i);
            if (c == '§') { // 原版格式码连同后一个字符一起丢弃
                i += 2;
                continue;
            }
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\n') { out.append('\n'); continue; }
            if (cp == '\r' || cp == '\t') { out.append(' '); continue; }
            if (Character.isISOControl(cp)) continue;
            if (Character.isSurrogate((char) cp) && cp < 0x10000) { out.append('?'); continue; }
            String mapped = map(cp);
            if (mapped != null) { out.append(mapped); continue; }
            byte dir = Character.getDirectionality(cp);
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069)) {
                out.append('?');
                continue;
            }
            out.appendCodePoint(cp);
        }
        return out.toString();
    }

    private static boolean needsFix(char c) {
        if (map(c) != null) return true;
        byte dir = Character.getDirectionality(c);
        return dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                || (c >= 0x202A && c <= 0x202E) || (c >= 0x2066 && c <= 0x2069);
    }

    /** 字体子集里没有的常用符号 → 有的近似字符。 */
    private static String map(int cp) {
        return switch (cp) {
            case 0x2726, 0x2727 -> "★"; // ✦ ✧ -> ★
            case 0x2709 -> "";               // ✉（用 UiIcons.mail 画）
            case 0x2714 -> "✓";         // ✔ -> ✓
            case 0x21B3 -> "→";         // ↳ -> →
            case 0x25C0 -> "‹";         // ◀ -> ‹
            case 0x25B6 -> "›";         // ▶ -> ›
            case 0x2666 -> "◆";         // ♦ -> ◆
            default -> null;
        };
    }

    // ------------------------------------------------------------------ 排版

    private static float quant(float maxW) {
        return maxW > 0.0F ? Math.max(0.25F, (float) Math.floor(maxW * 4.0F) / 4.0F) : 0.0F;
    }

    /** 排版（白色，供缓存）。maxW≤0 表示不限宽；限宽时超出 maxLines 行以省略号截断。s 为 null 当空串。 */
    public static TextLayout layout(String s, boolean bold, float size, float maxW, int maxLines) {
        if (s == null) s = "";
        float q = quant(maxW);
        int lines = Math.max(1, maxLines);
        Key key = new Key(s, bold, size, q, lines);
        TextLayout hit = LAYOUTS.get(key);
        if (hit != null) return hit;
        FontId font = bold ? UiRuntime.BOLD : UiRuntime.REGULAR;
        Constraints.Axis w = q > 0 ? Constraints.Axis.atMost(q) : Constraints.Axis.undefined();
        TextLayout built = UiRuntime.text().layout(new TextRequest(sanitize(s), font, Math.max(3.5F, size), 0xFFFFFFFF,
                lines, q > 0), new Constraints(w, Constraints.Axis.undefined()));
        LAYOUTS.put(key, built);
        return built;
    }

    /** 单行自然宽度。 */
    public static float width(String s, boolean bold, float size) {
        if (s == null || s.isEmpty()) return 0.0F;
        return layout(s, bold, size, 0, 1).size().width();
    }

    /** 自然宽度，但不超过 maxW（用来按文字撑开按钮 / 标签）。 */
    public static float widthClamped(String s, boolean bold, float size, float maxW) {
        return Math.min(maxW, width(s, bold, size));
    }

    /** 自动换行后的总高度。 */
    public static float wrappedHeight(String s, boolean bold, float size, float maxW, int maxLines) {
        if (s == null || s.isEmpty()) return 0.0F;
        return layout(s, bold, size, maxW, maxLines).size().height();
    }

    // ------------------------------------------------------------------ 绘制

    /**
     * 单行：在 [x, x+maxW] 内按 align 对齐，以 cy 垂直居中；超宽以省略号截断，<b>绝不越出 x+maxW</b>。
     * 返回实际绘制宽度。
     */
    public static float draw(Canvas c, String s, boolean bold, float size, int color,
                             float x, float cy, float maxW, Align align) {
        if (s == null || s.isEmpty() || maxW <= 0.5F || (color >>> 24) == 0) return 0.0F;
        TextLayout l = layout(s, bold, size, maxW, 1);
        float w = l.size().width();
        float dx = switch (align) {
            case LEFT -> x;
            case CENTER -> x + (maxW - w) * 0.5F;
            case RIGHT -> x + maxW - w;
        };
        dx = Math.max(x, Math.min(x + maxW - w, dx));
        drawLayout(c, l, color, dx, cy - l.size().height() * 0.5F);
        return w;
    }

    public static float left(Canvas c, String s, boolean bold, float size, int color, float x, float cy, float maxW) {
        return draw(c, s, bold, size, color, x, cy, maxW, Align.LEFT);
    }

    public static float center(Canvas c, String s, boolean bold, float size, int color, float cx, float cy, float maxW) {
        return draw(c, s, bold, size, color, cx - maxW * 0.5F, cy, maxW, Align.CENTER);
    }

    public static float right(Canvas c, String s, boolean bold, float size, int color, float rightX, float cy, float maxW) {
        return draw(c, s, bold, size, color, rightX - maxW, cy, maxW, Align.RIGHT);
    }

    /** 多行：y 为文字块顶部；返回占用高度。超过 maxLines 行以省略号截断。 */
    public static float wrapped(Canvas c, String s, boolean bold, float size, int color,
                                float x, float y, float maxW, int maxLines) {
        if (s == null || s.isEmpty() || maxW <= 2.0F) return 0.0F;
        TextLayout l = layout(s, bold, size, maxW, maxLines);
        if ((color >>> 24) != 0) drawLayout(c, l, color, x, y);
        return l.size().height();
    }

    /** 画一个已排版的布局（颜色在这里给）。 */
    public static void drawLayout(Canvas c, TextLayout l, int color, float x, float y) {
        if ((color >>> 24) == 0) return;
        Shaped sh = SHAPED.get(l);
        if (sh == null) {
            sh = shape(l);
            SHAPED.put(l, sh);
        }
        PAINT.setColor(color);
        float k = pixelScale;
        float sx = Math.round(x * k) / k;
        for (int i = 0; i < sh.lines.length; i++) {
            float by = Math.round((y + sh.ys[i]) * k) / k;
            c.drawTextLine(sh.lines[i], sx + sh.xs[i], by, PAINT);
        }
    }

    private static Shaped shape(TextLayout l) {
        if (shaper == null) shaper = Shaper.makeShapeDontWrapOrReorder();
        ArrayList<TextLine> lines = new ArrayList<>();
        ArrayList<Float> xs = new ArrayList<>();
        ArrayList<Float> ys = new ArrayList<>();
        for (TextLayout.Line line : l.lines()) {
            for (TextLayout.Run run : line.runs()) {
                try (Font font = UiRuntime.fonts().openFont(run.font(), l.request().size(), "")) {
                    lines.add(shaper.shapeLine(run.text(), font));
                }
                xs.add(run.x());
                ys.add(line.baseline());
            }
        }
        float[] fx = new float[xs.size()], fy = new float[ys.size()];
        for (int i = 0; i < fx.length; i++) { fx[i] = xs.get(i); fy[i] = ys.get(i); }
        return new Shaped(lines.toArray(new TextLine[0]), fx, fy);
    }
}
