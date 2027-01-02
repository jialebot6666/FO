# FO 投影打印机（8.11p1）设计稿

## 来源与范围

- 移植自 GGBOY 的 `me.ggboy.modules.player.Printer`（MC 1.21.4 / Yarn）。
- 只做“投影打印”本体：读 Litematica 当前投影 → 找身边缺失方块 → 按朝向自动放置。
- 默认值、范围、流程照 GGBOY 原样，不做 Miku/SlimefunHelper/Lotus 的替补方块、发包限速、失败冷却等扩展。
- 不搬 GGBOY 全局 AntiCheat 里与打印无关的内容（NoViaErr、长矛、自动挖速、防卡脚、假名等）。

## 故意保留的 GGBOY 行为

- 每 tick 循环条件照抄 `i3 <= i`（设 1 时最多成功 2 块，疑似作者有意加速，先保留不改）。
- 延迟逻辑照抄：`placeDelayTicks < delay` 自增，到点归零并执行（`delay=0` 每 tick 执行）。

## 已修复的 GGBOY bug

- **半砖缓存永不过期**：原版 `cache=true` 时半砖位置进 map 后永不移除、`cacheDelay` 未使用。
  现改为按 tick 计时，超过“缓存延迟”移出缓存重新检测（默认缓存关，不影响默认手感）。

## 依赖

- 运行期可选依赖：Litematica + MaLiLib（玩家装的原版投影模组）。
- 通过反射读取 `SchematicWorldHandler.getSchematicWorld()` 与 `DataManager.getRenderLayerRange().getLayerMax()`，
  不新增 Gradle 依赖、不把投影模组打进 FO；没装时开启模块提示并自动停用。
- 已核对 Litematica 1.21.11-0.26.18 / MaLiLib 1.21.11-0.27.22 的这两个接口存在。

## 设置（默认值照 GGBOY）

### 通用（默认组）

| 名称 | 默认 | 范围 | 对应 GGBOY |
|---|---|---|---|
| 放置模式 | 严格 | 严格 / 常规 | `placeMode=STRICT`（`LEGIT` 走射线检查） |
| 范围 | 4.0 | 1.0~6.0 | `range` |
| 延迟 | 0 | 0~10 | `delay` |
| 每 tick 放置方块数量 | 1 | 1~6 | `placeNums` |
| 只在脚下一层放 | 关 | 开关 | `onlyBottom` |
| 缓存 | 关 | 开关 | `cache` |
| 缓存延迟 | 1 | 1~10 | `cacheDelay` |

### 渲染

| 名称 | 默认 | 对应 GGBOY |
|---|---|---|
| 渲染 | 关 | `render` |
| 侧面颜色 / 线条颜色 | (130,202,255) | `ColorUtil.getLightBlue()` |

### 放置兼容（来自 GGBOY AntiCheat 中打印实际用到的项）

| 名称 | 默认 | 对应 GGBOY |
|---|---|---|
| 放置点 | 中心 | `placePoint=CENTER`（可选最近点） |
| 上点击点高度 | 0.5（0.5~0.9） | `upPoint` |
| 放置挥手 | 无 | `placeSwing=None` |
| 发包放置 | 关 | `packetPlace` |
| 强制满点击点 | 关；持续 0 tick（0~10） | `placeForceFullEnable=false`、`forceTime=0` |
| GrimV3 | 关 | `grimV3` |
| 潜行方式 | 包潜行 | `sneakPlace=Packet` |
| 下蹲 tick 数 | 1（0~20） | `sneakTick` |
| 放置时不打开窗口 | 开；5 秒（0~20） | `noPlaceScreenEnable=true`、`noOpenTime=5` |

## 流程

