# FO 下界岩采集 · 项目书 v2（重构版·定稿）

日期：2026-12-07
代码基线：7.5 功能线，分支 `feat/netherrack-7.5`
目标版本：`7.5p12`（测试版，验完再转正式版）
交接单：https://my.feishu.cn/docx/BTZXdRCt5o4iV5xCIQZcbD7gnMg

本版推翻 v1 的“固定点扫荡 + 普通/多镐 + 镐盒”架构，按你 2026-12-07 的最新口径全部重写。v1 和 p6 的代码只作参考，不再沿用。

## 一、结论

只保留一个模块 **FO 下界岩采集**，只保留一个挖掘开关 **核爆挖掘**：

- **开 = 核爆模式**：球范围找最近下界岩，照 SlimefunHelper 的间隔节流破坏，防服务器踢；没目标就捡下界岩掉落物或走向最近下界岩。
- **关 = 普通模式**：照 `AutoMining` 的残骸模式状态机写，只把目标从远古残骸换成下界岩；直接走 Baritone `mine(Blocks.NETHERRACK)`，不自己扫目标。
- **两个模式都不搞固定点**，不设 3×3 安全点，不按螺旋推进，不要求“清完一点再换下一点”。
- **作业 Y 不固定**：不设 40~100。普通模式用 Baritone 最低 Y=6、无上限，**启动不限 Y**；核爆模式按玩家脚下相对高度 -6~+6，只保留最低 Y=6 防挖穿基岩，**启动时脚所在方块必须严格 Y=6**，不满足直接提示并拒绝启动。
- **两个模式都是单镐**：不扫镐盒、不换镐、不做多镐 SWAP；时运镐剩余耐久低于 **200 点** 就自动挖石英修镐。
- **核爆模式修镐时暂停核爆**，修到满耐久再自动恢复；普通模式修镐时同样停挖，修好再挖。
- **两个模式背包满都走 `AutoMining` 残骸模式的同一条链**：找安全位置 → 清 3×3×3 → 放潜影盒 → 存下界岩 → 满盒换末影箱 → 挖盒 → 捡盒。
- **前端照 `AutoMining` 的布局写**：默认组 + 统计组；保留“镐子耐久阈值”，默认 200；钻石模式专用项、深暗之域、工作台合成、镐盒、多镐全部不要。
- **普通模式的岩浆避让交给 Baritone 原版**：不自己逐块扫；打开 `strictLiquidCheck`，把岩浆加进 `blocksToAvoid`，开 `avoidance`，靠 Baritone 原版的液体邻接检查和寻路避让。
- 不改 `AutoMining`，不改 `AutoMineSand`，不改钻石模式；只新增/重写 `FONetherrackCollector` 和它自己的纯逻辑。

## 二、和 v1 的区别

| 项目 | v1 / p6 旧实现 | v2 新实现 |
|---|---|---|
| 挖掘模式 | 固定点扫荡 + 普通/多镐两套镐模式 | 一个“核爆挖掘”开关：开=核爆，关=普通 |
| 固定点 | 方形螺旋、3×3 安全点、点清空再换点 | 完全取消固定点，玩家走到哪挖到哪 |
| Y 范围 | 固定 40~100 | 作业 Y 不固定，只保留最低 Y=6；核爆启动脚 Y 必须=6，普通启动不限 Y |
| 普通模式 | 低耐久停采或固定点挖 | 照 `AutoMining` 残骸状态机，Baritone 直接 `mine(NETHERRACK)` |
| 核爆模式 | 固定中心 + 40 tick 无目标进拾取 | 球范围 + 每 5 tick 最多破坏一个，防刷包 |
| 镐盒 | 扫 36 格潜影盒、SWAP 换镐、全低逐把修 | 全部删除，只修背包里的时运镐 |
| 修镐阈值 | 4% | 照 `AutoMining` 默认 200 点耐久，设置项可调 |
| 修镐 | 普通模式曾停采、核爆可能不管 | 两个模式都自动修；修镐时暂停挖掘 |
| 岩浆避让 | 自己逐块判定 | 普通模式交给 Baritone 原版；核爆模式保留自己的目标过滤 |
| 存盒 | 空格 ≤ 阈值提前存、点清空也存 | 主背包满且至少一整组才存；1 tick 批量只存满组 |
| 界面 | 核爆挖掘（Nuker）、镐子模式、存盒组 | 照 `AutoMining` 布局，开关只叫“核爆挖掘” |
| 废弃工具类 | `NetherrackPointLogic`、`PickaxeBoxLogic`、`PickaxeModeLogic`、`NetherrackStoreLogic` | 删除或不再使用 |

