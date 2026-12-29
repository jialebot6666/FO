# FO 迪克堵高速（8.9p1）设计稿

## 来源与目标

- 来源：miku addon 的「高速堵路者」用的是固定截面（在身后按坐标对齐路宽放墙）。
- 本模块把「墙」换成玩家给的固定图案（截图）：**一根从上方方块挂下来的柱子 + 底下的两颗蛋**。
- 要求：自动找**可放置的位置**；可放位置多就**随机**挑（直到附近放不下完整的为止），少了就**就近**放；
  **支持从上方方块的底面辅助放置**（挂在基岩顶 / 上方方块下面，一路往下垒）。
- **方向同 miku 高速堵路者**：只放**身后**，不会放到自己前面（见下）。
- 模块名：**FO 迪克堵高速**（用户口径「功能名为迪克堵高速」；按仓库规范加 FO 前缀）。

## 图案几何（`utils/DickHighwayLogic`）

以最顶上那块为锚点 T（挂在 T.up() 那个方块的底面；柱高 H = 2 时就是下面这样）：

```
  T                 ← 最顶上那块（点上方方块的底面放出来；即「辅助方块」）
  T-1               ← 柱子最底下一格
 蛋  .  蛋           ← 柱子最底下一格的下方一层：x=±1（X 宽轴）或 z=±1（Z 宽轴），中间空 1 格
```

- `柱高`（默认 **2**，1..10）含最顶上这块；两颗蛋在柱子最底下一格的下一层，整幅图案 = 柱高 + 2 格。
- 没有「宽度方向」设置：宽度轴跟行进方向走（见下，与 miku 的路宽轴一致）。
- **蛋中间空档** `gapCell` = 蛋层中心那一格（不许被新图案占，见「找候选」）。

建造顺序（`buildOrder`）：
1. T → T.down(1) → … → T.down(柱高-1)：**从上方往下**，每块点它上方邻格的底面（DOWN 面）。
2. 两颗蛋：在柱子下方那一层，点它们脚下地板的顶面（或任意可用支撑面）。

## 方向（同 miku 的 updateCurrentDirection / isInCorrectDirection）

每 tick 看玩家坐标的 `|x| vs |z|`：大的那条轴就是高速路轴；坐标符号决定朝哪边跑：

| 方向 | 条件 | 只放哪里（身后） | 图案宽度轴 |
|---|---|---|---|
| 0 = X+ | \|x\| > \|z\| 且 x > 0 | `pos.x < 玩家方块.x` | 沿 Z（蛋在南北两侧） |
| 2 = X− | \|x\| > \|z\| 且 x ≤ 0 | `pos.x > 玩家方块.x` | 沿 Z |
| 1 = Z+ | \|z\| ≥ \|x\| 且 z > 0 | `pos.z < 玩家方块.z` | 沿 X（蛋在东西两侧） |
| 3 = Z− | \|z\| ≥ \|x\| 且 z ≤ 0 | `pos.z > 玩家方块.z` | 沿 X |

（`DickHighwayLogic.directionFor / isBehind / widthAlongX`，单测覆盖。）
所以候选锚点 T 必须在玩家**身后**——不会放到自己前面。

- **移动中**：改按这一 tick 的**实际位移**判断方向（`DickHighwayLogic.directionForMovement(dx, dz)`）：位移大的轴定轴、位移符号定正负。
  上表是「用坐标符号猜行进方向」（miku 做法），只适合一直往远离原点的方向跑；往回跑 / 斜着跑时符号猜出来的「身后」其实是脚前，
  方块会放到玩家行进路线上 → 卡脚。移动中用实际位移，身后才是真的身后。

## 找候选（`FODickHighway.findCandidates`）

- 以玩家 `getBlockPos()` 为中心、`搜索半径`（默认 10）的立方内枚举锚点 T。
- 条件：
  1. **在身后**（isBehind；上面那张表）；
  2. `T` 是空气/可替换格；`T.up()` 是实心方块（基岩顶等）——**上方必须有东西可挂**；
  3. `T.up()` 的底面（DOWN 面）在**放置距离**内且面朝玩家（`放置距离` 默认 4.5；实际生效 = min(设置值, `BlockClicker.interactionRange()`)）；
  4. 完整图案（柱高+2 格）可替换、且不与玩家碰撞箱相交（移动中还会并上这一 tick 的位移：玩家马上会走到的范围也不许放）；
  5. 按建造顺序模拟每格 `findFace` 都能找到支撑面（邻格实心：世界里的或本图案已放的；六面都找，顺序 UP→DOWN→水平）；
