# FO 自动挖矿 7.4p1 修复项目书

- 版本线：`7.4p1`（测试版）
- 模块：`fo/src/main/java/com/fo/addon/modules/AutoMining.java`
- 参考实现：Evernight `modules/auto/AutoMining`（Mojang 映射，只借机制，不抄代码）
- 本轮范围：修 7 处硬伤 + 新增「挖矿统计」；不做无矿推进（Baritone 的 `exploreForBlocks` 已自带）

---

## 一、修复项

### 1. 工具选择交给彗星 AutoTool

**现象**：挖工作台、潜影盒时不切斧头，一直拿镐敲。

**根因**：`findBestToolSlot()`（2002 行）只要背包里有时运镐就永远返回时运镐，不看方块类型；FO 手动 `mineBlock()` 走的是 `updateBlockBreakingProgress`，不会触发彗星 AutoTool 的换工具事件，所以 AutoTool 也管不到。

**改法**：
- 手动挖方块时不再自己写规则，直接调彗星 `AutoTool.getScore(stack, state, 精准挖末影箱, 时运挖矿, EnchantPreference.Fortune, ...)` 给 36 格评分，取最高分。
- 这套评分就是彗星 AutoTool 的规则：末影箱必须精准、矿石必须时运、其他方块按 `getDestroySpeed` 选最快的正确工具（木方块自然是斧头）。
- 启动时继续确保 AutoTool 处于开启状态（现有 V4.55 逻辑保留）。

**验收**：挖工作台/潜影盒拿斧头；挖钻石/石英拿时运镐；挖末影箱拿精准镐；清 3x3x3 拿镐。

### 2. 合成走配方书

**现象**：放置工作台后合成出错：只合一个块、钻石分堆合不出来、合成格填不满一直卡。

**根因**：`craftDiamondBlock()` 手动把 9 颗钻石拖进合成格：只从最大的一堆拖、分堆时填不满 9 格；取出一块就 `return true` 关台，剩下的钻石不再合。

**改法**：
- 新增 `utils/AutoMiningCrafting.java`，按 Yarn 1.21.11 的 API 走配方书：
  - `mc.player.getRecipeBook().getOrderedResults()`
  - `RecipeResultCollection.filter(RecipeFilterMode.ANY)`
  - `RecipeDisplayEntry.display().result().getFirst(SlotDisplayContexts.createParameters(world))`
  - `mc.interactionManager.clickRecipe(menu.syncId, entry.id(), true)`
- `craftDiamondBlock()` 改成循环：
  1. 输出槽有钻石块 → 判断能不能收（空位或并入已有钻石块堆）→ `QUICK_MOVE` 取走，等 `合成等待延时`，继续下一轮；
  2. 钻石不足 9 → 本轮结束，关台去存储；
  3. 配方书找不到钻石块配方（服务器没解锁）→ 提示一次「服务器未解锁钻石块配方」，关台去存储；
  4. 其余情况 `clickRecipe(..., true)` 让服务端铺料，等延时；连续 5 次没铺出结果 → 放弃，关台去存储。
- 删掉 `QUICK_CRAFT` 拖拽、`returnCursorStack`、`findLargestDiamondSlot` 那一整段手动逻辑。

**验收**：背包有 27 颗钻石，一次把 3 个钻石块全合完再关台；钻石分 5+4 两堆也能合；合成格不再残留物品。

### 3. 取产物 / 背包满时怎么处理（回答「它是怎么办的」）

**Evernight 的做法**：
- `takeCraftedResult()` 先 `canAcceptCrafted()`：有空位，或背包里已有同类物品且没满堆，才算放得下；
- 放不下就调 `throwStack(丢弃优先级)`。**合成钻石块时传的是空列表**，所以它什么都不丢、直接不取产物；
- 连续 5 次铺料失败 → 标记合成不可用，关台，按原矿钻石存（它的存储目标会自动降级）。

