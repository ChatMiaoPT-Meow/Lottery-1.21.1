# 交接：彩票米池分支 AtomLib UI 重做（2026-11-13）

给接手的 agent。读完本文 + `E:\心自安然项目\.claude\skills\atomlib-ui\SKILL.md` 即可继续，不需要之前的对话。回复用户一律用**简体中文**。

## 1. 用户的原始需求

> 「Lottery-1.21.1-michi-branch 这个项目 UI 有很大的问题，而且也没有利用好 AtomLib 前置库的优秀性能。在尽量保留项目构建好的内容的情况下，调整 UI 层和使用时的体验、还有动画效果。然后把经验写成 skill 方便其他模型调用。记得省钱，能用 Sonnet 就用 Sonnet。」

用户已拍板：
- **AtomLib 改为客户端必装前置**（不再保留"没装 AtomLib 走原版"的双轨）。服务端代码不得引用 AtomLib。
- **全部界面都重做**（含管理员界面）。
- `module_shop` 仍是可选软依赖；`client/shop/GachaAddonPage` 用商店自己的渲染，不动。
- **省钱**：实现交给 Sonnet 子代理，主代理只规划 / 审查 / 合并。用户 Sonnet 余额紧张（11-13 时约 $10，已用掉一部分），所以**串行**跑子代理、每组截图 ≤3 张、编译输出截断。

## 2. 仓库与分支

- 仓库：`E:\心自安然项目\Lottery-1.21.1-michi-branch`
- 工作分支：**`feat/atomlib-ui-overhaul`**（从 `feat/michi-gacha-prototype` 切出），HEAD = `13c6770`（三组合并后），未 push。
- 用户原有的未提交改动，**不要动、不要提交**：`gradlew`（权限位）、`src/gametest/.../LotteryGameTests.java`（修了 `michiWishAnimAndRandomPoolTest` 缺 `freshData/fakePlayer` 的问题——已提交版本里这个测试编不过，主仓库因为有这处未提交修复所以能编过）、各 zip、`dist/`、`gradle/quickplay_michi.init.gradle`、`启动米池测试环境.bat`、`BRANCH_README.md.gdoc`。
- 编译（PowerShell，仓库目录；**不要** `cmd /c`，中文路径会失败）：
  ```powershell
  .\gradlew.bat compileJava compileGametestJava --offline -q "-PatomlibMavenRepo=E:/心自安然项目/Module-Shop/.atomlib/maven" 2>&1 | Select-Object -First 40
  ```
  当前 HEAD 编译通过（只有 2 个 `EventBusSubscriber.bus` 过时警告，既有）。

## 3. 已完成

| 提交 | 内容 |
|---|---|
| `7feeda1` | AtomLib 必装（mods.toml required/CLIENT，`atomlib_version_range=[0.4.0,)`）；地基 `client/ui/`；`GachaScreen` 重写；指南 `docs/ui-atomlib-guide.md` |
| `86e41a6` | 游戏内截图验证（`runUiDemoClient`）修 4 个地基 bug；新增 `UiControls/UiDropdown/UiScroll.list`、拖拽/长按输入、`UiItems.addXf/addFlip`；gametest `UiGalleryScreen` |
| `f49ab4c`（ui/ritual-b） | `PlayScreen`（展示墙，UiScreen 子类 + implements `RoundScreen`）、`CardScreen`、`CaseScreen`；`ClientBridge` 改 `instanceof RoundScreen` |
| `5705f9a`（ui/ritual-a） | `SummonScreen`、`WishRevealScreen`、`MythicScreen`；地基新增 `RitualFx`、`UiScreen.fullStage()` |
| `46dd6b9`（ui/player） | `ScratchScreen`（extends UiScreen implements RoundScreen，拖拽刮开）、`RedeemScreen`、`VoucherScreen`、`TerminalMenuScreen`；GachaScreen 当期橱窗填空白 |
| `b8b0ff7` `dd6ae1c` `13c6770` | 三个分支合并；`LegacyPlayScreen` 已删除；指南 §13~§15 为三组经验 |
| `51861ad` `1ea85eb` `279c9cf`（ui/admin） | 地基新增 `UiForm`；重做最后三个管理员界面 `TerminalScreen`、`RewardConfiguratorScreen`、`PrizePoolScreen`；删除旧 `Stepper.java`；1080p 与 `640×360` 游戏内截图验收通过；指南追加 §16 |

