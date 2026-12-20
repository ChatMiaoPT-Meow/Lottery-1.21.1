# Lottery 客户端 UI 迁移指南（AtomLib / Skija）

本文是改造其余界面的唯一参照。地基在 `client/ui/`，试点是 `client/GachaScreen.java`（916 行原版手绘 → 重写）。
读完本文 + 读一遍 `GachaScreen.java`，应当能直接照做。**第一阶段只保证编译通过；第二阶段（§11、§12）已在游戏里用 `uiDemoClient` 截图验证了卡池界面（4 种窗口 / 缩放）和新控件，并据此修了 §12.1 的坑。**

## 0. 决定与约束

- AtomLib 是**客户端必装前置**：`neoforge.mods.toml` 里 `type="required"`、`side="CLIENT"`，版本范围 `[0.4.0,)`（`gradle.properties` 的 `atomlib_version_range`）。**不再写“没装 AtomLib 就走原版”的分支。**
- 服务端代码**绝不能**引用 AtomLib / Skija / `client.ui.*`。这些类只能出现在 `client` 包下被客户端调用的路径里（Screen、ClientBridge 之类）。
- `module_shop` 仍是可选软依赖，继续走 `ShopCompat`（服务端）/ `ShopClientCompat(Impl)`（客户端）。`client/shop/GachaAddonPage` 用的是 Module-Shop 自己的 `Draw/Text` 渲染类，**和本地基无关，不要改它也不要让它依赖地基**。
- 保留所有功能、数据结构、网络包和 lang key；只重做 UI 层。需要新文案时同时加 `zh_cn.json` 和 `en_us.json`。

## 1. 构建

```powershell
# 在仓库目录执行；本仓库没有 .atomlib/maven，借 Module-Shop 里的（含 0.4.0），避免下载 100MB
./gradlew.bat compileJava --offline "-PatomlibMavenRepo=E:/心自安然项目/Module-Shop/.atomlib/maven"
# 顺便编译 gametest（ScreenshotDemo 等会 new GachaScreen / 调 setHistory）
./gradlew.bat compileJava compileGametestJava --offline "-PatomlibMavenRepo=E:/心自安然项目/Module-Shop/.atomlib/maven"
```

- `gradle/atomlib.gradle` 里 AtomLib 是 `compileOnly` + `localRuntime`（开发运行用），正式 jar 不打包。`-PatomlibMavenRepo` 指向的目录里没有 0.4.0 会直接抛错。
- 在 Bash 工具里写含中文路径的多个 heredoc 容易炸，改用 Write 工具写文件，或用 PowerShell。

## 2. 文件地图（`client/ui/`）

| 文件 | 职责 |
|---|---|
| `UiRuntime` | AtomLib 入口：运行时 / 字体 / `TextService`（CJK 断行）、全局单调帧号、`drawFrame` 编排一帧 Skija |
| `UiTheme` | **全部 token**：颜色、字号、间距、圆角、控件尺寸、动效时长、颜色工具（`alpha/lerp/darken/opaque`） |
| `UiRect` | 不可变矩形 + 切分（`inset/top/bottom/left/right/dropTop/…/cols/rows/centered/intersect/snap`） |
| `UiText` | 文字测量 / 绘制（清洗、白色排版缓存、TextLine 缓存、像素吸附） |
| `UiDraw` | 图元：`fill/stroke/gradient/shadow/line/circle/ring/arc/glow/path/clip` |
| `UiIcons` | 矢量图标：`close/star/mail/chevron/chevronV/check/spinner` |
| `UiMotion` | 缓动 + `stagger` + `Roll`（数字滚动）+ `Anims`（按 key 管理的悬停 / 弹簧 / 跟随动画） |
| `UiInput` | 命中区域登记 + 点击 / 滚轮 / 输入框分发 |
| `UiItems` | 物品图标层（原版 renderItem，Skija 之后绘制）；`addXf / addFlip` 支持缩放 / 旋转 / 渐隐 / 翻牌（§11.3） |
| `UiScroll` | 平滑滚动状态 + 细滚动条 + `list(…)` 虚拟化列表 |
| `UiControls` | 表单控件：`toggle / toggleRow / stepper / numberStepper / slider`（§11.1） |
| `UiDropdown` | 下拉框（延后绘制的弹出菜单，§11.1） |
| `UiFrame` | 每帧上下文：画布、鼠标（UI 单位）、帧时间、动画表、命中表、物品层、tooltip |
| `UiWidgets` | 控件：`panel/card/divider/button/iconButton/tabs/row/progress/pill/chip/itemSlot/modalFrame` |
| `UiTextField` | 单行输入框（Skija 外观 + 隐藏的原版 `EditBox` 承担输入法 / 剪贴板） |
| `UiScreen` | Screen 基类：缩放、布局缓存、打开 / 关闭过渡、弹窗层、ESC、输入分发、tooltip、容错 |

## 3. 一个界面的最小骨架

```java
public class FooScreen extends UiScreen {
    private UiRect listRect = UiRect.EMPTY, infoRect = UiRect.EMPTY;   // 布局缓存
    private final UiScroll scroll = new UiScroll();

    public FooScreen(...) { super(Component.translatable("gui.lottery.foo")); /* 取数据、预格式化字符串 */ }

    @Override protected Size designSize() { return new Size(480, 280, 560, 330); } // 首选 + 最大（单位）

    @Override protected void layout(UiRect panel) {                    // 尺寸变化才调用，只算矩形
        UiRect body = panel.inset(8, HEADER_H + 6, 8, 8);
        listRect = body.left(150);
        infoRect = body.dropLeft(158);
    }

    @Override protected void drawContent(UiFrame f, UiRect panel) {    // 每帧：只画 + 登记命中
        UiRect body = drawWindow(f, panel, "标题", UiTheme.ACCENT);     // 面板 + 标题 + 关闭钮
        UiWidgets.button(f, "ok", infoRect.bottom(UiTheme.CTRL_H).right(80), "确定",
                UiWidgets.Kind.PRIMARY, enabled, this::doOk);
    }

    // 需要弹窗时再实现：
    @Override protected boolean modalOpen() { return confirmOpen; }
    @Override protected void closeModal() { confirmOpen = false; }
    @Override protected void drawModal(UiFrame f, UiRect panel) { /* UiWidgets.modalFrame(...) 起头 */ }
    @Override protected void uiTick() { /* 每 tick 的逻辑（倒计时、发包）；动画不要放这里 */ }
}
```

- **不要**重写 `render / init / mouseClicked / mouseReleased / mouseScrolled`（`render/init` 是 final）。要扩展：键盘重写 `keyPressed`（记得 `super`），其余看 `UiScreen` 的钩子。
- 数据变化（网络包更新界面）：改字段 + 重新预格式化字符串；尺寸相关的变化调 `invalidateLayout()`。
- `ClientBridge` 里 `new XxxScreen(...)` / `screen.update(...)` 的入口签名保持不变（`GachaScreen` 就是这样，`ScreenshotDemo` 等 gametest 不用改）。