## 三、代码落点

| 文件 | 改动 |
|---|---|
| `modules/FONetherrackCollector.java` | 整体重写，不再在旧 2200 行上补 |
| `utils/NetherrackTargetLogic.java` | 保留并改造：最低 Y=6、200 点阈值、六面岩浆、1 格湖边缓冲、玩家脚/头/脚下一格保护、修镐超时边界 |
| `utils/NukerSphericalLogic.java` | 保留，继续生成球范围偏移表 |
| `utils/NukerMoveLogic.java` | 保留，语义从“找沙”改为“找下界岩” |
| `utils/NetherrackPointLogic.java` | 删除（固定点已取消） |
| `utils/PickaxeBoxLogic.java` | 删除（镐盒已取消） |
| `utils/PickaxeModeLogic.java` | 删除（普通/多镐已取消） |
| `utils/NetherrackStoreLogic.java` | 删除（改为主背包满且有整组才存） |
| `utils/StoreSlotLogic.java` | 从存沙泛化为 `findTargetSlot`，满组容量预留；保留 `findSandTargetSlot` 兼容 |
| `modules/AutoTrash.java` | 沿用已有 `enableForNetherrackLink` / `disableForNetherrackLink`，白名单补下界岩、石英、图腾、末影箱、所有镐、所有潜影盒、食物 |
| `pathing/IPathManager.java` | 新增 `setLavaAvoidance(boolean)` 和 `setFootProtection(boolean)` 默认方法 |
| `pathing/BaritonePathManager.java` | 实现 `setLavaAvoidance`：备份/设置/恢复 `strictLiquidCheck=true`、`blocksToAvoid` 追加 `Blocks.LAVA`、`avoidance=true`；实现 `setFootProtection`：备份/设置/恢复 `allowDownward=false`；普通模式每次恢复挖掘前重新检查写入；`mineScanDroppedItems` 沿用已有 |
| `AddonTemplate.java` | 已注册，不动 |
| `fo/gradle/libs.versions.toml` | `mod-version = "7.5p12"` |
| `src/test/java/com/fo/addon/` | 删旧固定点/镐盒/多镐测试，补新目标筛选、核爆启动 Y=6、满组门槛、1 tick 存盒、核爆暂停、满包存盒测试 |

## 四、Y 范围与目标

### 4.1 Y 不固定

- 不设 40~100，不设绝对上限。
- 普通模式：Baritone 的 `minYLevelWhileMining = 6`，防止挖穿基岩；没有 maxY。
- 核爆模式：以玩家脚下为基准，相对高度 `-6 ~ +6`；目标绝对 Y 不得低于 6。
- 修镐石英仍用临时 Y 10~117，这是修镐专用，不是作业 Y 范围。
- 安全点选择仍用 `AutoMining` 的 Y 下限：下界最低 Y=6。

### 4.2 普通模式目标

- 只认 `Blocks.NETHERRACK`。
- 直接调用 `PathManagers.get().mine(Blocks.NETHERRACK)`，和 `AutoMining` 残骸模式调用 `mine(ANCIENT_DEBRIS)` 的方式完全一致。
- 不自己扫最近方块、不自己逐块发包、不自己拉黑目标。
- 掉落物靠 `mineScanDroppedItems = true`，和 `AutoMining` 一样。
- 挖掘进程 idle 后，按 `AutoMining` 的 `shouldRestartMining`：距离上次重启 ≥100 tick 再重启 `mine`。

