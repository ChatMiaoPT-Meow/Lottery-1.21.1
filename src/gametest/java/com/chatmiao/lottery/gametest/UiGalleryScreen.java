package com.chatmiao.lottery.gametest;

import com.chatmiao.lottery.client.ui.UiControls;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiDropdown;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiInput;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiScroll;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 开发用控件陈列室（只在 gametest 源集，不进正式 jar）：把 UiControls / UiDropdown / UiScroll.list / 拖拽 / 物品变换动画
 * 摆在一个界面里，截图验证用。{@code ScreenshotDemo} 的 uidemo 模式会打开它。
 * 新增控件后先在这里加一行，再去改正式界面。
 */
public final class UiGalleryScreen extends UiScreen {
    private UiRect left = UiRect.EMPTY, right = UiRect.EMPTY;
    private boolean t1 = true, t2;
    private int cyc = 1;
    private long num = 10;
    private int pick = 1;
    private float slider = 0.4F;
    private final UiDropdown dropdown = new UiDropdown();
    private final UiScroll listScroll = new UiScroll();
    private final List<float[]> scratch = new ArrayList<>();
    private UiRect scratchRect = UiRect.EMPTY, dropRect = UiRect.EMPTY, t1Rect = UiRect.EMPTY;
    private int dragCount;
    private static final String[] CYC = {"普通", "优良", "稀有", "史诗", "传说"};
    private static final String[] PICKS = {"永久池", "限时池", "武器池", "新手池", "联动池", "测试池", "归档池", "备用池"};
    private static final ItemStack DIAMOND = new ItemStack(Items.DIAMOND);
    private static final ItemStack INGOT = new ItemStack(Items.GOLD_INGOT);
    private static final ItemStack BLOCK = new ItemStack(Items.GOLD_BLOCK);
    private static final ItemStack STAR = new ItemStack(Items.NETHER_STAR);
    private static final ItemStack SWORD = new ItemStack(Items.DIAMOND_SWORD);

    public UiGalleryScreen() {
        super(Component.literal("UI Gallery"));
    }

    @Override
    protected Size designSize() {
        return new Size(480, 280, 560, 330);
    }