## 4. 坐标、缩放、布局

- **单位**：UI 单位。`UiScreen` 按窗口选一个**整数**缩放 `ui`（物理像素 / 单位）：`ui = floor(min(窗口宽×0.94/首选宽, 窗口高×0.92/首选高))`，且不超过玩家设置的 GUI 缩放；小于 1 时按 0.5 步进。1 单位大致等于原版 1 个 GUI 像素（原版字高 9，所以正文 8）。
  - 因为面板首选尺寸总能放进窗口，任何分辨率 / GUI 缩放下都**不会溢出**；窗口很大时面板长到 `Size.maxW/maxH` 为止，剩余空间留白。
  - 整数缩放让 1 单位线条 = 整数像素、原版物品像素对齐。所以**物品、1 单位线条的位置请用整数单位**（`UiItems` 会自动取整）。
- **鼠标**已由 `UiScreen` 转成 UI 单位，控件里用 `f.hover(rect)`，不要自己换算。
- **布局只在 `layout()` 里算**，存成 `UiRect` 字段；绘制里只做轻量的流式排布（如按文字宽度排一行按钮）。画的和点的用同一个矩形（控件在绘制时登记命中区域）。
- 面板内部用比例 + 最小值，如 `Mth.clamp(panel.w() * 0.27F, 118, 156)`；**放不下就不画**（`GachaScreen.drawFeatured`：奖池一览放不下时整块跳过，保证不与保底区重叠），不要硬挤。
- 设计尺寸建议：主界面 `Size(560,320,640,372)`，中等界面 `(480,280,560,330)`，对话框类 `(360,220,420,260)`。最小窗口 640×360 时 `ui=1`，面板就是首选尺寸，务必在这个尺寸下检查不重叠。

### UiRect 切分

```java
UiRect body = panel.inset(8, HEADER_H + 6, 8, 8);
UiRect head = body.top(24);            body = body.dropTop(24 + 6);
UiRect bar  = body.bottom(UiTheme.CTRL_H); body = body.dropBottom(UiTheme.CTRL_H + 6);
UiRect[] two = bar.cols(2, 6);         UiRect[] rows = body.rows(3, 4);
UiRect box  = panel.centered(300, 140).snap(f.ui());    // 弹窗居中并吸附到物理像素
```

## 5. 组件手册

> 所有控件第一个参数是 `UiFrame f`；`key` 要在该界面内**唯一且帧间稳定**（字符串常量、`Integer`、`UiMotion.Anims.key("row", i)`）。动画状态按 key 存在 `f.anims()`。**循环里不要用字符串拼接做 key**（每帧生成垃圾），用 `Anims.key(base, index)`。

### UiScreen 提供的

- `drawWindow(f, panel, title, titleColor)` → 画面板、标题、右上关闭钮、分隔线，返回内容区。标题栏放额外东西用 `headerRect(panel)` / `closeButtonRect(panel)`（见 `GachaScreen.drawHeader` 放余额块）。
- `panel()`、`ui()`、`viewW/H()`、`elapsed()`（打开后秒数）、`frame()`、`invalidateLayout()`。
- 弹窗：`modalOpen()` 为 true 时页面自动失去输入并变暗（`f.inputEnabled()==false`，控件自动不悬停、不登记命中），弹窗在**第二层 Skija 帧**里 `drawModal`，有独立物品层，所以弹窗盖得住页面物品。点遮罩 / ESC → `closeModal()`。弹窗内容在淡出期间还会画，所以别在 `closeModal()` 里立刻清空弹窗要显示的数据（`GachaScreen` 用 `modal`（内容）和 `modalActive`（是否激活）两个字段）。
- 打开 / 关闭过渡自动：遮罩淡入，面板上浮 8 单位 + 0.97→1 缩放 + 淡入（0.22s）；`onClose()`（ESC、关闭钮）先播 0.14s 再真正关。
- 容错：AtomLib 初始化失败或绘制抛异常 → 显示一行红字，ESC 可关，不崩游戏。

### UiWidgets

| 方法 | 说明 |
|---|---|
| `panel(f, rect, radius)` | 主面板：投影 + 渐变 + 顶部高光 + 描边（`drawWindow` 已调用） |
| `card(f, rect, radius, fill, border)` | 普通卡片；border 的 alpha 为 0 则无描边 |
| `divider(f, x, y, w)` | 1 物理像素分隔线 |
| `button(f, key, rect, label, Kind, enabled, onClick)` | `Kind`=`PRIMARY/SECONDARY/GHOST/DANGER`；悬停渐变、按下弹簧缩放、禁用灰掉且吞点击；返回是否悬停。标签用 8 单位粗体，宽度请按 `UiText.width(label, true, FS_BODY)+14~16` 算 |
| `iconButton(f, key, rect, UiIcons::close, onClick, tooltip)` | 方形图标按钮 |
| `tabs(f, key, rect, String[] labels, selected, IntConsumer)` | 分段标签页，等宽、指示块弹簧滑动、文字省略 |
| `row(f, key, rect, selected, accent, onClick)` | 列表行底板（悬停 / 选中渐变 + 左色条），返回悬停量 0..1；文字自己画 |
| `progress(f, key, rect, value01, color, markAt, pulse)` | 进度条；值变化时指数趋近，**首次出现从 0 涨上去**；`markAt`≥0 画刻度；`pulse` 临近阈值时外缘呼吸 |
| `pill(f, x, cy, text, color, filled)` | 小胶囊标签，返回宽度 |
| `chip(f, x, y, h, text, color, ChipIcon, swatch, maxW)` | 带图标（星 / 邮件 / 色块）的信息块，返回宽度 |
| `itemSlot(f, key, rect, stack, tierRgb, featured, enter)` | 物品格：品质色底边、UP 角标、悬停抬起 + tooltip；`enter` 为入场进度（`enter<0.6` 不画物品） |
| `modalFrame(f, box, title, accent, onClose)` | 弹窗外框 + 标题 + 关闭钮，吞框内点击；返回内容区 |

### UiText（**所有文字都走这里**）

```java
UiText.left(c, str, bold, size, color, x, cy, maxW);     // 单行，垂直居中于 cy，超宽省略号，绝不越出 x+maxW
UiText.center(c, str, bold, size, color, cx, cy, maxW);
UiText.right(c, str, bold, size, color, rightX, cy, maxW);
float h = UiText.wrapped(c, str, bold, size, color, x, y, maxW, maxLines); // 多行，y 是文字块顶部，返回高度
float w = UiText.width(str, bold, size);                  // 单行自然宽度
float h2 = UiText.wrappedHeight(str, bold, size, maxW, maxLines);
```
- 字号用 `UiTheme.FS_*`（Caption 6 / Small 7 / Body 8 / Label 8.5 / Title 10.5 / Hero 14）。粗体 = `bold=true`。
- 传 `String`；lang 文本请**预先** `Component.translatable(...).getString()` 存起来，不要每帧调用。
- 输入会被清洗（`§` 码、控制字符、双向字符），**字体子集里没有的符号会被替换**：`✦→★`、`↳→→`、`◀▶→‹›`、`✔→✓`、`✉` 删除。想要这些图形就用 `UiIcons`。