### 4.3 普通模式的岩浆避让

你说“男中音原版也会避让”，所以普通模式不自己写逐块过滤，改用 Baritone 原版能力。**普通模式启动时必须主动写入下面四个设置，不是只依赖 Baritone 默认值：**

| Baritone 设置 | 写入值 | 作用 |
|---|---|---|
| `strictLiquidCheck`（禁止破坏液体旁方块） | `true` | 不允许破坏液体旁边的方块，覆盖六面贴岩浆 |
| `blocksToAvoid` | 确保包含 `Blocks.LAVA`，保留用户原有项 | 寻路/目标选择时把岩浆周围当危险区，形成湖边 1 格缓冲 |
| `avoidance` | `true` | 打开 Baritone 的避让计算 |
| `allowDownward`（允许挖脚正下方） | `false` | 禁止 Baritone 挖站立地面；Y 下限挡不住 Y=6 的脚底那一格 |

写入规则：

- 普通模式每次启动作业、切换到普通模式、修镐/存盒结束恢复挖掘前，都检查并重新写入这四项，防止被其他模块或用户改回去。
- 写入前先备份原值，模块关闭或切回核爆模式时恢复原值，不污染用户自己的 Baritone 设置。
- `strictLiquidCheck` 必须显式写 `true`；不能写成“默认就是 true”，因为 Baritone 默认是 `false`。
- `blocksToAvoid` 用“添加”而不是“覆盖”：保留用户原有的避让方块，只把 `Blocks.LAVA` 补进去。
- `allowDownward` 只在普通模式/修镐（Baritone 真正挖方块）时写 `false`；核爆模式自己过滤脚底，不依赖它。
- 不再自己扫合法下界岩，不再自己逐块判断；普通模式的“六面岩浆 + 湖边 1 格”完全交给 Baritone。

如果实机发现 Baritone 的 1 格缓冲不够，再单独加模块过滤；本版先按你说的“原版也会避让”做。

## 五、核爆模式（开关开）

照 `AutoMineSand.nukerTick` 的挖法，只换目标：

- 球范围偏移表用 `NukerSphericalLogic.offsets(4)`，中心直接取玩家脚所在方块 `player.getBlockPos()`，避免台阶/地毯上 `getSteppingPos()+1` 的语义歧义。
- 相对高度默认 `-6 ~ +6`；目标绝对 Y 不得低于 6。
- 只认 `Blocks.NETHERRACK`；远古残骸、基岩、石英矿不碰。
- 目标必须同时满足：
  - 六个面任意一面不是岩浆；
  - 目标周围 1 格内没有岩浆（湖边缓冲 1 格）；
  - 不在玩家脚底、头顶、脚下一格（站立地面）三个身体格；Y=6 的下界岩地面也必须保护；
  - 在客户端交互距离内。
- 每 tick 按“核爆间隔”节流（默认 5 tick，照 SlimefunHelper MineBot）；到点才找最近合法目标并 `updateBlockBreakingProgress` 发包。
- 瞬时破坏一次只挖一个，下一次至少等间隔；非瞬时方块只发一次开始挖掘，挖成空气后再计间隔。
- 默认不转头；照 AutoMineSand 保留 `BlockBreakingCooldownEvent` 清零，否则客户端破坏冷却会在“隔 5 tick 才调用一次”时卡住；真正的发包频率由“核爆间隔”控制。
- 范围里没有合法目标时：
  1. 搜索半径内（默认 32 格）有下界岩掉落物 → `pickupItems(stack -> stack.getItem() == Items.NETHERRACK)`；
  2. 没有掉落物但有合法下界岩 → `moveTo(最近下界岩, false)`；
  3. 都没有 → 等，不原地乱发包。
- 大范围找“最近下界岩”每 10 tick 扫一次，避免每 tick 扫 65³ 个方块卡客户端。
- 核爆模式不设固定中心、不设固定点、不要求清完一片再走；玩家走到哪，球范围就跟到哪。