    @Override
    protected void layout(UiRect panel) {
        UiRect body = panel.inset(8, HEADER_H + 6, 8, 8);
        left = body.left(210);
        right = body.dropLeft(218);
    }

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        drawWindow(f, panel, "控件陈列室", UiTheme.ACCENT);
        Canvas c = f.canvas();
        float y = left.y();
        float rh = 18.0F;
        t1Rect = new UiRect(left.x(), y, left.w(), rh);
        UiControls.toggleRow(f, "t1", t1Rect, "开启卡池", t1, true, () -> t1 = !t1);
        y += rh + 2;
        UiControls.toggleRow(f, "t2", new UiRect(left.x(), y, left.w(), rh), "禁用状态的开关", t2, false, () -> t2 = !t2);
        y += rh + 4;
        UiText.left(c, "品质（循环选择）", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, left.x() + 2, y + 7, 100);
        UiControls.stepper(f, "cyc", new UiRect(left.x() + 90, y, left.w() - 90, 15), CYC[cyc], true,
                d -> cyc = Math.floorMod(cyc + d, CYC.length));
        y += 20;
        UiText.left(c, "抽数（长按连发）", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, left.x() + 2, y + 7, 100);
        UiControls.numberStepper(f, "num", new UiRect(left.x() + 90, y, left.w() - 90, 15), num, 0, 9999, 1, "抽", v -> num = v);
        y += 20;
        UiText.left(c, "概率（滑块）", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, left.x() + 2, y + 6, 100);
        UiControls.slider(f, "slider", new UiRect(left.x() + 90, y, left.w() - 90, 12), slider, UiTheme.CYAN, v -> slider = v);
        y += 18;
        UiText.left(c, "卡池（下拉）", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, left.x() + 2, y + 7, 100);
        dropRect = new UiRect(left.x() + 90, y, left.w() - 90, 15);
        // 列表先画，下拉菜单延后绘制，会盖在列表上面
        UiRect listRect = new UiRect(left.x(), y + 22, left.w(), left.b() - (y + 22));
        listScroll.list(f, listRect, 24, 16, 2, (ff, i, row) -> {
            float h = UiWidgets.row(ff, "list" + i, row, i == 2, UiTheme.ACCENT, () -> { });
            UiText.left(ff.canvas(), "滚动列表第 " + (i + 1) + " 行", false, UiTheme.FS_BODY, UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, h),
                    row.x() + 8, row.cy(), row.w() - 12);
        });
        dropdown.draw(f, "dd", dropRect, PICKS, pick, "选择…", true, i -> pick = i);

        // ---- 右侧：物品变换动画
        UiRect fx = right.top(120);
        UiWidgets.card(f, fx, UiTheme.R_MD, UiTheme.INSET, UiTheme.BORDER);
        UiText.left(c, "物品变换（缩放 / 旋转 / 渐隐 / 翻牌）", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, fx.x() + 6, fx.y() + 8, fx.w() - 12);
        float t = f.time();
        float cy = fx.y() + 62;
        float x0 = fx.x() + fx.w() / 10;
        float step = fx.w() / 5;
        f.items().addXf(DIAMOND, x0, cy, 16, 1.6F + 0.5F * (float) Math.sin(t * 2), t * 90, 1.0F);
        f.items().addXf(INGOT, x0 + step, cy, 16, 2.0F, 0, 0.5F + 0.5F * (float) Math.sin(t * 2));
        f.items().addFlip(SWORD, x0 + step * 2, cy, 16 * 2, Math.abs((float) Math.cos(t * 2)), 1.0F);
        f.items().addXf(BLOCK, x0 + step * 3, cy, 16, 2.0F, t * -60, 0.5F + 0.5F * (float) Math.sin(t * 2));
        f.items().addXf(STAR, x0 + step * 4, cy, 16, 2.0F, 45, 0.5F);
        String[] names = {"旋转+脉冲", "渐隐(扁平)", "翻牌", "方块渐隐+旋转", "半透明 45°"};
        for (int i = 0; i < 5; i++) {
            UiText.center(c, names[i], false, UiTheme.FS_CAPTION, UiTheme.TEXT_MUTE, x0 + step * i, fx.b() - 12, step - 2);
        }
        f.items().add(DIAMOND, fx.r() - 24, fx.y() + 2, 16, false); // 对照：普通物品

        // ---- 右下：拖拽区
        scratchRect = right.dropTop(128);
        UiWidgets.card(f, scratchRect, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiText.center(c, "按住拖动：" + dragCount + " 个点", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, scratchRect.cx(), scratchRect.y() + 8, scratchRect.w() - 8);
        UiRect pad = scratchRect.inset(8, 16, 8, 8);
        f.clipPush(pad);
        for (float[] p : scratch) UiDraw.circle(c, p[0], p[1], 5.0F, UiTheme.alpha(UiTheme.CYAN, 0.7F));
        f.clipPop();
        f.input().addDrag("scratch", pad, new UiInput.Drag() {
            @Override public void down(float x, float y) { stamp(x, y); }
            @Override public void move(float x, float y) { stamp(x, y); }
        });
    }

    private void stamp(float x, float y) {
        scratch.add(new float[]{x, y});
        dragCount++;
        if (scratch.size() > 600) scratch.remove(0);
    }

    // ------------------------------------------------------------------ 截图脚本用：模拟鼠标（单位坐标 → GUI 坐标）

    private void clickUnits(float ux, float uy) {
        float k = frame().unitsToGui();
        mouseClicked(ux * k, uy * k, 0);
        mouseReleased(ux * k, uy * k, 0);
    }

    public void demoToggle() {
        clickUnits(t1Rect.cx(), t1Rect.cy());
    }

    public void demoOpenDropdown() {
        clickUnits(dropRect.cx(), dropRect.cy());
    }

    public void demoScratch() {
        float k = frame().unitsToGui();
        float x0 = scratchRect.x() + 20, y0 = scratchRect.cy() + 6;
        mouseClicked(x0 * k, y0 * k, 0);
        for (int i = 1; i <= 40; i++) {
            float x = x0 + i * 6;
            float y = y0 + (float) Math.sin(i * 0.4) * 14;
            mouseDragged(x * k, y * k, 0, 6 * k, 0);
        }
        mouseReleased((x0 + 240) * k, y0 * k, 0);
    }
}