- **保护老迪克的空档**：搭好后记录它的「蛋中间空档」格（蛋层中心，`DickHighwayLogic.gapCell`）；之后所有新候选的**任何一格**（柱子 / 两颗蛋）都不允许落在这些受保护格里——防止新放置把老迪克中间那 1 格空档填掉。（8 tick 验证通过后才记入受保护；开/关模块清空。）
- 排序：按锚点到眼睛距离升序。
- 选择：`DickHighwayLogic.pickIndex(count, 随机阈值, random, moving)`
  - 站立：候选数 >= 随机阈值（默认 5）→ 随机挑一个；候选少 → 取最近的（「哪里可以放就放哪里」）；
  - **移动中**：总取最近的（下标 0，即身后最近的可放位置）。
- 失败锚点冷却：站立 60 tick；移动中不拉黑（跑动时够不到/被挡很正常），只等 3 tick 重扫。
- 放完一个后：8 tick 后再扫；候选空 → 等 20 tick 后再扫（玩家移动后自然有新区域）。

## 每 tick 流程

```
onTick(TickEvent.Pre):
  placedThisTick.clear()
  移动检测：相对上一 tick 位移 > 0.03 格 → movingThisTick=true（lastPlayerPos 记上一 tick 位置）
  if 放置延迟 未到 → return
  if onlyNether && 不在 World.NETHER → return
  checkVerification()          // 上一次图案 8 tick 后验证是否真的放成功
  if 没方块: (无方块停止?) info + toggle(); return
  if plan 为空 && !pickPlan() → return
  permit = movingThisTick ? max(plan.size(), 每tick最大放置) : 每tick最大放置   // 移动时一口气把当前图案放完
  if 当前容器不是玩家自己的背包（currentScreenHandler != playerScreenHandler）或光标有东西: ghostRestore(); return
  while 本 tick 已放 < permit:
      if planIndex >= plan.size(): finishPlan(); if !pickPlan() break
      target = plan[planIndex]
      if target 已不是可替换: abortPlan(); break
      face = findFace(target, plan[0..planIndex) 已放集合)
      if face == null: abortPlan(); break
      ghostAcquire(item)              // miku 同款鬼手：SWAP 容器点击把方块换进当前选中的快捷栏槽
      InteractionUtils.interactBlockSafely(face.neighbor, face.side)
      placedThisTick.add(target); planIndex++; placed++; totalPlaced++
  finally: ghostRestore()                // SWAP 回原槽 + CloseHandledScreen 同步
```

- `InteractionUtils.interactBlockSafely(neighbor, side)`：记录视角 → 转头到该面面中心 → 发
  `PlayerMoveC2SPacket.LookAndOnGround` → `interactionBlock` → 恢复原视角（FO 现有实现）。
- 图案放完（`finishPlan`）：记录 `verifyingCells`/`verifyingGap`，等 8 tick 后检查所有格是否真的变成实心：
  - 成功 → `patternsDone++`，并把空档记入 `protectedGaps`；
  - 失败 → 该锚点进坏锚点冷却 + 提示「没搭完整…换位置再来」。
- `abortPlan`：中途失败 → 锚点冷却 200 tick、`scanBlockedUntil = ticks + 10`。
- 无候选：`info("附近没有能完整放下的位置了…")` 只提示一次；`idleAnnounced` 复位后再次提示。
- 无方块且开启「无方块停止」→ info + `toggle()`（同 miku）。

## 移动放置

- 每 tick 记录 `mc.player.getSyncedPos()`，相对上一 tick 位移 > 0.03 格 → `movingThisTick`。
- 移动中：`DickHighwayLogic.permitPerTick` 让本 tick 可放数量 = 当前图案全部（至少整个图案）→ 一个图案在**同一个 tick** 里放完，
  不会因为跑动两三 tick 后超出 4.5 放置距离而中途失败；候选也总选最近的（`pickIndex(..., moving=true)` → 0）。
- 放完仍照常 8 tick 后验证；之后继续按当前玩家位置找下一个位置（边跑边在身后留下迪克）。
- 移动中方向按**实际位移**判定（`directionForMovement`），不是坐标符号；候选的玩家碰撞箱还会并上这一 tick 的位移（swept box）——
  避免把方块放到玩家马上会走到的格子里（卡脚）。
- 站立时行为不变：方向仍按坐标符号（同 miku），`每tick最大放置`（默认 2）限速，候选多随机 / 少就近。
- 局限：极快移动（鞘翅飞行每秒十几格）时，一个 tick 内走完也可能够不到/验证失败 → 移动中失败不拉黑，等 3 tick 重扫。

## 鬼手（方块切换，miku 同款）