### UiDraw / UiIcons

`UiDraw.fill/stroke/gradient(…, vertical)/shadow/line/circle/ring/arc/glow/hairline/clipRound/clip`；`stroke` 是**内描边**。描边宽度用 `f.hair()`（≥1 物理像素的整数倍），1 像素宽度用 `f.px()`。`UiIcons.close/star/mail/chevron/chevronV/check/spinner`。

### UiScroll（滚动列表）

```java
scroll.update(f, view.h(), contentH);        // contentH 用上一帧量到的 / 预先算好的内容高度
f.input().addScroll(view, scroll);           // 登记滚轮区域（弹窗打开时页面的会被自动忽略）
float off = scroll.offset(f);
f.clipPush(view);                            // 裁剪：画布 + 命中 + 物品三者一起
  … 在 y - off 处画内容 …
f.clipPop();
scroll.drawBar(f, view);
scroll.reveal(y, h, view.h());               // 键盘选中时滚进可视区
```
行数多时只画可见行（`if (y + h < view.y() || y > view.b()) continue;`）。

### UiItems（物品图标）

- 物品**不是** Skija 画的：绘制时 `f.items().add(stack, x, y, 16, decorations)` 登记，该层 Skija 画完后由原版 `renderItem` 统一画（支持附魔光效、模组渲染器、数量 / 耐久）。页面层和弹窗层各有自己的物品层，`f.items()` 自动返回当前层。
- 悬停物品的 tooltip 由 `UiScreen` 在最上层用原版 tooltip 画；自己指定悬停用 `f.items().setHovered(stack)`；文字 tooltip 用 `f.tooltip(Component...)`（只在悬停时调用）。
- 限制：物品总在**所在层 Skija 内容之上**；入场过渡期间（<0.55）不画物品；裁剪用原版 scissor，入场缩放期间有极小偏差。需要物品翻转 / 旋转 / 透明度渐变的界面（卡牌翻面等）见 §9 风险。

### UiTextField（输入框）

```java
private final UiTextField search = new UiTextField(this, 32).placeholder("搜索…").numericOnly().onChange(s -> …);
// drawContent 里：
search.draw(f, "search", rect);
// 读取：search.value() / intValue(fallback) / setValue(..)
```
点击聚焦、点别处失焦、弹窗打开自动失焦、输入法候选框定位都已处理。选区高亮是启发式（原版 `EditBox` 不公开选区另一端）。**未在游戏里验证过输入法组字**。

### UiMotion

见 §7 动画规范。

## 6. 旧 → 新对照（GachaScreen 的改造模式）

| 旧（GuiGraphics） | 新 |
|---|---|
| `init()` 里算 `W/H/left/top/rx/rw…` 一堆 int + `addRenderableWidget(Button…)` | `layout(panel)` 里算 `UiRect` 字段；按钮在 `drawContent` 里 `UiWidgets.button(...)` 即时登记，**不再有 `rebuildWidgets()`**（状态变了字段改了，下一帧自然更新） |
| `renderBackground` 里 `g.fill(...)` 画面板 | `drawWindow(...)` / `UiWidgets.panel` |
| `g.drawString(font, comp, x, y, color, shadow)` + `font.plainSubstrByWidth` 手动截断 | `UiText.left(c, str, bold, size, color, x, cy, maxW)`（自动省略号、垂直居中） |
| `render` 里每帧 `Component.translatable(...)` / `String.format` / 排序 / `new ArrayList` | 数据变化时 `rebuildView()` 一次，预存字符串 / 排序后的列表（见 `GachaScreen.View`）；倒计时类每秒 `refreshClock()` |
| `g.fill` 画进度条，`Mth.sin(ticks*0.35)` 闪烁 | `UiWidgets.progress(..., pulse)`；值变化自动动画 |
| `g.renderItem(stack, x, y)` + 手动算悬停 tooltip | `UiWidgets.itemSlot(...)` 或 `f.items().add(...)` + `f.items().setHovered(...)` |
| `mouseClicked` 里手算每个矩形的命中 | 控件绘制时登记；回调就是 lambda。`mouseClicked/Released/Scrolled` 不要重写 |
| `overlay` 状态 + `drawOverlay` 里 `g.fill(0,0,width,height,0xA8000000)` 画遮罩、`translate(0,0,400)` 抬层 | `modalOpen()/drawModal()/closeModal()`；遮罩、层序、缩放淡入、点外面关闭、ESC 都是基类的 |
| 三个并列的覆盖层（概率 / 记录 / 定轨） | 一个带 `UiWidgets.tabs` 的详情弹窗（切标签不用关了再开） |
| `ticks`（20Hz）驱动的动画 | 视觉用真实时间（`f.time()` / `f.dt()` / 弹簧）；`uiTick()` 只放逻辑（发包、音效） |
| 飞行中的券：`g.fill` 白框 + 色块 | 小券 + 3 段渐隐拖尾 + 落点涟漪（`drawFlying`），位置用 UI 单位、时间用 `System.nanoTime()` |
| 余额 `✦ 星币 1,234` / `✉3` 字符 | `UiWidgets.chip(..., ChipIcon.STAR / MAIL / SWATCH)`；余额数字用 `UiMotion.Roll` 滚动 |
| `Button.active = …` | `button(..., enabled, …)` 的 `enabled` 参数（禁用态自动灰、吞点击） |

### GachaScreen 的体验改动（可作为其他界面的参考）

1. 左侧卡池列表：交错入场（每行 28ms）、选中渐变 + 色条、平滑滚动 + 滚动条、**↑/↓ 键切换卡池**。
2. 横幅卡：票色渐变 + 一次 1.8s 的窄扫光（每 7 秒一次，透明度 8%）；状态胶囊（大保底 / 明光）放不下就不画。
3. 奖池一览：交错入场；放不下时末尾 `+N` 格，点它直接打开概率公示。
4. 保底进度条：填充动画、软保底刻度、临近保底外缘呼吸。
5. 概率 / 记录 / 定轨 → 一个详情弹窗 + 标签页；长文本自动换行不再截断；滚动 + 滚动条；物品行悬停高亮。
6. 余额块：邮件 / 货币 / 各券用 chip，数值变化滚动；放不下的 chip 直接不画（不溢出）。
7. 抽取中：按钮禁用 + 加载圈；飞券 + 落点涟漪；补差确认弹窗。
8. 所有弹窗统一缩放淡入，ESC 先关弹窗再关界面。

## 7. 动画规范（MC 风格，有节制）