**我们的做法（只存钻石块，按你的决定）**：
- 取产物前先看：空位 / 已有钻石块堆未满 → 直接取；
- 都没有 → 丢**一组钻石**腾一格（`findLargestDiamondSlot` 找最大堆，PICKUP 后丢到 -999），不做垃圾白名单；
- 丢掉的那组钻石不用管：Baritone 的 `mineScanDroppedItems` 默认开，`BlockOptionalMeta` 的掉落表把钻石算进了挖掘目标，存储完成回到挖矿后它会自己走过去捡；
- 背包里连一组钻石都没有可丢（钻石不足 9 时根本不会进合成，理论上不会出现）→ 提示「背包已满且没有空位合成钻石块」，关模块；
- 石英/石英块只出现在下界修镐流程，钻石模式不涉及。

### 4. 存储只认钻石块

**现状**：`craftDiamondBlock` 只存 `Items.DIAMOND_BLOCK`，钻石不足 9 颗时背包满了会「没东西可存 → 无限放盒挖盒」。

**改法**：
- 保持钻石模式只存钻石块、残骸模式只存远古残骸，不做原矿降级（按你的要求）。
- 增加一条兜底：背包满、钻石块为 0、钻石又不足 9 颗时，提示「背包已满，没有可存的钻石块」并关闭模块，不再空转。
- 钻石 ≥9 时先合成再存，合成失败也走上面的提示。

### 5. 放方块必须确认成功

**现象**：放工作台/潜影盒/末影箱被服务器拒绝时，模块仍以为放好了，对着空气右键，20 秒后「打开超时」直接断线。

**改法**：
- 放置后等 10 tick，检查 `mc.world.getBlockState(placedPos)` 是否真的变成目标方块（工作台/任意颜色潜影盒/末影箱）。
- 没变成 → 换一个放置格重试，最多 3 次；仍失败 → 中文报错并关闭模块，不再傻等 20 秒。
- `openContainer()` 改成每 4 tick 右键一次，避免高延迟下每 tick 发包把界面开了又关。
- 打开超时仍保留，但只在方块确实放好之后才计时。

### 6. 修镐只修时运镐

**现象**：残骸模式耐久低了进入修镐，可能一直挖石英修不好。

**根因**：`findLowDurabilityPickaxe()` 返回背包里第一把低耐久镐，可能是精准镐或备用镐；挖石英时手上是时运镐，被选中的那把永远吃不到经验修补。

**改法**：
- 修理目标只认**时运镐**；时运镐耐久正常就不进修镐流程。
- 修镐期间依赖彗星 AutoTool 把时运镐换到手上（矿石优先时运），不再手动锁工具。
- 加 60 秒超时：修不好就提示「时运镐未修复，继续挖矿」并回到挖矿，绝不无限挖石英。
- 石英块/石英的丢弃逻辑保留在下界修镐流程里，和钻石模式无关。

### 7. 安全点与深暗逃离

- `isSolid5x5x5()` 里把 `GrassBlock` 从危险方块名单去掉（草方块是正常支撑方块）；植物、流体、岩浆、岩浆块、火把、沙砾、可替换方块继续排除。
- `ESCAPING_DEEP_DARK` 加 30 秒超时：超时重算逃离点，连续 3 次失败报错关模块，不再永远卡在逃离态。

---

## 二、新功能：挖矿统计（HUD + 聊天）

### 统计内容

- 本局挖到的钻石数量（按钻石价值算：钻石 + 钻石块 × 9，只统计正增长，存盒造成的减少不计）
- 已合成钻石块数量
- 已存盒次数
- 本局时长
- 效率（颗/小时）
- 当前时运镐耐久（剩余/最大）

残骸模式把「钻石」换成「远古残骸」，不折算。

### HUD

- 右上角小面板，4 行纯文字，带阴影，不挡准星：
  ```
  FO 自动挖矿
  钻石 128 颗（合成 14 块）
  效率 57.6 颗/小时 · 2小时13分
  时运镐 1203/1561 · 存盒 3 次
  ```
- 设置项：「统计面板」开关（默认开）、「面板位置」四角可选（默认右上）。

### 聊天框