## 六、普通模式（开关关）

完全照 `AutoMining` 残骸模式的骨架：

- 沿用残骸模式的状态机、20 tick 检查镐耐久、修镐流程、满包找安全位置、放盒/存盒/换盒/挖盒/捡盒。
- 只把目标物品从 `ANCIENT_DEBRIS` 换成 `NETHERRACK`。
- 不搞固定点；Baritone 自己找最近的下界岩并挖。
- 普通模式不做运行中 Y 锁；如果玩家在 Y5，Baritone 仍可能在 Y5 挖通道去接近 Y6 以上的目标，这是 Baritone 的寻路隧道，不是目标过滤失效。
- 不扫镐盒、不换镐、不做多镐 SWAP；只用背包里的时运镐。
- 背包满才进存盒链，不设“空格 ≤ 6 提前存”。
- 岩浆避让走第四节 4.3 的 Baritone 原版设置，不自己写目标扫描。

状态机的节奏、修镐、存盒、异常处理都照 `AutoMining` 残骸模式，不另起一套。

## 七、共用状态机

| 状态 | 行为 | 核爆 |
|---|---|---|
| `MINING` | 核爆模式走 `nukerTick`；普通模式走 Baritone `mine(NETHERRACK)` | 开/停按模式 |
| `REPAIRING_PICKAXE` | 停挖，确保时运镐在手上，Y 10~117 挖石英，修到 `damage==0` | 暂停 |
| `INVENTORY_FULL` | 主背包 9~35 格全满，找安全位置 | 停 |
| `FINDING_SAFE_SPOT` | 5×5×5 全安全实体，否则 32 格球壳找 | 停 |
| `PATHING_TO_SAFE_SPOT` | 走到安全点，600 tick 超时重找 | 停 |
| `CLEARING_AREA` | 清安全点 3×3×3 空间 | 停 |
| `PLACING_SHULKER` | 放潜影盒；有满盒先走末影箱换盒 | 停 |
| `STORING_ITEMS` | 1 tick 批量把满组下界岩 QUICK_MOVE 进盒；零头不动 | 停 |
| `STORING_IN_ENDER_CHEST` | 满盒换空盒 | 停 |
| `MINING_SHULKER` | 挖掉已装满的潜影盒 | 停 |
| `MINING_ENDER_CHEST` | 挖掉末影箱 | 停 |
| `PLACING_ENDER_CHEST` | 放末影箱 | 停 |
| `PICKING_UP_ITEM` | 捡潜影盒/末影箱 | 停 |
| `WAITING` | 等待 N tick 回上一状态 | 停 |
| `PLACE_ROTATE_WAIT`、`PLACE_SNAPBACK_WAIT` | 放置前后旋转/回弹等待 | 停 |
| `OPEN_ROTATE_WAIT`、`OPEN_SNAPBACK_WAIT` | 开容器前后旋转/回弹等待 | 停 |

删除 `PLACING_CRAFTING_TABLE`、`CRAFTING`、`MINING_CRAFTING_TABLE`、`ESCAPING_DEEP_DARK` 这些钻石/主世界专用状态。

统一门控 `canNuker()`：

```
state == MINING
&& 核爆挖掘 == true
&& 当前没有打开界面
&& 不在修镐/存盒/换盒/清理/放置/拾取
```

任何一条不满足，立即停止发核爆包；核爆关闭后 Meteor 破坏冷却恢复原样。

## 八、修镐

### 8.1 触发

- 只修时运镐（`FORTUNE > 0` 的镐），不修精准采集镐、不修普通备用镐。
- 触发阈值照 `AutoMining`：**镐子耐久阈值默认 200 点**，即 `maxDamage - damage < 200` 触发。
- 设置项“镐子耐久阈值”默认 200，最小 50，滑条 50~500，和 `AutoMining` 一致；两个模式都生效。
- 每 20 tick 扫一次背包 0~35 格。
- 触发后停 Baritone、停核爆、停普通挖掘，进 `REPAIRING_PICKAXE`。