- **时长**：悬停 55ms 进 / 130ms 出；按下弹簧（stiffness 420、阻尼比 0.8）缩 4%；入场单元 260ms、交错间隔 28ms（最多交错 12 个，之后同时）；打开 220ms、关闭 140ms；弹窗 180ms；滚动跟随 70ms 时间常数；进度条趋近 170ms。常量在 `UiTheme`。
- **曲线**：入场用 `easeOutCubic`；弹窗缩放可用 `easeOutBack`（回弹幅度已克制 s=1.1）；选中指示滑动用**弹簧**（`Anims.spring`，stiffness 260~420、阻尼比 0.7~0.9）；悬停 / 进度 / 滚动用**指数趋近**（`Anims.hover/follow`、`UiMotion.approach`），它们和帧率无关。
- **位移幅度**：入场上浮 ≤ 8 单位，缩放 ≥ 0.94；不要整屏大幅度滑入。
- **发光**：不做大面积 HDR 光晕 / 叠加混合。允许：一道很淡的扫光（alpha ≤ 10%）、1~2 单位的描边呼吸、`UiDraw.glow` 用在小范围（横幅角落，alpha ≈ 18%）。
- **循环动画**：只用于“需要玩家注意”的状态（临近保底、加载圈），且 ≤ 4Hz。
- **数字**：余额 / 数量变化用 `UiMotion.Roll`（140ms 时间常数，至少每帧走 1）。
- **首次出现不要“从 0 闪现”**：`Anims.hover/spring` 第一次出现直接取当前目标；只有想要“涨上去”的（进度条）才从 0 开始（`Anims.follow(key, 0, target, tau)`）。
- **透明度**：整体淡入淡出用 `canvas.saveLayerAlpha(null, alpha)`（见 `drawList` 的行入场），不要给每个元素单独乘 alpha 再叠（重叠处会透出）。saveLayer 有开销，只用于短暂的入场 / 过渡，不要常驻。

## 8. 性能规则（做了什么、你该怎么用）

- **文字**：`UiText` 排版一律用**白色**，绘制时才给颜色 → 悬停渐变色 / 淡入不会破坏缓存；排版结果缓存两层（`UiText.LAYOUTS` 命中时连 `TextRequest` 的逐码点校验都省掉；`TextService` 自带 LRU 为二级），并把 shape 结果缓存成 `TextLine`（AtomLib 自带 `draw` 每次都新建 Paint / Shaper / Font 并重新 shape）。限宽量化到 0.25 单位。**不要**绕过 `UiText` 直接调 `TextService.layout/draw`。
- **字符串**：每帧传给 `UiText` 的最好是同一个 `String` 实例（预格式化）；动态拼接的字符串会在缓存里留下条目（上限 2048，LRU）。
- **布局**：矩形在 `layout()` 里算一次；绘制里不要 `new` 大量对象做复杂计算（`UiRect` 小对象可以）。
- **命中**：每帧重新登记，量级几十个，没问题；超长列表只登记可见行。
- **Skija 帧**：每次 `UiRuntime.drawFrame` 有桥接和 GL 状态保存开销。页面 1 次 + 弹窗 1 次（仅弹窗可见时）。不要在循环里反复开帧。
- **着色器**：`UiDraw.gradient/glow` 每次创建并关闭一个 `Shader`，别在大列表每行都用；列表行用纯色。
- **共享 Paint**：`UiDraw` / `UiText` 使用共享 `Paint`，只在渲染线程调用；每次绘制前都显式设置颜色 / 描边宽度（模式会“继承”上一次，新增图元时注意设回）。

## 9. 踩坑（尤其是 AtomLib / Skija API）

**Skija 0.143**
1. `Path` 是**不可变**的，没有 `moveTo/lineTo`：先 `PathBuilder pb = new PathBuilder(); pb.moveTo(..).lineTo(..).closePath(); Path p = pb.detach();`，两者都要 `close()`（try-with-resources）。旧移植尝试里的 `new Path().moveTo(...)` 编译不过。
2. `io.github.humbleui.types.Rect / RRect` 字段 final，不可复用，每次 `Rect.makeXYWH / RRect.makeXYWH`。
3. `canvas.saveLayerAlpha(null, alpha0to255)` 的 `Rect` 可传 null；`canvas.restoreToCount(saved)` 一并还原 translate / scale / clip / layer，务必在 `save()` 前记下 `saved = canvas.save()`，结束时用 `restoreToCount(saved)` 而不是裸 `restore()`（`UiRuntime.drawFrame` 兜底回到进入时的状态，但别依赖它）。
4. 原生资源（`Shader / MaskFilter / TextLine / Font / Path`）用 try-with-resources 或缓存复用；共享的 `Paint` / `Shaper` 在 `UiText.releaseNative()` 里统一关。

**AtomLib 0.4.0**
5. **`SpringAnim` 要求同一实例的帧号单调不减，否则抛异常**，所以帧号必须是**全局单调**（`UiRuntime.beginFrame` 维护），不能每个 Screen 从 1 开始。同一帧重复 `update` 会被忽略（安全）。`setTarget/snapTo` 传 NaN / 无穷会抛。
6. `SpringAnim(stiffness, dampingRatio)` 的默认静止阈值是位置 0.09 / 速度 2，对 0..1 的值**太粗**（动画几乎瞬间“静止”）；0..1 的值请用四参构造 `(k, ζ, 0.002F, 0.05F)`（`Anims.spring` 已这么做）。
7. `TextRequest` **拒绝**控制字符、孤立代理项、双向（RTL）字符，并在构造时对每个码点校验；`§` 格式码也不认。必须先清洗（`UiText.sanitize`）。
8. `TextRequest.color` 是 `TextService` 缓存键的一部分：把渐变中的颜色放进去会**每帧重新排版**。排版用白色，绘制时再给色（`UiText` 已这么做）。
9. 默认字体是 AtomLib 自带的 Noto Sans SC 子集（GB2312 + 假名 + Latin-1 + 常用标点 + 箭头 + 方块几何），**没有**：`✦ ✉ ◀ ▶ ↳ ✔ ♦` 等。lang 文件里已有 `✦`（`op_config`、`topup_confirm` 等）被 `UiText` 自动换成 `★`；新文案别再用，需要图形用 `UiIcons`。
10. `TextService.draw` 对“别的服务 / 字体代数过期”的 `TextLayout` 会抛 `Foreign or stale text layout`：只用 `UiText` 排版的东西。字体重载由 `UiText.beginFrame` 检测并清缓存。
11. `FrameTime(frameId, nowNanos, deltaSeconds)`：`deltaSeconds` 必须 ≥ 0 且有限（`UiRuntime.beginFrame` 夹在 0.5ms~50ms，切后台回来不会跳变）。
12. 桥接 `MinecraftRenderBridge.drawFrame` 的回调里**只能画 Skija**，不要执行任何原版渲染；调用前必须先 `GuiGraphics.flush()` 保证层序（`UiRuntime.drawFrame` 已做）。画布是物理像素，需要自己 `scale(ui, ui)`（已做）。
13. 前置库版本不兼容会抛 `LinkageError`：`UiScreen.render` 捕获后调用 `UiRuntime.fail` 并显示错误，本次游戏不再尝试 AtomLib。
14. AtomLib 的 `ControlSkin / UiSession / SettingsShell` 等控件体系**本地基没有使用**（它们带自己的 Yoga 布局和皮肤，和即时模式的混用成本高）；我们用的是它的 Skija 运行时、字体 / 文字服务、`SpringAnim`、渲染桥。`BackdropRenderer`（磨砂背景）和 `ItemIconAtlas`（离屏物品图标）已评估但**未采用**：前者 GPU 路径未在本机验证，后者要求在 Skija pass 之前预知本帧所有物品（即时模式不好满足）。
15. Yoga（`YogaLayoutEngine`）可用但没有必要：面板布局用 `UiRect` 切分已足够，且无每帧 native 调用。

