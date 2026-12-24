# FO 盾构机 8.2p10 · 只用现场真实宝库规划

- 日期：2026-12-19
- 分支：`feat/vault-corridor-7.0`
- 基线：`8.2p9`（提交 `2af136e9`）
- 性质：测试版 `8.2p10`，产物 `FO-8.2p10-1.21.11.jar`

## 一、现场 Bug 与根因

黄色光柱来自 `FO 不祥宝库 ESP` 对 `mc.world` 真实方块状态的扫描，是实际位置；蓝色预演却指向别处，成了“假路线”。

玩家本地证据（2026-12-19 01:43 左右）：

- `fo/vault-corridor-chambers.json`：起点区块 `(3553,6444)` 的记录 `vaults` 有 7 个坐标，但 `verified=1`、`loaded=7`；
- `logs/latest.log`：01:43:58 “已记录 1 号试炼之地…不祥宝库 7 个，现场验证 1/7 个”，随后仍“全局预演：1 座、6 个节点、5 段、317 面”；
- `fo/vault-corridor-checkpoint.json`：冻结 6 个节点、5 段、317 面。

代码根因：

1. `TrialChamberVaultPredictor.chamberAt` 用内置 `v26` 模板 + 种子推演整座试炼之地，只适用于与实际服务器结构版本/模板/布局一致的世界；不一致时坐标大量落空。
2. `FOVaultCorridor.recordCurrentChamber` 只用 `matched == 0` 拒绝，**命中 1 个就当作整座有效**，并保存 `chamber.vaults()` 的整张推演表，而不是只保存命中的真实方块。
3. `rebuildManualPlan` 无条件拿 `r.vaults()` 的全部预测点规划；ESP 的真实命中结果没有参与节点生成。
4. 旧版本冻结图纸只保证“不再重算”，无法识别输入节点本身是假的。

## 二、8.2p10 修复

### 1. 记录：只保存现场真实扫描到的不祥宝库

`recordCurrentChamber` 改为：

- 种子推演只用于识别当前是哪座结构、拿到起点区块/大致包围盒，**不再把 `chamber.vaults()` 当宝库坐标表**；
- 以预测包围盒水平外扩 16 格为扫描范围，遍历范围内所有区块的全部 section；先用调色板 `section.hasAny(state -> state.isOf(Blocks.VAULT))` 廉价过滤，再逐格筛 `Blocks.VAULT + OMINOUS=true`，最后用 `mc.world.getBlockState(pos)` 二次确认；
- 扫描范围内每个区块都必须已加载且不是 `EmptyChunk`；否则拒绝记录并提示“请在里面和四周走一圈，等区块加载好再点确定”。不会拿半张列表当成整座；
- 实扫为 0：拒绝记录并提示种子/结构版本对不上；
- 实扫到真实宝库：只把真实扫描结果写入 `record.vaults`；`verified`/`loaded` 都等于实扫数量，并打日志说明：
  - 若推演数与实扫不一致，明确提示“种子推演 X 个位置只命中 Y 个…已忽略推演点，仅按现场实扫到的 Z 个真实不祥宝库记录和规划”；
- 入口选择、已连/接驳站现场证据、安全站位全部基于真实宝库坐标计算，不再引用假预测点；
- 新记录在后续列表里显示“真实不祥宝库 N 个｜现场实扫确认 N 个”。

### 2. 旧记录自动按现场纠正

新增纯逻辑 `TrialChamberFieldScan`：

- `box(...)`：预测包围盒水平外扩 16 格得到扫描范围；
- `sortedDistinct(...)`：实扫结果按 x/y/z 确定性排序去重；
- `countPredictedMatches(...)`：计算推演坐标命中真实集合的数量，用于日志；
- `decide(record, fullyLoaded, actualCount)`：
  - `verifiedCount >= vaultCount`：以前已全部现场核过的记录，直接可信（区块没加载也能用存储的真实坐标）；
  - `verifiedCount < vaultCount`（旧版“只命中部分推演却存整表”的记录）：
    - 扫描范围未全部加载 → `WAIT_FOR_CHUNKS`：保留存档待核对，但**不参与本次规划**；
    - 范围加载完且实扫有宝库 → `REPLACE_WITH_ACTUAL`：用真实坐标替换整张表；
    - 范围加载完且实扫为 0 → `REMOVE_INVALID`：移除失效记录。