1. `onActivate`：清空缓存/列表/延迟计数；未检测到 Litematica 时提示并关闭模块。
2. `TickEvent.Post`：
   - 同步设置到放置工具 `PrinterPlacement`，推进潜行/强制满点击点状态。
   - `placeDelayTicks < delay` 则自增并跳过；否则归零继续。
   - 取 `SchematicWorldHandler.getSchematicWorld()`，为空直接返回（未加载投影）。
   - 扫描：以玩家眼睛为中心，范围 `range` 内球体搜索；条件照 GGBOY：
     投影方块非空气、和世界方块不同、`y <= 渲染层最大 Y`、投影方块有物品且背包有、
     世界位置可替换、可选只放脚下一层、放置模式过滤（严格=`getPlaceDirection` 几何可见；常规=`canPlaceBlockHere` 射线+实体检查）、缓存过滤。
   - 按到玩家距离升序；每 tick 按 GGBOY 的 `<=` 循环上限逐个放，成功数达到后停。
   - 半砖目标且开缓存时记录尝试 tick。
3. 放置 `PrinterActions`：
   - 背包找对应物品（容器槽号换算：快捷栏 0~8 → 36~44），`clickSlot SWAP` 切到当前选中槽。
   - 与 GGBOY `Printer` 完全相同的分支：箱子（单/双+左右）、按钮/拉杆（墙/地/顶）、
     墙上告示牌/火把/红石火把/旗帜、活板门（上下+放完打开）、漏斗、上下半砖、楼梯、
     合成器（双朝向）、FACING、HOPPER_FACING、HORIZONTAL_FACING（含 OPEN）、AXIS、
     兜底普通放置。
   - 放完（无论成败）SWAP 切回并发送关闭界面包。
4. `PrinterPlacement`：
   - 几何可见面（`PrinterLogic.visibleSides`）、支撑面查找、`getNearestPointOnFace`、上下/偏移点击点照 GGBOY。
   - 静默转头：`PlayerMoveC2SPacket.Full` 直接发包，先转点击点再转方块朝向，放完 `syncRotation` 发回真实朝向。
   - 交互：`packetPlace` 时用带序列号的 `PlayerInteractBlockC2SPacket`，否则 `interactionManager.interactBlock`；
     可交互方块（箱子/工作台/活板门等）未潜行时先发包潜行（`PlayerInputC2SPacket`）再交互、再松开；
     `grimV3` 时跨 tick 保持潜行状态（照 GGBOY PlayerTracker 的释放节拍）。
   - 放置挥手按 全部/客户端/服务端/无 执行；`forceFull` 开启后逐 tick 补发 Full 移动包。
5. `PacketEvent.Receive`：`放置时不打开窗口` 开启且在最近一次放置后的 `noOpenTime` 秒内，
   服务端打开容器类界面时取消并回关闭包（照 GGBOY PlayerTracker）。
6. `Render3DEvent`：开关打开时把本轮找到的待放位置画 线框+填充 方块框。
7. `onDeactivate`：清空全部状态。

## 代码结构

| 文件 | 职责 |
|---|---|
| `modules/FOPrinter.java` | 模块入口、设置、事件、缓存/延迟、渲染 |
| `printer/PrinterOptions.java` | 放置模式/放置点/挥手/潜行方式 枚举（中文显示） |
| `printer/PrinterLogic.java` | 纯逻辑：可见面、角度、朝向旋转、最近点、槽位换算、每 tick 数量判定 |
| `printer/PrinterCache.java` | 半砖缓存（带过期，可单测） |
| `printer/LitematicaBridge.java` | 反射读取 Litematica 投影世界与渲染层上限 |
| `printer/PrinterPlacement.java` | 放置几何、点击点、静默转头、潜行/挥手/发包/强制满点击点 |
| `printer/PrinterActions.java` | 背包切槽 + 各特殊方块朝向分支 |

## 测试

- `PrinterLogicTest`：可见面六向、角度公式、朝向旋转、最近点、槽位换算、每 tick 数量边界（锁定 GGBOY `<=` 行为：设 1 至少允许 2 次成功判定）。
- `PrinterCacheTest`：缓存延迟内跳过、到期移除重新检测、关闭缓存不使用、清空。
- 构建 `./gradlew build` 全绿；3c3u（Via 1.20.6）实机逐项验收朝向、速度、只放脚下一层、缓存过期、渲染、无 Litematica 不崩。