- 设置项：「挖矿统计」开关（默认开）、「汇报间隔」默认 10 分钟（1~60 可调）。
- 关闭模块、断线、每满一个汇报间隔，各输出一次：
  ```
  [FO 自动挖矿] 本局 2小时13分｜钻石 128 颗（14 块）｜效率 57.6 颗/小时｜存盒 3 次｜时运镐 1203/1561
  ```
- 关闭模块和断线时的汇报不受「汇报间隔」影响，一定发。

### 实现

- 新增 `utils/MiningStats.java`（纯逻辑：价值折算、效率、格式化，可单测）。
- 模块在 `onActivate` 记录起点与初始背包价值；每 20 tick 采样一次，正增长累加，负增长只重置基准。
- HUD 用 `Render2DEvent.drawContext.drawText(...)` 绘制，`TextRenderer` 取流星自带的。
- 存盒次数在 `storingItems` 完成时 +1，且只统计真正存入过目标物品的盒子。

---

## 三、不改的东西

- 模块显示名保持 `FO 自动挖矿`，现有设置项名称全部不改（改名会丢配置）。
- 23 态状态机主干不动，只在状态内部加校验/超时/统计。
- 不实现「无矿自动推进」：Baritone 的 `exploreForBlocks` 默认 true，没矿时自己会随机探索换地方，重复做反而打架。
- 不引入第三方库，不碰 `build.gradle.kts` 版本拼装。
- 不生成 `.bak` 备份。

---

## 四、版本与交付

- `mod-version = 7.4p1`，产物 `FO-7.4p1-1.21.11.jar`，tag `7.4p1`，Release 勾 Pre-release。
- 新增单测：
  - `MiningStatsTest`：价值折算、正负增长、效率与格式化；
  - `DiamondDropTest`：无空位时选最大钻石堆、丢完不影响钻石块取出；
  - `ToolChoiceTest`：矿石/木头/末影箱的评分选择（用纯函数包一层 `AutoTool.getScore`）。
- `./gradlew build` 0 failures / 0 errors。
- commit 拆分：
  1. `fix(自动挖矿): 工具走彗星AutoTool评分、放置校验、修镐锁定、安全点与深暗超时（7.4p1）`
  2. `feat(自动挖矿): 配方书合成与取产物保护（7.4p1）`
  3. `feat(自动挖矿): 挖矿统计HUD与聊天汇报（7.4p1）`
  4. `docs(releases): 记录 7.4p1`
- 推送 `jialebot6666/FO`，发 Release，交付 jar。

## 五、需要你实测的点

1. 背包满时合成：是否一次把钻石全合完、有没有再丢钻石。
2. 挖工作台/潜影盒：手上是不是斧头。
3. 故意站歪让工作台放不下：是否换格重试，而不是 20 秒后断线。
4. 残骸模式耐久压低：是否只修时运镐、60 秒内能回挖矿。
5. HUD 数字与实际背包是否对得上（存盒后不重复计数）。

---

## 六、附：Baritone 无矿推进与掉落物回收（已有，不开发）

`baritone/process/MineProcess.java` 的 `updateGoal()`：没有任何已知矿点时，只要 `exploreForBlocks=true`，就用 `GoalRunAway` 沿当前层随机探索，直到扫到新矿；`rescan()` 只有在 `exploreForBlocks=false` 时才会「No locations, cancelling」。

`droppedItemsScan()`：`mineScanDroppedItems=true` 时会把地上匹配过滤器的掉落物也当挖掘目标；`BlockOptionalMeta.getStackHashes()` 用的是方块掉落表（钻石矿 → 钻石），所以丢在地上的钻石能被重新捡回。

游戏内指令（Baritone 前缀默认 `#`）：

```
#set exploreForBlocks true
#set mineScanDroppedItems true
#set mineGoalUpdateInterval 5
#mine diamond_ore deepslate_diamond_ore
```

纯探索 / 强制隧道（手动测试用，不接进 FO）：

```
#explore
#explore 1000 1000
#tunnel
#tunnel 2 1 1000
```

`#tunnel` 不带参数是朝当前朝向挖一条隧道；带三个参数是「高 宽 深」的矩形隧道。