skill 已同步至最新：`E:\心自安然项目\.claude\skills\atomlib-ui\` 与 `E:\心自安然项目\.agents\skills\atomlib-ui\`（含 `kit/UiForm.java`、`kit/RitualFx.java` 及指南 §16）。

## 4. 剩余可选验收项（全部 14 个界面已完成迁移）

### 4.1 管理员组（已完成）
- `TerminalScreen`、`RewardConfiguratorScreen`、`PrizePoolScreen` 已全部迁至 `UiScreen` + `UiForm`，旧 `Stepper.java` 已移除，所有 `_wt/lot-*` worktree 与临时 `ui/*` 分支均已清理完毕。

### 4.2 统一验收（建议在 4.1 之前或之后让用户先测一次）
- 用户想亲自试玩：在仓库目录 `.\gradlew.bat runClient --offline "-PatomlibMavenRepo=E:/心自安然项目/Module-Shop/.atomlib/maven"`（脱离会话用 `Start-Process -FilePath gradlew.bat -ArgumentList ... -WindowStyle Hidden`），进世界后 `/gacha` 打开卡池；`/gacha config`、`/gacha presets` 是管理员入口。也可用用户自带的 `启动米池测试环境.bat`（它从 `..\Module-Shop` 跑 runClient，会同时加载商店）。
- 自动截图：`runUiDemoClient`（4 种窗口配置，见指南 §12）；只跑仪式组：环境变量 `LOTTERY_UIDEMO_RITUAL=1`。跑之前若 gametest 编不过，临时注释 `michiWishAnimAndRandomPoolTest`，截完还原。
- 已知待查 / 待修：
  1. 各组**只截过 1080p**；720p、854×480（ui=1 最小面积）、GUI 缩放 2/3/4 都要过一遍，重点看溢出/重叠。
  2. `VoucherScreen` 色块溢出已改宽度，**修后未截图确认**。
  3. 普通（灰）卡的品质文字对比度低（CardScreen）。
  4. `WishRevealScreen` 光束偏淡。
  5. 仪式动画的完整过程（翻牌全开、转轮停轮、宝箱爆开后、兑奖开箱后）截图里都没拍到落定态，需要游戏里实看。
  6. 概率弹窗显示「神话 含保底综合概率：0.000%」，而下方神话奖品 0.741%——疑似原有计算问题（不是 UI），单独查 `PityEngine` / 概率公示数据来源。
  7. `UiTextField` 输入法组字、选区未在游戏里验证（管理员组会大量用到）。

### 4.3 收尾
- 把管理员组与验收中的新经验同步进 skill：重新拷 `docs/ui-atomlib-guide.md` → `.claude/skills/atomlib-ui/reference/lottery-migration-guide.md`，`client/ui/*.java` → `kit/`，必要时补 SKILL.md 的「最致命的坑」。
- `BRANCH_README.md` 里关于"AtomLib 可选 / 三级软依赖"的描述要改成"AtomLib 客户端必装"。
- 版本号（`gradle.properties` 的 `mod_version`，现为 `0.5.0-michi-beta.3`）是否升级、是否推送、是否发 Release：**先问用户**（用户记忆：彩票仓库推送前先问，不发 Release）。
- 清理 worktree：`git worktree remove` 掉 `E:\心自安然项目\_wt\lot-ritual-a / lot-ritual-b / lot-player / lot-admin`（先确认 lot-admin 的 UiForm.java 已处理），以及对应 `ui/*` 分支（已合并，可删）。

## 5. 协作 / 环境经验

- 子代理曾两次失败：一次 `403 insufficient balance`，一次网关返回「该设备此前已被封禁」的 400。遇到就停下告诉用户，不要绕过。
- 并行时用独立 git worktree 按文件划分所有权，地基只新增；跨组接口（如 `RoundScreen`）由主代理定死后同时下发。
- 只结束自己启动的 java 进程（用户可能开着别的测试客户端，例如 Module-Shop-Eco 的）。
- 截图模式帧率低，动画按真实时间走，截图前要多等或给界面加 `demoXxx()` 钩子跳到指定阶段。