### 8.2 修镐过程

- 把时运镐切到当前热键槽，保证经验修补落在它身上。
- Baritone 挖 `NETHER_QUARTZ_ORE`，Y 范围 10~117。
- 每 tick 静默 2×2 合成石英块并主动丢弃，防止石英占满背包。
- 修到 `damage == 0` 才算修好。
- 进入修镐状态后**立即**启动石英挖掘，不再等 100 tick。
- 60 秒还修不好：照 `AutoMining` 残骸模式，提示后结束本轮修镐、继续挖矿，**不关闭模块**；60 秒只是防无限挖石英的兜底，不是“修不好就停模块”。
- 修镐期间 `核爆挖掘` 开关状态保持原样，但核爆发包暂停；修好后自动恢复，不需要你手动关再开。

### 8.3 修完回位

- Y 不再要求回 40~100；修完直接恢复挖掘。
- 如果玩家 Y 低于 6，先回到 Y≥6 再恢复；普通模式由 Baritone 自己寻路，核爆模式直接恢复球范围。
- 修镐时如果玩家在岩浆湖边，恢复后核爆目标过滤和普通模式 Baritone 避让仍然生效。

## 九、满包存盒

只在一个条件触发：**主背包 9~35 格全部非空，且至少有一整组（64 个）下界岩**。少于一组不存，避免零头占盒。

流程完全照 `AutoMining` 残骸模式：

1. `INVENTORY_FULL`：找安全位置。
2. 安全位置要求 5×5×5 全是安全实体；没有就在玩家周围 32 格球壳找。
3. 找到后距离小于 2 格就地清，否则走过去；600 tick 走不到重找。
4. `CLEARING_AREA`：挖出 3×3×3 空间。
5. `PLACING_SHULKER`：放潜影盒；背包里有装下界岩的满盒，先走末影箱换空盒。
6. `STORING_ITEMS`：只把**满组**下界岩快速移入盒，其他物品和零头不动；所有满组在同一个 tick 内批量 `QUICK_MOVE`，然后等 2 tick 服务端回写（照 FO 自动搬运的 1 tick 批量）。
7. 盒子满 → 放末影箱/换空盒；没有空盒 → 提示停止，已放的盒先收回。
8. 挖掉装满的盒，捡起来，回 `MINING`。

安全点也要过岩浆判定：5×5×5 内有岩浆/水/流体/岩浆块，直接判不合格；安全点周围 1 格内有岩浆也不选。

## 十、前端界面

照 `AutoMining` 的“默认组 + 统计组”布局，钻石模式专用项全部不要。

### 默认组

| 设置 | 类型 | 默认 | 说明 |
|---|---|---|---|
| 核爆挖掘 | 开关 | 开 | 开=球范围核爆，启动要求Y6；关=Baritone逐块挖，启动不限Y |
| 核爆间隔 | 整数 | 5 tick | 两次核爆破坏最小间隔；调低更快但可能被踢 |
| 自动扔垃圾 | 开关 | 开 | 联动 AutoTrash，保住下界岩/石英/镐/潜影盒/末影箱/食物/图腾 |
| 联动杀戮光环 | 开关 | 开 | 开模块同步开 FO 杀戮光环，关模块同步关 |
| 怪物避让 | 开关 | 开 | 设置 Baritone 怪物避让 |
| 方块避让 | 开关 | 开 | 设置 Baritone 避让刷怪笼等 |
| 镐子耐久阈值 | 整数 | 200 | 时运镐剩余耐久低于该值自动修；两个模式都生效 |
| 放置旋转 | 开关 | 开 | 放盒/开盒前转头对准，防服务器视线回溯 |
| 调试输出 | 开关 | 关 | 聊天栏输出详细状态 |

### 统计组

