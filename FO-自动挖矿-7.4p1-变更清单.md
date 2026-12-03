# FO 自动挖矿 7.4p1 变更清单（都改了啥）

- 版本：`7.4p1`（测试版）
- 模块：`fo/src/main/java/com/fo/addon/modules/AutoMining.java`
- 新增：`utils/AutoMiningCrafting.java`、`utils/MiningStats.java`
- 不改：模块显示名、其他设置名、23 态状态机主干

---

## 一、启动/关闭时写进 Baritone 的参数

| 时机 | 参数 | 值 | 说明 |
|---|---|---|---|
| 开启自动挖矿 | `mineScanDroppedItems` | `true` | **无条件写入**，不再受设置项控制；地上的钻石/残骸会被当成挖掘目标，存完盒会自己走过去捡 |
| 开启自动挖矿 | `assumeExternalAutoTool` | `true` | 告诉 Baritone「有外部自动工具」，它自己不再换工具；实际换工具交给彗星 AutoTool |
| 关闭自动挖矿 | 以上两个参数 | **保持 `true`，不恢复原值** | 不做备份、不还原；下次开模块不用重复写 |

- 删除设置项「捡取挖掘掉落物」，避免出现「开关关了但代码还强制 true」的矛盾。
- 不再调用 `setAutoTool(false)`：Baritone 的 `autoTool` 设置保持原样，只靠 `assumeExternalAutoTool=true` 短路它的换工具逻辑（`MovementHelper` 里的判断是 `autoTool && !assumeExternalAutoTool`），所以 Baritone 不会抢工具，彗星 AutoTool 正常换斧头/时运镐/精准镐。
- `exploreForBlocks` 不写入，走 Baritone 默认 `true`（无矿自动随机探索）。
- `mineGoalUpdateInterval` 不动，走默认 5 tick。

对，就是这个关系：彗星 AutoTool 开着负责选工具，Baritone 被 `assumeExternalAutoTool=true` 告知「外面有人管工具」，它自己就不碰热键栏了。

---

## 二、设置项改动

**删除**

- `捡取挖掘掉落物`（`pickDroppedItems`）——改为启动时强制 `mineScanDroppedItems=true`。

**新增**

| 设置名 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `挖矿统计` | 开关 | 开 | 关闭模块/断线/定时汇报 |
| `统计面板` | 开关 | 开 | 游戏内 HUD |
| `面板位置` | 枚举 | 右上 | 左上 / 右上 / 左下 / 右下 |
| `汇报间隔` | 整数 | 10 分钟 | 1~60 分钟 |

其余设置项名称、默认值全部不动。

---

## 三、逐项修改

### 3.1 工具选择：改用彗星 AutoTool 的评分

**文件**：`AutoMining.java` → `findBestToolSlot(BlockPos)`

**旧**：只要背包里有时运镐就返回时运镐，挖工作台/潜影盒也拿镐。

**新**：
- 用 `mc.world.getBlockState(pos)` 取方块状态；
- 对 0~35 每个物品调用彗星 `AutoTool.getScore(stack, state, true, true, EnchantPreference.Fortune, s -> true)`；
- 取分数最高且 `>= 0` 的槽位。

效果：末影箱只认精准采集；矿石只认时运；工作台/潜影盒/木头按 `getDestroySpeed` 选最快的正确工具（斧头）；石头选镐。规则和彗星 AutoTool 完全一致。启动时继续确保 AutoTool 处于开启状态。

**同时**：`onActivate` 删除原来的 `setAutoTool(false)`，改为 `setAssumeExternalAutoTool(true)`；Baritone 的 `autoTool` 开关不再动，靠「假设外部自动工具」让它不换工具。

### 3.2 合成：改走配方书

**新增文件**：`utils/AutoMiningCrafting.java`

- `findRecipe(Item output)`：遍历 `mc.player.getRecipeBook().getOrderedResults()` → `RecipeResultCollection.filter(RecipeFilterMode.ANY)` → `entry.display().result().getFirst(SlotDisplayContexts.createParameters(world))`，匹配目标物品；结果缓存。
- `placeRecipe(AbstractContainerMenu menu, RecipeDisplayEntry entry, boolean craftAll)`：调用 `mc.interactionManager.clickRecipe(menu.syncId, entry.id(), true)`。
- `invalidateCache()`：模块重置/重连时清缓存。

**文件**：`AutoMining.java` → `craftDiamondBlock()` / `crafting()`

**旧**：手动 `QUICK_CRAFT` 把最大一堆钻石拖进 9 格；取出一块就关台。

