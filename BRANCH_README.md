# Lottery-1.21.1 · 米池概率引擎与 AtomLib 全界面重做分支 (`feat/atomlib-ui-overhaul` / `0.5.0-michi-beta.3`)

本分支基于云端硬盘 [`心自安然项目/Lottery-1.21.1`](https://drive.google.com/drive/folders/18K0IEBc9OaUNrWCZ9vVJOwPxir4Wm3io)（`v0.4.0-beta.3`，参见原版 [`README.md`](https://drive.google.com/file/d/1qp2-ZECRgZUEAwxPnw04WRaoBVGOG5sn/view?usp=drivesdk)）与既有设计文档 [`抽卡小保底大保底方案.md`](https://drive.google.com/file/d/1PUTeqMbu7pEhX5oySc7a9wBJePanjm-l/view?usp=drivesdk) 构建，采用 **客户端必装 `AtomLib`（`[0.4.0,)`，服务端无需安装）+ 可选软依赖 `Module-Shop`**：
- **仅安装客户端前置 [`AtomLib`](https://drive.google.com/drive/folders/17ysgTwp-wLbAaKb4eORT9CgOCOpzOppx)（未安装 `module_shop`）**：独立运行，零商店类加载；全模组全部玩家端、三套祈愿仪式及三个管理员配置工作台界面均基于即时模式 Skija UI 套件（`client/ui/*`，见 `docs/ui-atomlib-guide.md`）绘制；
- **同时安装可选软依赖 [`Module-Shop`](https://drive.google.com/drive/folders/1QGnciUgHdODqfP-UlqXNr8UOZ5WyfktE)（`module_shop`）**：自动激活星币差额补券直抽、星币直抽定价、满包商店邮箱兜底，并通过 [`ShopModules.registerPage`](https://drive.google.com/file/d/16Jl43S-J16jhCCvH5tGKpba0mb8-SKJQ/view?usp=drivesdk) 直接嵌入商店主窗口 `GachaAddonPage`（对齐 [`ShopTheme`](https://drive.google.com/file/d/1xHcN8F2rL_YjkCPpJS9UfoAcDZbBL9kv/view?usp=drivesdk) 七套皮肤平滑过渡与 [`Motion`](https://drive.google.com/file/d/1hEBRT3gg0p6D4AvJH8qjIFoSGUWTMPFy/view?usp=drivesdk) 动效）。

## 1. “米池”核心概率与保底设计逻辑实现

本分支在 `PityTrack`、`PityState` 与 `PityEngine` 中实现了完整的现代米哈游式双轨概率与保底模型：

1. **双轨硬保底与线性软保底条件升级**：
   - 依据 [《原神》祈愿概率公示（米哈游官方）](https://ys.mihoyo.com/main/news/public) 与 [抽卡与保底设计：概率表、硬保底与软保底、期望计算与实现（LuxFire）](https://xslab.cloud/posts/design/gacha/)，角色活动池 5★ 基础概率为 `0.600%`，第 `1`–`73` 抽保持基础概率不变，从第 `74` 抽起进入线性软保底（每抽无条件概率 `+6.0%`，第 `89` 抽达 `96.6%`，第 `90` 抽硬保底 `100%`），使含保底综合概率精确收敛至 `1.600%`；4★ 基础概率为 `5.100%`、第 `10` 抽必出 4★ 或以上、综合概率 `13.000%`。
   - `PityEngine` 采用“先走基础池抽取，未达标时按 `(targetP - baseP) / (1 - baseP)` 执行条件概率升级”的精确两步算法，且 4★ 保底升级严格限制在 `[4★, 5★)` 区间内，确保第 10 抽不挤占 5★ 综合概率。
2. **大小保底（50/50 & 75/25）与 `featured` 卡池槽位标记**：
   - 在 `TicketType.Pool` 引用槽位上新增 `featured` 布尔标记（不污染共享 `PrizePool`），支持同一共享奖池在不同卡池中充当当期 UP 或常驻歪池。
3. **捕获明光（Capturing Radiance）机制**：
   - 参照 [Genshin Pity System: Soft Pity, 50/50 and Capturing Radiance（Timesaver.gg）](https://timesaver.gg/blog/genshin-pity-system-explained) 与 [Genshin Impact Pity Explained（Animon Life）](https://www.animonlifeofficial.com/animon-hub/genshin-pity-explained)，在限定角色池的 50/50 小保底判定中引入 `radianceStreak`（连续小保底歪常驻计数 `0..3`）：基础触发率为 `0.018%`，连歪 3 次后第 4 次小保底 **100% 必定触发捕获明光** 逆转为当期限定 UP，使小保底综合不歪率精确达到 **`55.00%`**。
4. **神铸定轨（Epitomized Path）命定值系统**：
   - 参照 [Timesaver.gg 5.0+ 神铸定轨规则](https://timesaver.gg/blog/genshin-pity-system-explained)，双 UP 武器池支持玩家自选一把当期 5★ UP 武器定轨，满 `1` 点命定值后下次出金 **100% 强制产出定轨目标武器** 并清零命定值；更换或取消定轨时自动重置命定值为 `0`。
5. **初行者迎新池折扣与限抽毕业 + 星辉/星尘副产物回馈**：
   - 参照 [《原神》祈愿概率公示（米哈游官方）](https://ys.mihoyo.com/main/news/public)，支持 `costMulti = 8`（十连八折）、`maxPullsPerPlayer = 20`（单人满 20 抽后自动毕业下架），以及 `byproductEnabled` 副产物回馈（3★ 附赠 15 星尘、4★ 附赠 2 星辉、5★ 附赠 10 星辉）。

## 2. 三套纯正 MC 无彗星抽卡动画、卡池级/随机绑定与「神话降临」复刻（`0.5.0-michi-beta.3` 核心升级）

针对 Minecraft 原生审美彻底移除了浮夸 HDR 溢光与彗星流星演出，新增 `WishAnimStyle` 枚举并完整恢复升级原版 [`Lottery-1.21.1`](https://drive.google.com/drive/folders/18K0IEBc9OaUNrWCZ9vVJOwPxir4Wm3io) 的稀有道具出场演出：

1. **三套纯正 MC 抽卡动画 + 随机模式（`WishAnimStyle`）**：
   - **`RUNE_SEAL`（附魔符文破封）**：四角青金石/紫水晶基座依次点亮并向中央附魔台与魔典汇聚银河字母符文（`ᔑ ᕊ 🄲 ...`），内外双层符文环逐格咬合晋升稀有度色阶；触发 **捕获明光** 时先故意停滞在紫晶/黯金假象，随后一枚 `-14°` 倾斜的 **玫瑰金火漆印章** 重砸破封（`ANVIL_LAND` + `BEACON_POWER_SELECT`）逆转为粉金明光。
   - **`CARD_DEAL`（牌堆发牌翻牌，`CardScreen` 升级版）**：从底部牌堆错峰旋转发牌上桌，高星/捕获明光卡背透出对应稀有度或粉金充能光柱并剧烈震颤；点击单张或「全部翻开」翻到 ★5 / 神话卡时立即切入全屏 **「神话降临」** 出场，落桌后展示 `[✦明光]` / `[◈定轨]` / `[UP]` 角标。
   - **`VAULT_REEL`（宝库十连转轮，`CaseScreen` 升级版）**：上锁宝箱蓄力震动炸裂开启，10 列纵向滚轮错峰飞旋、过冲回弹（高星与捕获明光滚轮进入后半段慢速爬行、边框脉冲呼吸并升腾火花），停定后切入 **「神话降临」** 出场。
   - **`RANDOM`（随机抽卡动画）**：每次祈愿由服务端在 `RUNE_SEAL` / `CARD_DEAL` / `VAULT_REEL` 之间随机抽取一套仪式（命中 `VAULT_REEL` 时服务端自动即时生成 10 列真实滚轮条带）。
2. **卡池级独立动画设置 + 玩家端动画偏好覆盖**：
   - **管理员按卡池绑定**：在 `RewardConfiguratorScreen`（米池工作台顶栏 `演出:符文/翻牌/转轮/随机` 按钮）、`TerminalScreen`（传统终端「玩法」页 `抽卡演出` 步进器）及 JSON 模版 `"wishAnim"` 字段中，可为每个卡池单独指定专属动画或设为 `random`。
   - **玩家端自由切换**：在独立 `GachaScreen` 与商店内嵌页 `GachaAddonPage` 中均提供 `演出:池设(...)` 切换钮，默认跟随当前卡池设定，也可随时切为强制随机动画或指定仪式。
3. **完整复刻与升级 `MythicScreen`（「神话降临」稀有道具出场）**：
   - 完整保留原版 `MythicScreen` 经典节奏：屏幕骤然全黑伴随两声监守者心跳（`WARDEN_HEARTBEAT`）→ 闪电横裂撕开屏幕（`LIGHTNING_BOLT_IMPACT`）→ 末地传送门轰鸣拉开上下黑幕（`enableScissor`）露出翻涌波纹帷幕、20 道旋转光束、24 刻符文环与升腾余烬 → **6.0 倍巨型道具** 旋转轻摆升起并伴随落定闪光 → 逐字打字机音效（`NOTE_BLOCK_HAT`）敲出物品名称与星级印记。
   - 新增米池 ★5 传说档联动与 **捕获明光裂隙变色**：当该 ★5 道具由捕获明光逆转产出时，裂隙先呈黯琥珀色撕开，随后伴随铁砧与紫晶和弦瞬间逆转为玫瑰粉金帷幕，并在标题上方点亮 `[✦ 捕获明光]` / `[◈ 命定达成]` / `[限定 UP!]` 徽章，结束后衔接 `PlayScreen` 十连展示墙（支持 `看票面 / 奖品` 自由切换）。

## 3. Module-Shop + AtomLib 经济与前端软依赖桥接层

本分支通过 `ShopCompat`（服务端经济/邮箱）与 `ShopClientCompat`（客户端 `AddonPage` / `SkiaFrame`）双隔离门面实现零泄漏软依赖：

1. **客户端商店内嵌页（`GachaAddonPage`）与矢量增强（`ShopClientCompatImpl`）**：
   - 当同时检测到 `module_shop` 与 `atomlib` 时，自动向 [`ShopModules.registerPage`](https://drive.google.com/file/d/16Jl43S-J16jhCCvH5tGKpba0mb8-SKJQ/view?usp=drivesdk) 注册「祈愿卡池」标签页：包含 `祈愿大厅 / 概率公示 / 抽卡记录 / 定轨` 分段顶栏、动画偏好切换胶囊、左侧卡池列表、右侧带 `ItemOverlay` 悬浮提示的当期 UP 橱窗、双轨软硬保底进度条与实时星币补差确认条，随商店 7 套皮肤（日间/夜间/樱糖/薄荷/雾蓝/奶茶/夜樱）实时联动变色。
   - `atomlib` 现在是**客户端必装前置**（服务端不需要）；`module_shop` 仍是可选软依赖，未安装时由 `GachaScreen` 作为独立祈愿大厅。
2. **星币差额补券直抽、星币直抽定价与满包邮箱兜底（`ShopCompat`）**：
   - 优先消耗实体祈愿券，缺口经玩家确认后通过 [`EconomyApi.take`](https://drive.google.com/file/d/1ay2cRnn4eytGWSAteJdjBrs1oSqYG6T9/view?usp=drivesdk) 原子扣币补齐（支持固定单价或自动读取 [`ShopApi.mall()`](https://drive.google.com/file/d/1kQQZsdT7q2jY_9TvQe_GRILxIpSNzyeh/view?usp=drivesdk) 货架价），亦支持纯货币直抽定价；
   - 发奖时若背包已满，溢出奖品与星辉/星尘副产物自动合并调用 [`MailApi.sendItemMail`](https://drive.google.com/file/d/1vO8Fjc76HI2SMm5LkxK3qgr9DmQ5g-QY/view?usp=drivesdk) 投递至商店离线邮箱（邮箱满时自动降级脚下掉落，绝不吞物）。

## 4. 内置 5 套直接可用的配置模版

| 模版文件 / 预设名称 | 默认抽卡动画 (`wishAnim`) | 基础概率 (5★ / 4★ / 3★) | 硬保底 / 软保底 | UP、商店桥接与特色机制 | 参考依据 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `01_character_event_wish.json` (`限定角色池`) | `rune_seal` (`附魔符文破封`) | `0.60%` / `5.10%` / `94.30%` | `90` 硬 / `74` 软 (`+6%/抽`) | `50/50` + **捕获明光 (`55%` 综合不歪)** + `160` 补差 | [原神概率公示](https://ys.mihoyo.com/main/news/public)、[Timesaver.gg](https://timesaver.gg/blog/genshin-pity-system-explained) |
| `02_weapon_epitomized_path.json` (`神铸武器池`) | `vault_reel` (`宝库十连转轮`) | `0.70%` / `6.00%` / `93.30%` | `80` 硬 / `63` 软 (`+7%/抽`) | `75/25` 双 UP + **神铸定轨 (`1` 命定值)** + `160` 补差 | [Timesaver.gg](https://timesaver.gg/blog/genshin-pity-system-explained)、[Animon Life](https://www.animonlifeofficial.com/animon-hub/genshin-pity-explained) |
| `03_starrail_lightcone_warp.json` (`星穹光锥池`) | `card_deal` (`牌堆发牌翻牌`) | `0.80%` / `6.60%` / `92.60%` | `80` 硬 / `66` 软 (`+7%/抽`) | `75/25` 单 UP + 星轨专票 + `160` 补差 | [鸣潮/米池横向机制参考](https://wuwa.icehe.life/gacha-guide) |
| `04_standard_wanderlust_wish.json` (`奔行常驻池`) | `random` (`随机抽卡动画`) | `0.60%` / `5.10%` / `94.30%` | `90` 硬 / `74` 软 (`+6%/抽`) | 纯常驻无 UP，每次祈愿随机体验三套仪式之一 | [原神概率公示](https://ys.mihoyo.com/main/news/public) |
| `05_beginner_novice_wish.json` (`初行迎新池`) | `card_deal` (`牌堆发牌翻牌`) | `0.60%` / `5.10%` / `94.30%` | `20` 硬 / `10` 硬 (4★) | **十连八折 (`8` 券或直抽 `1280` 星币)** + **`20` 抽上限毕业** | [原神概率公示](https://ys.mihoyo.com/main/news/public) |

## 5. 构建与测试说明

仓库已随附编译期接口包 `libs/module_shop-1.1.0-api.jar` 与 `gradle/atomlib.gradle`（均为 `compileOnly`，不会打入最终 Jar），在具备 JDK 21 与联网 Gradle 环境的开发机上直接执行：

```bash
# 编译单一发行 Jar（输出至 build/libs/lottery-0.5.0-michi-beta.3.jar，支持单模组独立运行及 Module-Shop + AtomLib 自动联动）
./gradlew build

# 本地挂载 Module-Shop 完整运行包与 AtomLib 实机联调：
./gradlew runClient -Pmodule_shop_jar=/path/to/module_shop-1.1.0.jar

# 运行包含米池概率引擎、多仪式与随机动画路由、Module-Shop 软依赖桥接全套断言的自动化测试
./gradlew runGameTestServer
```
