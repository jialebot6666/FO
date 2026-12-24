# 大文件拆分计划（SPLIT-PLAN）

> 状态：**计划稿，待用户确认后逐项实施**。拆分是纯重构：不改行为、不改设置名/组名（设置名=配置键，见 `docs/dev/SETTINGS_UI.md`）、每步都跑 `cd fo && ./gradlew build` 全绿后再提交。
> 拆分原则：一次只拆一个文件、一个提交只搬一块、优先搬「纯逻辑/无状态」部分并补单测；主模块只留「设置 + 生命周期 + 调度」。

## 目标线

| 指标 | 现在 | 目标 |
|---|---|---|
| 单文件 | 最长 5485 行，8 个文件 >1500 行 | 单文件 ≤ 800 行 |
| 一次任务读取量 | 改一处要读整份 3000~5000 行 | 只读目标类 ≤ 800 行 |
| 模块类职责 | 设置 + 状态机 + 寻路 + 交互 + 渲染 全在一份 | 模块类只做注册/设置/生命周期 |

## P1 `modules/StashMover.java`（5485 行 → 目标模块 ≤ 800 行 + 8 个协作类）

现成的小节注释（行号为 2026-12-24 版）就是天然的拆分边界：

| 新类（建议） | 从原文件搬什么 | 原行范围（约） |
|---|---|---|
| `StashMover`（保留） | 设置字段、`onActivate/onDeactivate`、主 tick 调度、模式分派 | 设置 199–775；生命周期 1094–1198；主循环 1320–1410 |
| `StashAntiStuck` | 防卡判定（照 ZenithProxy futa AntiStuck） | 1045–1093、1199–1319 |
| `StashApproach` | 真实转头 + 1 格级站位（短按键，不调寻路） | 2592–3594 |
| `StashDualMover` | 双号搬运状态机 + 入口判区 + 回程票/到达判定 | 790–1044、1411–2144 |
| `StashTrioMover` | 三号模式（投掷子步骤、补珍珠、确认） | 2145–2591 |
| `StashPearlPuller` | 拉珍珠端（miku 珍珠大管家逻辑） | 3595–3826 |
| `StashInteract` | 通用交互工具（开箱、容器点击、距离口径 `min(4.5, 服务端交互距离)-0.05`） | 3826–4136 |
| `StashInstantAccess` | 1 tick 瞬时存取测试开关 | 4137–4234 |
| `StashEnderChestRelay` | 末影箱中转（双号/三号共用） | 4235–结尾 |

顺序：① `StashInteract`（被最多地方调用，先搬）→ ② `StashAntiStuck` → ③ `StashPearlPuller` → ④ `StashDualMover` → ⑤ `StashTrioMover` → ⑥ 其余。
每步：搬字段/方法进新类（保持 package-private 可见性便于过渡）→ 全量测试 → commit；最后把新类登记进 `docs/ARCHITECTURE.md`。已有测试：`StashMoverUiTextTest`、`StashPearlLogicTest`、`FaceRetryLogicTest`、`StoreOpenLogicTest`、`OpenBoxRetryLogicTest`、`SafeSpotTest` 等。

## P2 `modules/FOEnchantedGoldCollector.java`（3731 行）

内部已有 `State / AscendPhase / StationStep / StorageMode` 枚举，按状态机阶段拆：

| 新类（建议） | 职责 |
|---|---|
| `FOEnchantedGoldCollector`（保留） | 设置 + 生命周期 + 顶层状态分派 |
| `GoldCollectShaft` | 竖井挖掘/每格流体检查/升井回填、取箱后先回竖井底 |
| `GoldCollectFlight` | -85° 起飞、P40 巡航、12 格盘旋、垂直落点、空中转场 |
| `GoldCollectStorage` | 开箱、存储、黑名单 `fo-enchanted-gold-auto.json` |
| `GoldCollectSupply` | 补给（垫脚方块/食物/烟花）与断点恢复 |

注意：`AscendPhase / StationStep / StorageMode` 是设置枚举，**枚举名与常量名不能改**。

## P3 `modules/FOVaultCorridor.java`（3615 行）与 `vault/`（24 类 7489 行）

模块内已有 `Stage / ChamberSiteScan / UsableChamber / ReconciledChambers / ConnectionInspection`：

| 新类（建议） | 职责 |
|---|---|
| `FOVaultCorridor`（保留） | 设置 + 生命周期 + Stage 调度 |
| `CorridorChamberScan` | 试炼之地/宝库扫描与融合（`ChamberSiteScan/UsableChamber/ReconciledChambers`） |
| `CorridorPlanner` | 路线规划 + `ConnectionInspection` |
| `CorridorConstruction` | 调用 `vault/CorridorDigger`、`LegalPlacer`、`TunnelDriver` 的施工编排 |
| `CorridorCheckpoint` | 冻结图纸/断点续挖持久化（已有 `VaultCorridorCheckpointStore` 可测） |

`vault/CorridorGeometry`（1225 行）和 `CorridorDigger`（1000 行）是纯几何/施工算法，可各自再拆出「几何计算（纯静态可测）」与「世界交互」两层。

## P4 `modules/ElytraCollector.java`（3580 行）

内部已有 `SweepSide / State / CollectStep / StoragePhase / ShipTarget / ShipWaypoints / DragonHead / MoveOp / SupplyRule`：

- `ElytraCollectSweep`（扫描/采集步骤）、`ElytraCollectStorage`（StoragePhase/ShipTarget/ShipWaypoints）、`ElytraCollectSupply`（SupplyRule）、`ElytraCollectMove`（MoveOp/DragonHead 移动原语）
- 纯判定继续往 `utils/` 提（已有 `ElytraLogic` 类测试）

## P5 其他 >1500 行文件

| 文件 | 行数 | 拆分方向 |
|---|---|---|
| `modules/AutoMining.java` | 2055 | 「挖矿模式/状态机」「拾取目标」「工具策略 ToolStrategy」三段各自成类 |
| `modules/FOAutoBrewer.java` | 1746 | `Site` 扫描/`StandJob` 单台任务/取料·存箱、`BrewPotionChain` 已有纯逻辑 |
| `ancient/modules/FOAncientCitySearch.java` | 1734 | 模块只留设置/状态；搜索编排、高亮渲染（`utils`）、偷取（已有 `AncientStealLogic`）分开 |
| `modules/FOHellFlight.java` | 1484 | 补给（`BoxSupply`/`ClickOp`）与飞行控制分离；状态机已在 `elytra/hell/` |

## 验收标准（每拆完一个文件）

1. 原文件行数降到目标范围，新类各自 ≤ 800 行；
2. `cd fo && ./gradlew build` 0 failures / 0 errors，原测试一条不少；
3. 设置名/组名/枚举常量名与拆分前完全一致（`StashMoverUiTextTest` 等文案测试保证）；
4. 更新 `docs/ARCHITECTURE.md` 的包体量表与模块表；
5. 单独一个 commit，信息写清「refactor(模块): 拆出 Xxx」。

> 注：本计划不含改功能。想顺手修的 bug 另开任务、另写测试，不混在重构提交里。