**新**：
1. 输出槽有钻石块：
   - 能收（空位，或已有钻石块堆未满）→ `QUICK_MOVE` 取走，`stats.blocks++`，等 `合成等待延时`，继续下一轮；
   - 不能收 → 丢一组钻石腾位（见 3.3），下一 tick 重试；
2. 钻石不足 9 → 本轮结束，关台去存储；
3. 配方书找不到钻石块配方 → 提示「服务器未解锁钻石块配方」，关台去存储；
4. `clickRecipe(..., true)` 让服务端铺料，等 `合成等待延时`；
5. 连续 5 次铺不出结果 → 提示「合成失败」，关台去存储。

**删除**：`clearCraftingGrid()`、合成里的 `QUICK_CRAFT` 拖拽段、`returnCursorStack(h)` 调用（其他流程的 `returnCursorStack` 保留）。

**保留**：`findLargestDiamondSlot()`（只用于丢钻石腾位）、`diamondCount()`（判断是否 ≥9）。

### 3.3 取产物/背包满：丢一组钻石

- 取产物前先判断：有空位，或已有同类钻石块堆未满 → 直接取。
- 都没有 → 用 `findLargestDiamondSlot()` 找最大钻石堆，`PICKUP` 后丢到 `-999`，提示「背包已满，丢弃一组钻石腾出空间」。
- 丢掉的钻石不特殊处理：`mineScanDroppedItems=true` 会把它们当挖掘目标，存完盒回挖矿后 Baritone 会去捡。
- 背包里没有钻石可丢（理论上不会，钻石 <9 不会进合成）→ 提示「背包已满且没有空位合成钻石块」并关闭模块。

### 3.4 存储只认钻石块

- 钻石模式 `target = Items.DIAMOND_BLOCK`；残骸模式 `target = Items.ANCIENT_DEBRIS`。
- 不做原矿降级。
- 背包满、钻石块为 0、钻石不足 9 → 提示「背包已满，没有可存的钻石块」并关闭模块，不再放盒/挖盒空转。

### 3.5 放方块必须确认成功

**涉及**：`placingCraftingTable()`、`placingShulker()`、`placingEnderChest()`

**旧**：`placeBlockAt` 发包后直接记 `placedPos`，10 tick 后开容器。

**新**：每次放置后：
1. 等 10 tick（给服务器延迟留余量）；
2. 检查 `mc.world.getBlockState(placedPos)` 是否为预期方块（工作台 / 任意颜色潜影盒 / 末影箱）；
3. 不对 → `placedPos = null`，换一个放置格重试，最多 3 次；
4. 3 次仍失败 → 中文报错并关闭模块。

新增字段：`placeVerifyTicks`、`placeRetryCount`、`placeExpectedBlock`。

### 3.6 打开容器节流

**文件**：`openContainer(BlockPos)`

- 增加 `lastOpenTick`；两次右键至少间隔 4 tick，避免高延迟下每 tick 发包把界面开了又关。
- `openContainerTicks` 超时逻辑保留，仍为 20 秒。

### 3.7 修镐只修时运镐

**涉及**：`findLowDurabilityPickaxe()`、`repairingPickaxe()`、`isPickaxeRepaired()`

**旧**：返回背包里第一把低耐久镐，可能是精准镐/备用镐；挖石英时手上是时运镐，被选中的那把永远吃不到经验修补。

**新**：
- `findLowDurabilityPickaxe()` 只检查 `findFortunePickaxeSlot()` 返回的时运镐；时运镐耐久正常就不进修镐。
- 进入修镐时把时运镐切到当前热键槽（若在背包里则 `InvUtils.move().toHotbar`），保证经验修补落在它身上。
- 新增 60 秒（1200 tick）超时：修不好提示「时运镐未修复，继续挖矿」，回 `MINING`。
- 石英块/石英丢弃只保留在下界修镐流程。

### 3.8 安全点不再把草方块当危险方块

**文件**：`isSolid5x5x5()`

- 删除 `|| b instanceof GrassBlock`。
- 保留植物、花、流体、岩浆、岩浆块、火把、沙砾、可替换方块的排除。

### 3.9 深暗之域逃离加超时

**文件**：`escapingDeepDark()`

- 记录 `escapeStartTick`；
- 超过 30 秒（600 tick）未到达 → 重算逃离点；
- 连续 3 次失败 → 报错并关闭模块，不再永远卡在逃离态。

### 3.10 挖矿统计（HUD + 聊天）

**新增文件**：`utils/MiningStats.java`（纯逻辑，可单测）