**Minecraft / 其他**
16. `EditBox` 必须 `visible=true` 才会吃键盘输入（`isActive()=visible&&active`），但我们从不调用它的 `render`（`UiTextField` 已处理）。
17. 原版 `enableScissor` 吃 **GUI 坐标**，不受 pose 缩放影响（`UiItems` 已换算）。
18. `Screen.init()` 在每次窗口尺寸变化时重新调用：不要在里面重置业务状态（选中项、滚动位置、弹窗）。`UiScreen.init` 只重算几何并调 `layout()`。
19. 世界里 `renderBackground` 会做原版模糊 + 变暗；`UiScreen` 重写成：世界里什么都不画（遮罩由 Skija 淡入），主菜单里才画全景图。
20. 点击语义：左键“按下 + 在同一区域松开”才触发（可拖出取消）；右键按下即触发。需要按下即触发 / 拖拽 / 长按连发见 §11.2。

## 10. 地基缺口 & 风险（后续界面会遇到）

> 第二阶段更新：表单控件 / 拖拽 / 物品变换动画 已补齐（§11）。下面第 1~3 条里的“没有”以 §11 为准；仍然成立的限制是“物品永远在 Skija 之上”和“方块类物品不能渐隐”。

按风险从高到低：

1. **逐帧动画重的界面**（`SummonScreen` 符文环、`MythicScreen`、`CardScreen` 翻牌、`CaseScreen` 滚轮、`ScratchScreen` 刮刮卡、`WishRevealScreen`）：需要物品**翻转 / 旋转 / 渐隐 / 在 Skija 内容中间穿插**。当前物品层只能“整体盖在该层 Skija 之上、不能变换”。方案：(a) 把卡面 / 奖品图标改成 Skija 画的色块 + 文字，物品作为“最终揭晓”后才出现的静态层；(b) 采用 AtomLib 的 `MinecraftItemIcons`（两阶段：先收集本帧所有请求 → `prepare` → 在 Skija 里 `ControlIcon.paint` 带变换绘制；见 `docs/wiki/item-icons.md`，旧移植尝试 `Lottery-1.21.1-atomlib/.../atom/AtomIconBatch.java` 是个起点，**未验证**）。这类界面还有“按下即触发 + 拖拽”（刮刮卡）的需求：需要给 `UiInput` 增加拖拽回调（`press` 时登记 `onDrag/onRelease`），目前没有。
2. **文本输入**：`UiTextField` 是新写的、未在游戏里验证（输入法、选区、滚动）。涉及 `PrizePoolScreen` 搜索、`RewardConfiguratorScreen`（大量输入框 + 步进器 `Stepper`）、`RedeemScreen`、`TerminalScreen`。`Stepper`（◀ 值 ▶）需要新做成控件（用 `UiIcons.chevron`），建议先在 `UiWidgets` 加 `stepper`、`slider` 再改配置器。
3. **大列表 + 复杂表单**（`RewardConfiguratorScreen` 926 行、`TerminalScreen` 1110 行）：先拆分状态与绘制，列表只画可见行；表单控件（开关、下拉、数值步进）地基里还没有，改之前先补 `UiWidgets.toggle/stepper/dropdown`，并写进本指南。
4. **与旧原版控件混用**：不要在一个界面里既有 `addRenderableWidget(Button)` 又有 Skija 控件（层序、焦点、输入法会打架）；整界面一次迁完。
5. **gametest 兼容**：`ScreenshotDemo / ConfigDemo` 会 `new XxxScreen(...)` 并读写部分成员；改界面时保持公开构造器与 `update/setHistory` 这类入口签名不变，并运行 `compileGametestJava`。
6. **未游戏验证项**：Skija 帧叠加原版层序、`saveLayerAlpha` 过渡、整数缩放选择、`UiTextField` 输入法、`TextLine` 缓存在字体重载时的行为、物品层在入场缩放时的位置。统一验收时重点看：1080p / 720p / 4K × GUI 缩放 2/3/4 下面板是否居中不溢出、文字是否清晰、物品是否对齐、弹窗层序、ESC 逻辑、打开 / 关闭过渡是否卡顿。

### 建议迁移顺序

`RedeemScreen`（小、有输入框，顺便验证 `UiTextField`）→ `VoucherScreen` → `TerminalMenuScreen` → `PrizePoolScreen`（列表 + 搜索）→ `TerminalScreen` → `RewardConfiguratorScreen`（先补 toggle/stepper）→ 动画类（`SummonScreen / CardScreen / CaseScreen / MythicScreen / ScratchScreen / WishRevealScreen / PlayScreen`，先解决 §10.1）。每迁完一个界面：`compileJava compileGametestJava`、把踩到的新坑补进本指南。

### 迁移检查清单（每个界面）

- [ ] 继承 `UiScreen`，`designSize/layout/drawContent`，没有 `addRenderableWidget`、`g.fill`、`g.drawString`
- [ ] 所有可见文字走 `UiText`，字号 / 颜色来自 `UiTheme`，没有裸色值魔法数
- [ ] lang 文本预格式化，不在 `drawContent` 里 `Component.translatable(...)`、`String.format`、排序、`new ArrayList`
- [ ] 列表 / 弹窗 / 滚动按 §5；弹窗用 `modalOpen/drawModal/closeModal`
- [ ] 动画符合 §7；没有 `ticks` 驱动的视觉动画
- [ ] 最小窗口（`ui=1`、面板=首选尺寸）下无重叠 / 溢出；放不下的块有“不画”策略
- [ ] 网络调用、数据结构、公开入口签名与旧版一致
- [ ] `./gradlew.bat compileJava compileGametestJava --offline "-PatomlibMavenRepo=…"` 通过

## 11. 表单控件 / 输入 / 物品动画（第二阶段新增，已在游戏里截图验证）

### 11.1 控件（`UiControls` / `UiDropdown` / `UiScroll.list`）