| 设置 | 类型 | 默认 | 说明 |
|---|---|---|---|
| 挖矿统计 | 开关 | 开 | 统计本局下界岩数量、存盒次数、效率 |
| 统计面板 | 开关 | 开 | 游戏画面角落显示统计 |
| 面板位置 | 枚举 | 右上 | 左上/右上/左下/右下 |
| 汇报间隔 | 整数 | 10 分钟 | 0=不定时汇报 |

不出现的设置：

- 挖矿模式（钻石/残骸）
- 残骸Y范围限制
- 深暗之域避让
- 合成等待延时（没有钻石合成）
- 自动存盒、存盒空槽阈值（满包才存）
- 镐子模式、多镐、镐盒相关任何项
- 核爆范围、核爆纵向下限/上限、核爆自动转头（固定默认，不暴露）
- 任何英文开关名

## 十一、启动检查与异常

启动只查：

1. 玩家在下界；不在下界提示“仅限下界使用”并关闭。
2. **核爆模式**：玩家脚所在方块 Y 必须严格等于 6；Y 不等于 6 提示“核爆只允许在Y=6启动”并关闭。普通模式不做启动 Y 检查，任意 Y 都能直接调用 `mine`。
3. Baritone 可用。
4. 背包里至少有一把时运镐。
5. 自动存盒需要至少一个空潜影盒或末影箱；没有就提示，不开模块。

不再查：

- 精准采集镐
- 工作台
- 镐盒
- 经验修补附魔
- 多把备用镐

异常处理：

| 情况 | 处理 |
|---|---|
| 没有时运镐 | 提示并关闭 |
| 没有空潜影盒/末影箱 | 提示并关闭 |
| 修镐 60 秒没修好 | 照残骸模式：提示后结束本轮修镐、继续挖矿，不关闭模块 |
| 找不到安全位置 | 提示并关闭 |
| 末影箱满且无空盒 | 先收回已放的盒，再提示关闭 |
| 捡盒超时 | 提示“潜影盒掉落未捡起，请手动拾取”，关闭 |
| 界面卡住 20 秒 | 尝试关界面，仍卡则提示关闭 |
| 普通模式 Baritone 找不到路 | 按 Baritone 原版处理；模块按 `shouldRestartMining` 100 tick 后重启 `mine` |
| 核爆连续 100 tick 无合法目标且附近有岩浆 | 朝远离岩浆方向走 8 格再找 |

统一原则：**先收盒、再停止、绝不丢镐；错误提示不带坐标。**

## 十二、验收对照

| 你的要求 | 本方案 |
|---|---|
| 两个模式都不固定 | 核爆球范围跟随玩家；普通模式 Baritone 自己找目标；无固定点、无螺旋、无 3×3 安全点 |
| 完全不搞固定点 | 删除 `NetherrackPointLogic` 和所有点有效性/点间距逻辑 |
| Y 不固定 | 不设 40~100；普通模式最低 Y=6、无上限且启动不限 Y；核爆相对 -6~+6、最低 Y=6、启动脚 Y 必须=6 |
| 普通模式照 AutoMining 残骸一模一样，目标换下界岩 | 复用残骸状态机、修镐、满包存盒；直接 `mine(NETHERRACK)` |
| 普通模式不要镐盒/多镐 | 删除 `PickaxeBoxLogic`、`PickaxeModeLogic`，只修时运镐 |
| 修镐阈值 200 点 | 设置项“镐子耐久阈值”默认 200，两个模式都生效 |
| 核爆也自动修镐，修镐时关闭，修好再启动 | 修镐进 `REPAIRING_PICKAXE`，核爆发包暂停；`damage==0` 后恢复 |
| 六面贴岩浆跳过 | 普通模式靠 Baritone `strictLiquidCheck`；核爆模式自己六面判定 |
| 整片岩浆湖边不挖，缓冲 1 格 | 普通模式 `blocksToAvoid` 加岩浆 + `avoidance`；核爆模式目标 1 格内岩浆跳过 |
| 前端照 AutoMining，钻石专用项不要 | 默认组+统计组；删挖矿模式、残骸Y、深暗、工作台、钻石合成 |
| 开关中文“核爆挖掘”，不带英文 | 设置名精确为“核爆挖掘” |
| 背包满跟残骸一样找安全位置储存 | `INVENTORY_FULL` 到 `PICKING_UP_ITEM` 整条链照搬 |