对应实现：

- `FOVaultCorridor.scanChamberSite` 完成真实方块扫描；
- `reconcileLegacyChambers` 在重建图纸前逐条检查旧记录：
  - `REPLACE_WITH_ACTUAL`：`record.withActualVaults(actual)` 保留起点区块、包围盒、确认位置、原入口/锚点，仅把宝库表与验证计数换成实扫值；日志报“现场实扫纠正旧记录…”；`chamberStore.replaceChambers` 原子替换并保存；
  - `REMOVE_INVALID`：剔除失效记录并保存；
  - `WAIT_FOR_CHUNKS`：只留在存档等待，不进入规划输入；模块保持开启并走近加载区块后，每约 2 秒自动复查一次，加载齐即自动修复并重建真实路线；
- `TrialChamberStore.replaceChambers`：按原顺序整体替换当前作用域记录，内容相同不置脏，空列表与删空一致清种子；
- 含未核实推演点的旧记录不允许凭旧 checkpoint 直接恢复假图纸（`restoreCheckpoint` 检查 `fullyFieldVerified`），必须先经现场实扫纠正；纠正好后重建新 checkpoint。

### 3. 列表提示

- 已经实扫确认的记录：`真实不祥宝库 N 个｜现场实扫确认 N 个`；
- 未纠正的旧记录：`旧记录未核对（当时仅命中 x/y，加载该区域后自动按实扫纠正）`，不会悄悄当成已验证。

## 三、对当前这份存档的效果

当前实时记录 `(3553,6444)` 是旧格式：推演 7、verified=1。换上 8.2p10 后：

1. 旧 checkpoint 因记录未全部现场验证而失效，不会复活那张 6 节点假图纸；
2. 在试炼之地附近加载区块并开启模块（或停用再启用），自动实扫该范围真实不祥宝库；
3. 保存并显示真实数量，只按这些真实坐标重新生成并冻结路线；
4. 若此时区块尚未加载齐，模块会明确提示暂不出图，走近加载后自动重试，绝不先画假路线。

本次没有直接修改玩家正在运行的实时存档文件；需要更新 jar 并重开游戏/模块让新逻辑生效。

## 四、验证与构建

- 新增 `TrialChamberFieldScanTest`（6 条）：部分命中旧记录按实扫替换/为空移除/未加载等待；完全实扫记录未加载仍可信；修复保留结构身份且验证计数等于实扫数；扫描范围与区块边界；实扫坐标排序去重；推演命中计数只认真实集合。
- `TrialChamberStoreTest` 新增 `replaceChambersPersistsActualScannedVaultsAndCanRemoveInvalidOnes`：替换真实坐标、剔除失效、落盘往返、作用域隔离、替换为空清种子。
- 全仓 **105 套件 / 823 测试通过，0 failures / 0 errors / 0 skipped**。
- `gradle build`：`BUILD SUCCESSFUL`，产物 `FO-8.2p10-1.21.11.jar`（4,556,891 字节）。

## 五、实机验证建议

1. 换入 8.2p10 jar，确保 `FO 不祥宝库 ESP` 与盾构机看到的是同一片已加载世界；
2. 站在出问题的试炼之地里（区块加载齐），停用再启用盾构机；
3. 聊天栏应出现“现场实扫纠正旧记录…真实扫描到 N 个不祥宝库”，列表显示“现场实扫确认 N 个”；
4. 新预演的宝库节点应与黄色光柱的真实位置一一对应；若再次点“确定当前位置”，实际扫描与推演不一致时会打印命中数并只记录真实点。