| API | 说明 |
|---|---|
| `UiControls.toggle(f, key, rect, on, enabled, [color,] onToggle)` | 22×11 拨动开关，居中画在 rect 里，整个 rect 可点；旋钮弹簧、轨道渐变；禁用变灰吞点击 |
| `UiControls.toggleRow(f, key, rect, label, on, enabled, onToggle)` | “标签 …… 开关”一整行，整行可点（替代旧 `Button` 切换键：`启用 / 开放 / UP 开关` 这些） |
| `UiControls.stepper(f, key, rect, label, enabled, IntConsumer onStep)` | “‹ 值 ›” 循环选择器（替代 `client/Stepper`）。回调收到 -1 / +1，回绕自己做（`Stepper.wrap`）；点中间 = +1。标签预先格式化 |
| `UiControls.numberStepper(f, key, rect, value, min, max, step, unit, LongConsumer)` | “− 值 +” 数值步进；**按住连发**（0.4s 后每 0.07s 一次，1.2s 后 ×5，2.5s 后 ×25），到边界箭头变灰。每帧最多回调一次 |
| `UiControls.slider(f, key, rect, value01, color, Consumer<Float>)` | 水平滑块，按下即跳、按住拖动（鼠标可拖出区域） |
| `UiDropdown`（界面成员）`.draw(f, key, rect, labels, selected, placeholder, enabled, IntConsumer)` | 下拉框。展开的菜单用 `f.defer` 延后到本层最后画，**盖在所有控件上**，带全屏捕获层（点外面只收起、不会误点下面的按钮）；放不下自动向上展开；超过 7 项内部滚动。限制：页面物品图标总在 Skija 之上，菜单别压在物品图标上 |
| `scroll.list(f, view, count, rowH, gap, (f, i, row) -> …)` | 一站式虚拟化列表：滚轮 + 裁剪 + 只画可见行 + 滚动条。行矩形已是滚动后的位置，宽度有滚动条时自动让出 5 单位 |
| `UiWidgets.button(Kind.GHOST)` | 现在带 35% 底色 + 淡描边（原先完全透明，截图里像一串游离的文字） |
| 数字输入 | 仍是 `UiTextField.numericOnly()`；“步进器 + 输入框”组合时，步进器改字段后调用 `field.setValue(..)` |

旧控件 → 新控件对照（管理员界面迁移时用）：`Button` 切换键 → `toggleRow`；`Stepper`（◀值▶）→ `stepper`；`EditBox` 数字框 → `UiTextField.numericOnly()` 或 `numberStepper`；星期按钮（`weekBtns`）→ 7 个 `toggle` 或 7 个小 `button`；列表 `AbstractSelectionList` / 手绘滚动 → `scroll.list`。

### 11.2 输入：按下即触发 / 拖拽 / 长按（`UiInput`）

```java
f.input().addPress(key, rect, onPress);              // 按下即触发（不等松开）
f.input().addHold(key, rect, onPress);               // 按下触发 + 长按连发：每帧 n = f.input().holdRepeats(key, f.dt())
f.input().addDrag(key, rect, new UiInput.Drag() {    // 拖拽：按下 down、按住移动 move、松开 up；坐标是 UI 单位
    public void down(float x, float y) { … }
    public void move(float x, float y) { … }         // 鼠标拖出 rect 外也会继续收到
    public void up(float x, float y) { … }           // 可选
});
f.input().isPressed(key)  /  f.input().heldFor(key)  // 画按下态 / 已按住秒数
```
- `UiScreen.mouseDragged` 已转发，**不要重写**。拖拽区域登记时受裁剪矩形约束（`f.clipPush`）。
- 刮刮卡：在 `down/move` 里把 (x, y) 换算成卡面坐标，插值补点（鼠标快速移动时两次 move 之间会跳很远），自己维护已刮开的掩码；`UiGalleryScreen` 里有最小例子（按住画点）。
- 注意：拖拽 / 按下区域的 `sound` 参数：`addPress/addHold` 按下会播点击音，`addDrag` 不播。

### 11.3 物品动画（`UiItems.addXf / addFlip`）

**选型结论**：用“原版 PoseStack 变换画物品”（`UiItems` 层内实现），**没有采用** AtomLib 的 `MinecraftItemIcons`：它要求在 Skija pass 之前一次性收集本帧所有物品请求并 `prepare`（即时模式很难做到），文档里“三端原生物品模型实际显示”仍标 NOT_RUN；PoseStack 路径零新依赖，已在游戏里验证可用。

```java
f.items().addXf(stack, cx, cy, 16, scaleX, scaleY, rotDeg, alpha, decorations);  // 以中心点 (cx, cy) 为准，不取整
f.items().addXf(stack, cx, cy, 16, scale, rotDeg, alpha);                       // 均匀缩放 + 旋转 + 渐隐
f.items().addFlip(stack, cx, cy, 16, flip01, alpha);                            // 翻牌：flip 1 → 0 压窄成侧立
```
实测（`UiGalleryScreen`，1080p 与 720p）：
- **缩放 / 旋转 / 翻牌（横向压缩）都正常**，贴图在 2 倍以上放大仍是干净像素点阵；旋转时锯齿是原版物品图标固有的（不是 bug）。
- **渐隐：扁平物品（锭、钻石、下界之星、剑）是真透明，alpha→0 完全消失；方块类 3D 物品（金块）走 cutout 渲染，不透明**——`setShaderColor` 的 alpha 对它无效。需要“淡出”方块物品：用缩放缩小到 0 代替，或让它在深色背景上同时压暗（`UiItems` 现在传 `(a,a,a,a)`，对走实体着色器的物品是变暗）。
- **镜像不做**：`scaleX` 取绝对值（负缩放会让背面被剔除）。翻牌的正确做法：0→0.5 秒压窄显示“牌背”（Skija 画的色块），过中点后换成物品并展开 0→1。
- **永远在所在层 Skija 内容之上**。所以“物品被卡片盖住 / 物品在发光特效之下”这类需求做不到：卡片翻面前别登记物品，揭晓时才 `addXf`；发光特效要在物品之上就不行，改成把光画在物品**下面**（光晕 + 物品）。
- 变换物品不参与悬停 tooltip；动画结束后换成 `itemSlot` / `items().add` 即可恢复 tooltip。
- `size` 是基准边长（16 = 原版大小）；放大到 3 倍请用 `scale` 而不是 `size`，两者等价，但 clip 外接盒按 size×scale 估算。

## 12. 截图验证流程（`uiDemoClient`）