- 统计项：本局挖到的钻石数量（钻石 + 钻石块 ×9，按价值算）、合成钻石块数、存盒次数（只统计真正存入过钻石/钻石块的盒子）、时长、效率（颗/小时）。
- 计数规则：
  - 每 20 tick 采样一次背包价值；
  - 正增长累加；负增长只重置基准（存盒造成的不算倒退）；
  - 主动丢钻石时记入「待回收额度」，捡回来不重复计数；没捡回来则少算，不会多算。
- 残骸模式统计远古残骸个数，不做 ×9 折算。

**文件**：`AutoMining.java`

- `onActivate`：初始化统计（模式、起始 tick、当前背包价值）。
- `onTick`：每 20 tick 采样；每满 `汇报间隔` 分钟发一次聊天汇报。
- `storingItems` 存完一盒：`stats.boxes++`。
- `craftDiamondBlock` 每取出一块：`stats.blocks++`。
- `onDeactivate` / 断线：强制发一次聊天汇报。
- 新增 `onRender2D(Render2DEvent)`：`统计面板` 开启时画 4 行文字，带半透明底色，位置由 `面板位置` 决定。

HUD 示例：

```
FO 自动挖矿
钻石 128 颗（合成 14 块）
57.6 颗/小时 · 2小时13分
时运镐 1203/1561 · 存盒 3 次
```

聊天示例：

```
[FO 自动挖矿] 本局 2小时13分｜钻石 128 颗（14 块）｜效率 57.6 颗/小时｜存盒 3 次｜时运镐 1203/1561
```

---

## 四、新增/删除代码清单

**修改**

- `pathing/IPathManager.java`：新增 `void setAssumeExternalAutoTool(boolean enabled)`；`setMineScanDroppedItems` 的注释改为「不备份、关闭不恢复」。
- `pathing/BaritonePathManager.java`：实现 `setAssumeExternalAutoTool`（反射写 `assumeExternalAutoTool`，不调 `backupSetting`）；`setMineScanDroppedItems` 去掉 `backupSetting`，只写值。
- `pathing/NopPathManager.java`：补空实现。
- `AutoMining.onActivate`：删除 `setAutoTool(false)`；新增 `setAssumeExternalAutoTool(true)`；`setMineScanDroppedItems(true)`。
- `AutoMining.onDeactivate`：`resetMiningAvoidance()` 仍恢复避让和 Y 范围，但上面两个参数不在备份列表里，保持 `true`。

**新增文件**

- `utils/AutoMiningCrafting.java`：`findRecipe` / `placeRecipe` / `invalidateCache`
- `utils/MiningStats.java`：`reset` / `sample` / `noteStorage` / `noteDrop` / `addBlock` / `addBox` / `efficiency` / `formatDuration` / `hudLines` / `chatLine`

**删除**

- 设置项 `pickDroppedItems`
- `craftDiamondBlock()` 里的 `QUICK_CRAFT` 拖拽、`clearCraftingGrid()` 调用、`returnCursorStack(h)` 调用
- `clearCraftingGrid()` 方法本身

**保留**

- `findLargestDiamondSlot()`（丢钻石用）
- `diamondCount()`（判断 ≥9）
- 其他 `returnCursorStack` 调用（石英合成、末影箱交换）
- 23 态状态机与现有存储链

---

## 五、测试与版本

- 新增单测：
  - `MiningStatsTest`：价值折算、正负增长、丢钻待回收、效率、时长格式化；
  - `DiamondDropTest`：无空位时选最大钻石堆、丢完能腾出一格；
  - `ToolChoiceTest`：工作台选斧头、钻石矿选时运镐、末影箱选精准镐。
- `./gradlew build` 0 failures / 0 errors。
- `mod-version = 7.4p1`，产物 `FO-7.4p1-1.21.11.jar`，tag `7.4p1`，Release 勾 Pre-release。
- 实际提交：
  1. `b4d0ea1` `fix(自动挖矿): 工具走彗星AutoTool、配方书合成、丢钻腾位、放置校验与统计HUD（7.4p1）`（代码 + 测试 + 版本号）
  2. `04fa249` `docs(自动挖矿): 7.4p1 修复项目书与变更清单`
  3. `811ad22` `docs(releases): 记录 7.4p1`
  4. `4629f32` `fix(自动挖矿): 存盒统计只计真正存入过物品的盒子（7.4p1）`
- 分支 `feat/auto-mining-7.4`，tag `7.4p1`，Release：https://github.com/jialebot6666/FO/releases/tag/7.4p1

---

## 六、不动的东西

- 模块显示名 `FO 自动挖矿`、其余设置项名称。
- 23 态状态机主干、存储链流程。
- `BaritonePathManager` 现有方法，不新增反射字段。
- `build.gradle.kts` 版本拼装逻辑。
- 不生成 `.bak` 备份。
