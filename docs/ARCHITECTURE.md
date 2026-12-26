# FO 架构地图（ARCHITECTURE）

> 给 AI 与新人用的**一页定位表**。先读这里找到文件，再去改代码；不要全仓 grep / 通读。
> 行数与体量由脚本统计（2026-12-25，mod-version 8.9p1），大改后请同步更新本表。

## 30 秒定位

| 要找什么 | 去哪里 |
|---|---|
| 功能入口（Meteor Module 类） | `src/main/java/com/fo/addon/modules/<模块>.java`（古城在 `ancient/modules/`，注册在 `AddonTemplate.onInitialize()`） |
| 可单测的纯逻辑 | `src/main/java/com/fo/addon/utils/`（不依赖 MC 运行时） |
| 单元测试 | `src/test/java/com/fo/addon/`（与主代码同包名；共 115 个测试类） |
| 古城战利品/搜索核心 | `ancient/core/`（47 个类：资源加载、掷骰、路径点桥、开箱策略） |
| 地狱飞行核心 | `elytra/hell/`（状态机/逻辑/运行时）+ `modules/FOHellFlight.java` |
| 宝库连廊施工核心 | `vault/`（CorridorGeometry、CorridorDigger、LegalPlacer、TunnelDriver 等 24 个类） |
| 寻路封装 | `pathing/`（BaritonePathManager + BaritonePathManagerBase，顶层 793 行） |
| 混合注入 | `mixin/`（6 个小类） |
| 设置页自定义控件 | `gui/` + `utils/*Setting.java` |

## 模块注册表（`AddonTemplate.onInitialize()`，25 个）

| # | 模块 | 源码 | 约行数 | 职责 |
|---|---|---|---|---|
| 1 | FO 鞘翅采集 | `modules/ElytraCollector.java` | 394（已拆子类） | 鞘翅飞掠采集 + 储存/补给状态机 |
| 2 | FO 自动种树 | `modules/AutoTree.java` | 295 | 自动种树 |
| 3 | FO 自动扔垃圾 | `modules/AutoTrash.java` | 331 | 白名单/附魔书规则 批量子丢弃 |
| 4 | FO Log增强版 | `modules/AutoLog.java` | 307 | 日志增强 |
| 5 | FO 自动挖沙 | `modules/AutoMineSand.java` | 197（已拆子类） | 自动挖沙 |
| 6 | FO 自动挖矿 | `modules/AutoMining.java` | 239（已拆子类） | 自动挖矿（含工具策略） |
| 7 | FO 杀戮光环 | `modules/FOKillAura.java` | 638 | 联动彗星 KillAura 的杀戮光环 |
| 8 | FO 古城战利品搜索 | `ancient/modules/FOAncientCitySearch.java` | 562（已拆子类） | 古城定位/高亮/自动偷取/统计 |
| 9 | FO 附魔金采集 | `modules/FOEnchantedGoldCollector.java` | 613（已拆子类） | 古城附魔金采集（鞘翅基座） |
| 10 | FO 自动搬运 | `modules/StashMover.java` | 415（已拆子类） | 珍珠超穿自动搬运：双号/拉珍珠/三号模式 |
| 11 | FO 结构搜索 | `modules/FOStructureSearch.java` | 655 | 结构搜索 |
| 12 | FO 蘑菇岛定位 | `modules/FOMushroomFinder.java` | 279 | 蘑菇岛定位 |
| 13 | FO 3C萌新判断 | `modules/FOThreeCNewbieCheck.java` | 209 | 3C 服萌新判断 |
| 14 | FO 进食拉升 | `modules/FOEatLift.java` | 162 | 边吃边拉升 |
| 15 | FO 不祥宝库 ESP | `modules/FOVaultEsp.java` | 460 | 不祥宝库 ESP + 已开记录 |
| 16 | FO 不祥宝库战利品定位 | `modules/FOVaultLoot.java` | 391 | 种子预测宝库战利品 |
| 17 | FO 宝库连廊/盾构机 | `modules/FOVaultCorridor.java` | 509（已拆子类） | 宝库连廊路线与盾构施工 |
| 18 | FO 地狱飞行 | `modules/FOHellFlight.java` | 204（已拆子类） | 地狱鞘翅飞行（XP 模式/补给/修复） |
| 19 | FO 炼药大管家 | `modules/FOAutoBrewer.java` | 182（已拆子类） | 多酿造台并行全自动炼药 |
| 20 | FO 紫颂果农场打印机 | `modules/FOChorusFarmPrinter.java` | 424 | 紫颂果农场自动补种 |
| 21 | FO 自动上矿车 | `modules/FOAutoMinecart.java` | 362 | 静默转头+命中点交互上矿车 |
| 22 | FO Pitch40修复版 | `modules/FOPitch40Fix.java` | 400 | Meteor Pitch40 飞行接管/补烟花/抬边界 |
| 23 | FO 风暴三合成 | `modules/FOWindBurstSynthesis.java` | 178（已拆子类） | 自动合成风爆 III 附魔书 |
| 24 | FO 搜索高亮 | `modules/FOSearchHighlight.java` | 319 | 联动 REI 搜索高亮展示框与容器 |
| 25 | FO 迪克堵高速 | `modules/FODickHighway.java` | 483 | 附近找位搭「柱子+两颗蛋」迪克图案（上方方块底面挂放） |