```powershell
# 在仓库目录，PowerShell。脱离当前会话跑：Start-Process -FilePath .\gradlew.bat -ArgumentList ... -PassThru -WindowStyle Hidden
.\gradlew.bat runUiDemoClient --offline "-PatomlibMavenRepo=E:/心自安然项目/Module-Shop/.atomlib/maven"
```
- 一次性准备：把任意世界拷到 `run/saves/lottery-demo`（本机来源：`Module-Shop-Eco/run/saves/新的世界`）；`run/options.txt` 里写 `onboardAccessibility:false`（**否则会卡在 Narrator 欢迎页永远不动**）、`pauseOnLostFocus:false`、`lang:zh_cn`。`run/` 已被 gitignore。
- `build.gradle` 里 `gametestRuntimeClasspath.extendsFrom localRuntime`：让 gametest 运行配置也带上 AtomLib（否则启动时报 “Mod lottery requires atomlib 0.4.0 or above” 然后挂起，进程不退出，要手动关窗口）。
- `ScreenshotDemo` 的 `-Dlottery.uidemo=true` 分支：按 `buildUiSteps()` 的步骤表跑（每步 = 延迟 tick 数 + 动作），在 4 个窗口配置下（`1080a` = 1920×1080 GUI 自动、`1080g3` = 1920×1080 GUI 3、`720g2` = 1280×720 GUI 2、`640x360` = 854×480 GUI 2，即 ui=1 最小面积）各截一组：卡池主页 / 概率 / 记录 / 定轨 / 补差确认；`1080a`、`720g2` 额外截 `UiGalleryScreen`（开关、步进、下拉、列表、拖拽、物品变换）。输出 `run/screenshots/ui_<配置>_<界面>.png`，跑完自动退出。
- 换配置：改 `buildUiSteps()` 里的 `cfgs`（窗口大小用 `GLFW.glfwSetWindowSize`，GUI 缩放用 `options.guiScale().set`，然后 `mc.resizeDisplay()`，**运行时切换有效**，不用重启）；只跑某几个：`-Dlottery.uidemo.only=720g2`（JVM 参数，加在 `uiDemoClient` 的 `systemProperty` 里）。
- 新界面接入：在 `buildUiSteps()` 加步骤，`setScreen(new FooScreen(...))` → 等 30~40 tick（入场过渡 + 交错入场约 0.5s）→ `shot(mc, "ui_" + c.id() + "_foo")`。需要点按钮时给界面加 `demoXxx()` 开发钩子，或在 gametest 里直接调 `screen.mouseClicked(guiX, guiY, 0)`（GUI 坐标 = 单位 × `unitsToGui()`）。旧的 `press(label)` 只认原版 `Button`，对 `UiScreen` 无效。
- 截图用 Read 工具看；每次必看：文字清晰度、溢出、居中、弹窗遮罩、顶部/底部按钮栏、有无红字。同时 `grep -n "Exception\|render failed\|AtomLib UI" 输出`。

### 12.1 实测发现的坑（都已修，记下来避免重犯）

1. **`UiDraw.gradient / glow` 的 Paint 颜色必须先设成不透明白**：Skija 的 Paint 带着上一次 `fill` 的颜色，其 alpha 会乘到着色器上。症状：面板半透明（能透出世界）、主按钮在弹窗里发暗发褐。现在 `gradient/glow` 里强制 `setColor(0xFFFFFFFF)`。**新增任何用 Shader 的图元都要这样。**
2. **`toggleRow` 命中区域必须是整行**，而不是只有开关那一小块（截图脚本点行中心没反应才发现）。
3. **ghost 按钮要有底色**：纯透明的“文字按钮”在世界背景上看起来像游离文字，还会和下方的原版快捷栏重叠（世界里打开界面时 HUD 仍在画面里，面板底部 8 单位内会和快捷栏视觉重叠，属正常）。
4. **进度条槽**（`INSET` 色）在面板上几乎看不见，空条会像不存在：现在加了 1 像素描边。
5. **大窗口下面板最大尺寸**：`maxW/maxH` 太大时内容稀疏会出现大片空白（1080p + GUI 3 → ui=3 时面板几乎铺满）。卡池界面改成最大 600×344，并让横幅卡随高度在 54~78 之间伸展；稀疏界面请同样控制 `maxW/maxH`，或让某一块随空间伸展。
6. **运行 gametest 客户端卡在 Narrator 欢迎页**：见上面的 `onboardAccessibility`。
7. `Screen.mouseDragged` 默认实现不会通知控件；`UiScreen` 现在转发给 `UiInput.drag`（只处理左键且按下时命中了拖拽区域）。
8. 概率弹窗标题 “神话 神话”：池名和品质名相同时重复，现已去重。

## 13. 翻牌 / 转轮 / 展示墙经验（PlayScreen 系，AtomLib）

- **PlayScreen（UiScreen 子类，implements RoundScreen）**：骨架 = 标题栏（标题+副标题+看票面/奖品页签+关闭）/ 玩法区 `area` / 提示行 / 底栏。子类只实现：`onNewRound()`、`buildTitle()`、`designSize()`、`layoutPlay(UiRect area)`（只算矩形）、`drawPlay(f, area)`（每帧画 + 登记命中）、`drawPlayBar(f, bar)`（未结束时的底栏按钮）；可选 `playTick()`（20Hz 逻辑/音效）、`hintLine()`、`flashAlpha()`、`summaryDelay()`、`onFinished()`、`onMythicDone()`。
- 基类提供：`now()`（秒）、`markRevealed(mask)`（发包+判结束）、`burstAt(x,y,w,h,n,rgb)`（粒子，视图单位、秒制、定长数组）、静态 `pillar(f, rect, rgb, strength)`（光柱）、`popScale`、`play(sound,pitch,vol)`；`amountStr/tierStr/badgeStr[drawIndex]` 为预格式化字符串；`PlayScreen.create(...)` 返回 `Screen`。
- **展示墙**：`modalOpen()` = 结束且中奖且未被「看票面」收起；墙在第二层（弹窗层）里画，所以盖得住页面物品；格子用 `UiMotion.easeOutBack` 错峰弹出（0.045s/格），物品用 `addXf` 同步缩放/渐显；`closeModal()` 只置 `summaryHidden`，页签再切回「奖品」重新播放。
- **onNewRound 在父类构造器里被调用**：子类里只能在 `onNewRound` 里初始化字段，**字段不要写初始值**（会在 super() 之后被覆盖）；`Runnable` 之类缓存也在这里建。
- **时间用秒不用 tick**：`now()` 随渲染帧走（dt 夹在 50ms），demo/低帧率下比游戏 tick 慢，截图要多等；tick 里只做音效/发包/状态机。
- **翻牌**：未翻开的牌不登记物品（Skija 盖不住物品）；翻开过半后才 `addXf(stack, cx, cy, 16, scaleX*k, scaleY*k, 0, 1, decorations)`，scaleX = |1-2f| 与卡面 Skija `scale(xScale,1)` 同步；高星卡背用 `UiDraw.glow + stroke` 透光，翻转前 60% 正弦震颤再展开。发牌 = 牌堆→槽位 `easeOutCubic` + 旋转缩放，错峰 75ms。点击/空格/全部翻开：空格在发牌时跳过发牌，翻牌中再按则 `fast` 一次性翻完（神话仍走 MythicScreen）。
- **转轮**：开箱前宝箱（`addXf` 大图标）盖住转轮，**此时不登记转轮物品**；蓄力期震颤+旋转递增，结束爆开→转轮才开始登记物品。转轮位置纯函数 `position(i, now)`（缓出+过冲回弹，高星 `pow(1-q,4)` 慢爬），物品离指针越远越小/越淡（方块类物品不吃 alpha，所以同时缩放）；停轮后非奖品格缩到 0，奖品格放大 12%；窗口裁剪用 `f.clipPush/clipPop`（物品也被裁）。点舞台/空格：待机→开箱，蓄力→跳过蓄力，转动→全部停到结果。
- **坑**：`Draw.prize()` 对未中奖是 null（预格式化时先判 `won()`）；`addXf` 只有 7 参和 9 参两个重载；`addXf` 的物品不带悬停 tooltip，要自己 `setHovered`；gametest 里 `LotteryGameTests.michiWishAnimAndRandomPoolTest` 在本分支起点就缺 `freshData/fakePlayer`，跑 `runUiDemoClient` 要临时屏蔽该测试（不提交）。
- **截图**：`LOTTERY_UIDEMO_RITUAL=1` 环境变量让 `ScreenshotDemo` 只跑 `ritualSteps()`（卡牌翻牌 / 展示墙 / 宝箱 / 转轮，1080a）。

