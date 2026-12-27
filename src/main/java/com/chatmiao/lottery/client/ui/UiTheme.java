package com.chatmiao.lottery.client.ui;

/**
 * 设计 token：颜色 / 字号 / 间距 / 圆角 / 动效时长。所有界面只引用这里，不要在界面里写裸色值和魔法数。
 * <p>
 * 单位说明：长度单位是「UI 单位」，1 单位在 UiScreen 选定的整数缩放下 = {@code ui} 个物理像素，
 * 大致对应原版 GUI 缩放下的 1 个 GUI 像素（原版字高 9，所以正文 8 单位）。颜色全部是 ARGB。
 */
public final class UiTheme {
    private UiTheme() {}

    // ---- 表面
    public static final int SCRIM = 0xFF05070B;          // 遮罩基色（alpha 由动画决定）
    public static final int PANEL_TOP = 0xF61D212B;
    public static final int PANEL_BOTTOM = 0xF6151820;
    public static final int PANEL_BORDER = 0xFF343B4A;
    public static final int HIGHLIGHT = 0x16FFFFFF;      // 面板顶部 1px 高光
    public static final int SURFACE = 0xFF222733;        // 卡片 / 行
    public static final int SURFACE_HOVER = 0xFF2A3040;
    public static final int SURFACE_SELECTED = 0xFF2A3552;
    public static final int INSET = 0xFF14171D;          // 凹槽：进度条底、物品格底
    public static final int BORDER = 0xFF343B4A;
    public static final int DIVIDER = 0x22FFFFFF;
    public static final int MODAL_PANEL = 0xFF1B1F29;

    // ---- 文字
    public static final int TEXT = 0xFFEDEFF4;
    public static final int TEXT_DIM = 0xFFA5ADBC;
    public static final int TEXT_MUTE = 0xFF6C7587;
    public static final int TEXT_ON_ACCENT = 0xFF241A08;

    // ---- 强调色
    public static final int ACCENT = 0xFFF2B84B;         // 金：主操作、标题
    public static final int ACCENT_DARK = 0xFFD99A2B;
    public static final int CYAN = 0xFF5CCFE6;           // 信息、定轨、限次
    public static final int PINK = 0xFFFF7EB6;           // UP / 明光
    public static final int ORANGE = 0xFFE69500;         // 大保底、限时
    public static final int DANGER = 0xFFE5646E;
    public static final int SUCCESS = 0xFF58C27D;

    // ---- 字号（单位）
    public static final float FS_CAPTION = 6.0F;
    public static final float FS_SMALL = 7.0F;
    public static final float FS_BODY = 8.0F;
    public static final float FS_LABEL = 8.5F;
    public static final float FS_TITLE = 10.5F;
    public static final float FS_HERO = 14.0F;

    // ---- 间距 / 圆角 / 控件尺寸
    public static final float SP1 = 2.0F, SP2 = 4.0F, SP3 = 6.0F, SP4 = 8.0F, SP5 = 12.0F, SP6 = 16.0F;
    public static final float R_SM = 3.0F, R_MD = 5.0F, R_LG = 8.0F;
    public static final float CTRL_H = 18.0F;
    public static final float CTRL_H_SM = 15.0F;
    public static final float ROW_H = 30.0F;
    public static final float TILE = 22.0F;
    public static final float ICON_ITEM = 16.0F;         // 原版物品图标边长

    // ---- 动效（秒 / 毫秒）
    public static final float OPEN_S = 0.22F;
    public static final float CLOSE_S = 0.14F;
    public static final float MODAL_S = 0.18F;
    public static final float HOVER_IN_MS = 55.0F;
    public static final float HOVER_OUT_MS = 130.0F;
    public static final float STAGGER_S = 0.028F;
    public static final float ENTER_S = 0.26F;

    // ---- 颜色工具
    public static int alpha(int argb, float mul) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, mul)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int withAlpha(int rgb, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0x00FFFFFF);
    }

    public static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0x00FFFFFF);
    }

    public static int lerp(int from, int to, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        if (t <= 0.0F) return from;
        if (t >= 1.0F) return to;
        int a = Math.round(((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
        int r = Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int g = Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int b = Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 把颜色压暗到 mul 倍（保持 alpha）。 */
    public static int darken(int argb, float mul) {
        int r = Math.round(((argb >> 16) & 0xFF) * mul), g = Math.round(((argb >> 8) & 0xFF) * mul), b = Math.round((argb & 0xFF) * mul);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