## 十三、测试

纯逻辑测试：

- `NetherrackTargetLogicTest`：Y=6 通过、Y=5 拒绝；只有下界岩通过；六面岩浆拒绝；1 格湖边缓冲拒绝；脚/头/脚下一格三个身体格都拒绝；核爆启动 Y 必须等于 6；少于一组不算满组；200 点耐久边界；修镐 1200/1201 tick 超时边界。
- `NukerSphericalLogicTest`：球范围数量、距离排序不变。
- `NukerMoveLogicTest`：有掉落物优先捡、没掉落物走最近目标、寻路中等待。
- `AutoMiningLogicTest`：背包满判定、200 点阈值、石英合成、存盒等共用纯逻辑。

`BaritoneSettingsTest` 这类需要真实 Baritone 运行时的反射测试未纳入单测；`setLavaAvoidance` / `setFootProtection` 的字段名已用 `javap` 核对，实机仍需验证。

构建：

```bash
JAVA_HOME=/home/user/jdks/jdk-21.0.12.1+1 \
  ./gradlew build -Dorg.gradle.java.home=/home/user/jdks/jdk-21.0.12.1+1
```

要求 0 failures / 0 errors；产物 `FO-7.5p12-1.21.11.jar`。

## 十四、交付

- 版本 `7.5p12`，测试版；只有你明确说“定稿/转正”才去掉 `p12`。
- 代码提交到 `feat/netherrack-7.5` 分支，推送 `jialebot6666/FO`。
- jar 不进仓库，构建后直接交付。
- 因为设置项大改，升级后要**重置一次“FO 下界岩采集”的模块设置**，否则 Meteor 会读到旧配置。
- 实测重点：核爆开关、Y=6 脚底保护、湖边 1 格缓冲、修镐暂停/恢复、满包找安全点、普通模式 Baritone 避让、核爆捡掉落物。

## 十五、已定口径

这次不再留待确认项，按以下执行：

1. **Y 不固定**：不设 40~100；普通模式最低 Y=6、无上限，**启动不限 Y**；核爆相对 -6~+6、最低 Y=6，**启动时脚 Y 必须严格等于 6**，否则提示并拒绝启动。
2. **修镐阈值**：照 `AutoMining` 默认 200 点耐久，设置项可调。
3. **普通模式不自己扫目标**：直接 Baritone `mine(NETHERRACK)`；普通模式启动、切回普通模式、修镐/存盒后恢复挖掘前，**主动写入** `strictLiquidCheck=true`、`blocksToAvoid` 追加岩浆、`avoidance=true`、`allowDownward=false`；关闭或切回核爆时恢复原值。
4. **湖边缓冲 1 格**。
5. **核爆修镐**：内部暂停核爆，开关仍显示开，修好自动恢复；不是真把开关关掉再打开。修镐超过 60 秒照残骸模式回采，不关闭模块。
6. **脚底保护**：核爆过滤玩家脚、头、脚下一格；普通模式用 Baritone `allowDownward=false` 禁止挖脚正下方。
7. **存盒门槛**：主背包满且至少一整组下界岩才存；少于一组不存。
8. **1 tick 存放**：所有满组下界岩在同一个 tick 内批量 `QUICK_MOVE`，再等 2 tick 服务端回写。
9. **核爆防踢**：照 AutoMineSand 保留 `BlockBreakingCooldownEvent` 客户端冷却清零，否则“隔 5 tick 才调用一次”会把 `blockBreakingCooldown` 卡住，核爆挖不动；实际破坏频率由“核爆间隔”控制，默认 5 tick 一次，不再一 tick 连发 30 次。间隔最低 1 tick。

实施状态：代码已按本口径重写，p12 构建后再推 GitHub。
