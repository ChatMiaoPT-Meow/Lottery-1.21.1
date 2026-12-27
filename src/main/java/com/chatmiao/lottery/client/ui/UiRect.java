package com.chatmiao.lottery.client.ui;

/**
 * 不可变矩形 + 切分工具。布局只在尺寸变化时算一次并缓存成字段，绘制和命中读同一份，所以不会“画的和点的不一致”。
 * <pre>
 *   UiRect body = panel.inset(8);
 *   UiRect header = body.top(24);
 *   body = body.dropTop(24 + 6);
 *   UiRect[] cols = body.cols(3, 4);
 * </pre>
 */
public record UiRect(float x, float y, float w, float h) {
    public static final UiRect EMPTY = new UiRect(0, 0, 0, 0);

    public float r() { return x + w; }
    public float b() { return y + h; }
    public float cx() { return x + w * 0.5F; }
    public float cy() { return y + h * 0.5F; }
    public boolean isEmpty() { return w <= 0.0F || h <= 0.0F; }

    public boolean contains(float px, float py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    public UiRect inset(float all) { return inset(all, all, all, all); }
    public UiRect inset(float horizontal, float vertical) { return inset(horizontal, vertical, horizontal, vertical); }

    public UiRect inset(float left, float top, float right, float bottom) {
        return new UiRect(x + left, y + top, Math.max(0, w - left - right), Math.max(0, h - top - bottom));
    }

    public UiRect outset(float all) { return inset(-all); }
    public UiRect offset(float dx, float dy) { return new UiRect(x + dx, y + dy, w, h); }
    public UiRect withX(float nx) { return new UiRect(nx, y, w, h); }
    public UiRect withY(float ny) { return new UiRect(x, ny, w, h); }
    public UiRect withW(float nw) { return new UiRect(x, y, Math.max(0, nw), h); }
    public UiRect withH(float nh) { return new UiRect(x, y, w, Math.max(0, nh)); }

    /** 取上 / 下 / 左 / 右一条。 */
    public UiRect top(float th) { return new UiRect(x, y, w, Math.min(h, th)); }
    public UiRect bottom(float bh) { float v = Math.min(h, bh); return new UiRect(x, y + h - v, w, v); }
    public UiRect left(float lw) { return new UiRect(x, y, Math.min(w, lw), h); }
    public UiRect right(float rw) { float v = Math.min(w, rw); return new UiRect(x + w - v, y, v, h); }

    /** 去掉上 / 下 / 左 / 右一条，返回剩余部分。 */
    public UiRect dropTop(float th) { float v = Math.min(h, th); return new UiRect(x, y + v, w, h - v); }
    public UiRect dropBottom(float bh) { return new UiRect(x, y, w, Math.max(0, h - bh)); }
    public UiRect dropLeft(float lw) { float v = Math.min(w, lw); return new UiRect(x + v, y, w - v, h); }
    public UiRect dropRight(float rw) { return new UiRect(x, y, Math.max(0, w - rw), h); }

    /** 在本矩形内居中放一个 nw×nh 的矩形（超出时被压缩）。 */
    public UiRect centered(float nw, float nh) {
        float cw = Math.min(nw, w), ch = Math.min(nh, h);
        return new UiRect(x + (w - cw) * 0.5F, y + (h - ch) * 0.5F, cw, ch);
    }

    /** 水平等分成 n 列，列间距 gap。 */
    public UiRect[] cols(int n, float gap) {
        UiRect[] out = new UiRect[n];
        float cw = (w - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) out[i] = new UiRect(x + i * (cw + gap), y, cw, h);
        return out;
    }

    /** 垂直等分成 n 行，行间距 gap。 */
    public UiRect[] rows(int n, float gap) {
        UiRect[] out = new UiRect[n];
        float rh = (h - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) out[i] = new UiRect(x, y + i * (rh + gap), w, rh);
        return out;
    }

    /** 与另一个矩形求交（无交集返回 {@link #EMPTY}）。 */
    public UiRect intersect(UiRect o) {
        float nx = Math.max(x, o.x), ny = Math.max(y, o.y);
        float nr = Math.min(r(), o.r()), nb = Math.min(b(), o.b());
        return nr <= nx || nb <= ny ? EMPTY : new UiRect(nx, ny, nr - nx, nb - ny);
    }

    /** 吸附到物理像素网格（ui = 物理像素 / 单位），让边缘清晰不发虚。 */
    public UiRect snap(float ui) {
        float nx = Math.round(x * ui) / ui, ny = Math.round(y * ui) / ui;
        float nr = Math.round((x + w) * ui) / ui, nb = Math.round((y + h) * ui) / ui;
        return new UiRect(nx, ny, nr - nx, nb - ny);
    }
}