## 包结构与体量

| 包 | 文件数 | 行数 | 主要类（行数） |
|---|---|---|---|
| `modules` | 24 | 29874 | StashMover(5485), FOEnchantedGoldCollector(3731), FOVaultCorridor(3615), ElytraCollector(3580) |
| `vault` | 24 | 7489 | CorridorGeometry(1225), CorridorDigger(1000), LegalPlacer(567), TunnelDriver(561) |
| `utils` | 70 | 6261 | StashMoveLogic(484), BlockClicker(291), BrewPotionChain(316), Pitch40FlightLogic(192) |
| `ancient.core` | 47 | 5494 | XaeroWaypointBridge(692), AncientJigsawSimulator(440), AncientChestStore(327), AncientEnchantData(321) |
| `ancient.modules` | 1 | 1734 | FOAncientCitySearch(1734) |
| `elytra.pure` | 4 | 1248 | EndNoisePure(621), EndCityPure(453) |
| `pathing` | 4 | 1186 | BaritonePathManager(914), IPathManager(177) |
| `elytra.hell` | 3 | 543 | HellFlightStateMachine(271), HellFlightLogic(183), HellFlightRuntime(89) |
| `utils.threec` | 3 | 354 | ThreeCQueryQueue(142), ThreeCCacheStore(122), ThreeCPlayerService(90) |
| `(根)` | 1 | 310 | AddonTemplate(310) |
| `mixin` | 6 | 180 | ThreeCNametagsMixin(63) 等 |
| `gui` | 1 | 74 | EnchantLevelMapSettingScreen(74) |

## 测试分布（114 个测试类）

- 根包 `com.fo.addon`：79 个
- `ancient`：14 个；`ancient.core`：18 个
- `elytra.hell`：3 个
- 全量跑法：`./gradlew build`（0 failures / 0 errors 才算通过）

## 大文件拆分状态（2026-12-24）

全部 Java 文件已 ≤800 行：最大 `pathing/BaritonePathManager.java` 793 行、`vault/CorridorGeometry.java` 784 行、`modules/StashMoverDual.java` 775 行。原 >800 行的模块已按 `XxxConfig` / `XxxBase` / `XxxUtil` / `XxxFlow` 等子类拆平，设置名、配置键与枚举常量名均未改；新增字段/方法时请放到对应的子类层，避免顶层再涨回 800 行以上。

## 资源与原生件

- `src/main/resources/fo/vault/vaulttool.exe`：cubiomes 同源宝库预测引擎（仅 Windows，首次使用释放到 `<游戏目录>/fo/tools/`）
- `src/main/resources/fo/ancient/`：古城结构 NBT/JSON 与战利品表（含 v26 兼容表）
- `libs/baritone-api-fabric-1.21.11-SNAPSHOT.jar`：本地 Baritone API（编译期）
- 构建配置：`gradle/libs.versions.toml`（版本号/依赖）

## 仓库目录

```
build.gradle.kts / src/    源码与构建（Gradle + Fabric Loom，原 fo/ 已平铺到仓库根）
docs/ARCHITECTURE.md       本文件
docs/dev/                  构建、发版、命名、设置页 UI 细则
docs/design/               模块设计文档（新写设计放这里）
docs/plans/                拆分计划
docs/archive/              AGENTS 全文、旧项目书（不要主动读）
releases/README.md         版本归档说明
```