## 14. 符文 / 神话仪式经验（SummonScreen / WishRevealScreen / MythicScreen）

- 仪式界面用 `UiScreen.fullStage()`（新增钩子，默认 false）：不画打开遮罩与面板缩放，自己画不透明渐变背景，`viewW()/viewH()` 即整个视口。
- 时间轴自己累加：`clock += f.dt()*20`（1 tick = 0.05s），音效在 `uiTick()` 里用 `soundPrev < th && clock >= th` 的“跨过”判断触发；跳过 = 直接把 clock 设到落定点并同步 `soundPrev`，不补播中间音效。
- `UiScreen.init()` 是 final：原本放在 `init()` 里的“首帧动作”（如从构造器延后弹出子界面）改放 `uiTick()`，并判断 `minecraft != null`。
- `RitualFx`（新增）：`Sparks` 定长粒子池（无每帧分配，真实时间积分）、`rays` 三层三角形近似渐隐光束（不用着色器）、`runes/rune` 用线段拼伪符文（字体子集没有符文/★，别用文字）、`pop` 回弹曲线、`approachColor` 帧率无关的颜色趋近（封印色阶、背景底色用它平滑过渡）。
- 星星 ★ 字符不在字体子集：用 `PathBuilder` 画五角星（10 顶点交替内外半径），未点亮的用 55 alpha。
- “假象再逆转”（捕获明光）：先用 `approachColor` 把色阶停在偏离的紫 / 暗琥珀，到事件点再切到玫瑰金并配闪光 + 重音，比一直保持最终色更有戏。
- 闪光一律克制：全屏闪 alpha ≤ 0.45、≤ 6 tick 褪去；光（glow/rays）画在物品下面，物品用 `addXf` 缩放弹出（RitualFx.pop）。
- 悬停物品提示：`f.hover(rect)` + `f.tooltip(...)`，提示文本在换件时预生成（`Screen.getTooltipFromItem`），不要每帧取。
- 文字 / 徽章宽度在 `buildView()` 里换件或窗口变化（`layout()` 置 builtIndex=-1）时预算；每帧只画。
- 截图：demo 的 dt 就是真实时间，等待步数按“真实秒数×20”估算；子界面（Mythic）约 110 tick 会自动关闭，截图延迟别设太大，否则拍到的是返回后的世界。
- 演示：`LOTTERY_UIDEMO_RITUAL=1 runUiDemoClient` 使用 `ScreenshotDemo.ritualSteps()`（本分支为 Summon / Mythic / WishReveal 三张）。

## 刮刮乐 / 玩家界面经验（lot-player 分支）
- 拖拽刮开：`f.input().addDrag(key, gridArea, drag)`，必须在格子之前登记；`move` 里把上一点到当前点按 BRUSH/2 步长插值再逐点 `scratchAt`，否则快速拖动会断线。
- 掩码用低分辨率（PIX=2 单位）`boolean[]` 每格一张，只记已刮掉的像素计数；达到 55% 自动整格揭晓，避免玩家必须刮满。
- 涂层不要每帧逐像素画：按掩码行合并成矩形段后 `UiDraw.fill`，或只对有变化的格子重建。
- 揭晓反馈：翻开时 burst 粒子 + 轻微缩放弹簧；中奖盖章用 easeOutBack；「全部刮开」直接进入结果态而不是逐格动画。
- 旧 `PlayScreen` 子类拆到 `RoundScreen` 接口：ClientBridge 只认接口；`PlayScreen.create` 返回类型要改成 `Screen`。
- 用 PowerShell `Set-Content -Encoding utf8` 改源文件会加 BOM（javac 报非法字符 \ufeff），改用 `[IO.File]::WriteAllText(path, text, new UTF8Encoding(false))`；`Get-Content` 默认也会把无 BOM 的 UTF-8 读成乱码，需 `-Encoding UTF8`。
- 注释里被乱码吃掉的换行会让下一行字段「消失」，出现一串「找不到符号」时先查 `//` 注释行尾。
- 兑奖台/礼盒等原来靠贴图的装饰，用 Skija 圆角矩形 + ring 拼出来即可，不需要新贴图；彩纸用真实时间 `f.dt()` 积分。
- 卡池主页空白用「橱窗」填充：高度 &lt; 46 单位时整块不画，保证小分辨率不重叠。

## 16. 管理员表单界面经验（TerminalScreen / RewardConfiguratorScreen / PrizePoolScreen）

- **公共表单件 `UiForm`**：统一收敛 `Toast`（底栏轻提示，2.8s 淡入淡出）、`Confirm`（配合 `modalOpen/drawModal/closeModal` 做删除/覆盖/未保存退出二次确认）、`Ring`（每帧 `begin()` 自动收集当前可见输入框，接管 `Tab / Shift+Tab / Enter / Esc`）、`NumField/TextField`（非聚焦时静默同步模型值，聚焦时不打断输入法组字）及 `wrap`（循环回绕，替代已删除的旧 `client/Stepper`）。
- **紧凑 `toggleRow` 宽度下限**：`UiControls.toggleRow` 右侧开关胶囊加内边距约占 32 单位，两字中文标签（如「启用」「上架」）至少给 `58` 单位宽，否则文字会被裁成 `…`。
- **下拉菜单避开原版物品层**：`UiDropdown` 展开层通过 `f.defer` 画在同一 Skija 帧末尾，仍处于原版 `renderItem` 之下；下拉应布置在无 `ItemStack` 图标的侧栏/页签（如米池左栏预设区、终端上架页签），避免展开菜单被物品网格穿透。
- **步进器旁色块外置**：卡券色标等小装饰块画在 `UiControls.stepper` 矩形外侧并留 2~3 单位间距，避免侵入步进器内部与居中文字碰撞。
- **未保存状态闭环**：模型变更统一走 `touch()` 置 `dirty = true` 并在顶栏显示 `UiForm.dirtyPill`；切换条目、新建、返回菜单、右上关闭钮与 `ESC` 均先过 `guardDirty(action)` 二次确认。
- **截图验证**：`LOTTERY_UIDEMO_ADMIN=1` 让 `ScreenshotDemo` 在 `1080a` 与最小窗口 `640x360`（`854×480` GUI 2）下遍历三个管理员界面及弹窗/下拉展开态。