- 不再用 Meteor 的 `InvUtils.swap` 改选中快捷栏槽 / `move().toHotbar()` 搬槽，改成 miku「高速堵路者」同款 SWAP 容器点击：
  - 找方块所在的容器槽 id：背包 0..8（快捷栏）→ 36..44，其余原样（`DickHighwayLogic.menuSlotForInventoryIndex`，同 `BagUtil.findItemInventorySlotGrim`）；
  - `interactionManager.clickSlot(containerMenu.syncId, menuSlot, 当前选中的快捷栏槽, SlotActionType.SWAP, player)`
    把方块 **SWAP 进当前选中的快捷栏槽**（不改选中槽、不搬动方块原槽）；主手已经是该方块就不换；
  - 放完 `ghostRestore()`：同样再 SWAP 一次换回原槽，并发 `CloseHandledScreenC2SPacket(syncId)`（= miku 的 `BagUtil.sync`）；
  - 只有当前容器是玩家自己的背包（没开界面，或开着的就是背包界面且光标为空）才会动手——
    开背包界面时鬼手照样能切换；开着箱子等其它容器界面时先 `ghostRestore()` 再 return（否则 SWAP 会点到容器槽里）。
  - 停用 / 异常 `finally` 时都会先 `ghostRestore()`。

## 设置项

| 组 | 名字 | 默认 | 说明 |
|---|---|---|---|
| 常规 | 方块类型 | 黑曜石 | 搭迪克用的方块（BlockSetting） |
| 常规 | 柱高 | 2 | 柱子格数（含顶块，1..10） |
| 常规 | 搜索半径 | 10 | 玩家周围找位半径（2..20） |
| 常规 | 放置距离 | 4.5 | 点面放置的最远距离（2..6，实际不超过 interactionRange） |
| 常规 | 每tick最大放置 | 2 | 1..5；站立时限速，移动时一口气放完当前图案 |
| 常规 | 放置延迟 | 0 | 0..20 tick |
| 常规 | 随机阈值 | 5 | 候选 >= 阈值随机，否则就近 |
| 常规 | 仅下界 | 关 | 只在下界生效 |
| 常规 | 无方块停止 | 开 | 无方块自动关 |
| 渲染 | 显示渲染 / 渲染模式 / 侧边颜色 / 线条颜色 | 开 / Both / 紫 | 本 tick 放下的格子预览（同 miku） |

## 边界 / 限制

- 「上方辅助放置」= 只能挂在**上方有实心方块、且其底面在交互距离内**的位置。若上方太远
  （例如站在 y=120 平地上、基岩顶在 y=127：眼到顶 ~5.4 格 > 4.5）→ 找不到候选（需搭高/跳起或调小柱高）。
  柱高默认 2 = 总高 3 层（柱 2 + 蛋 1 层）：站地面时眼到基岩底面更近，容易够得着。
- 只放**身后**（同 miku）：如果你朝原点跑、或不在高速轴线上（|x|≈|z| 的斜向），方向判定会按 miku 的规则走，可能不合预期。
- 没有一键补给 / 自动走路联动（FO 没有 ShulkerBoxItemFetcher / AutoWalk 模块）；无方块会按设置停止。
- 只做面朝向 + 距离检查，不做视线 raycast；被别的方块挡住时服务器可能拒收 → 8 tick 验证失败后换位置。
- 随机使用未固定种子的 `java.util.Random`。
- 图案不是“堵死整条路”的大墙：按截图是 1 宽柱子 + 2 颗蛋（宽 3 格）；多放几个 / 随机摆满附近后自然挡路。

## 测试

`src/test/java/com/fo/addon/DickHighwayLogicTest.java`（14 个用例）：
- 柱高 4 X 轴宽 / Z 轴宽的建造顺序与蛋位置；
- 柱高 1；各柱高（1..10）不重复、柱子在中心轴、蛋在 `ballRow` 层、左右各一格；
- 蛋中间空档 `gapCell` = 蛋层中心、不在图案格里、蛋层只有左右两颗；
- `chooseIndex`：无候选 -1；少于阈值取 0；>= 阈值随机且不越界；
- 方向判定（miku 同款）：`directionFor` / `isBehind`（只放身后）/ `widthAlongX`；
- 默认值常量：柱高 2、搜索半径 10、放置距离 4.5；
- 移动中：`permitPerTick`（一口气放完当前图案）、`pickIndex(..., moving=true)`（总选最近候选）、
  `directionForMovement`（按实际位移定「身后」，往回跑也成立）；
- 鬼手菜单槽映射：`menuSlotForInventoryIndex`（快捷栏 0..8 → 36..44，其余原样）。

## 改动文件

- `src/main/java/com/fo/addon/modules/FODickHighway.java`（新）
- `src/main/java/com/fo/addon/utils/DickHighwayLogic.java`（新）
- `src/test/java/com/fo/addon/DickHighwayLogicTest.java`（新）
- `src/main/java/com/fo/addon/AddonTemplate.java`（注册）
- `gradle/libs.versions.toml`（8.9p1）、`AGENTS.md`、`CHANGELOG.md`、`docs/ARCHITECTURE.md`、`docs/design/README.md`
