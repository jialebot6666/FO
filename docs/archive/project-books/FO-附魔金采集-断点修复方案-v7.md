# FO 附魔金采集 · 断点修复方案 v7

日期：2026-12-04　基线：8.0p8　目标版本：8.0p9（测试版，验完再转正）

## 一句话

把 v6 项目书里写了、代码里却没接线的 3 个开关接上，让背包塞满时能自己升井存盒再回来，再补上单箱 8 分钟超时。不改状态机骨架，不改任何现有设置名。

## 一、现状核查（逐条已对代码确认）

| 项 | 现状 | 位置 |
|---|---|---|
| 背包空格 ≤3 存盒 | 没有。只判 36 格全满，且全满时在井底直接暂停 | `isInventoryFull` L3220、`lootOneApple` L1605 |
| 背包满自动返航 | 设置项存在，模块内零引用，是死开关 | `returnWhenFullSetting` L601 |
| 落点重选次数 | 设置项存在，模块内零引用，是死开关 | `landingRetriesSetting` L427 |
| 连续 3 次落点偏拉黑 | `landingFailures` 只在 3 处清零，从未累加 | L226 / L663 / L1014 |
| 单箱 8 分钟 | 没有。只有单程飞行 5 分钟 | `onCruise` L1081 |
| 开箱满包 | 直接 `pause("背包已满，无法继续取附魔金")`，人困井底 | L1605 |

## 二、改法

### 1. 背包空格阈值（新增设置）

- 新增纯逻辑 `ancient/core/PackSpaceLogic`：`shouldPack(emptySlots, threshold)`，阈值 ≤0 视为关闭。
- 模块内新增 `countEmptySlots()`：扫背包 0~35 共 36 格。
- `resupplyNeed()` 增加空格参数：`pack = 苹果达门槛 || 空格 ≤ 阈值`。
- 新设置：**存盒 →「存盒空格阈值」**，默认 3，范围 0~12，0 表示只看苹果数。

### 2. 开箱满包改为升井存盒（修硬伤）

- `lootOneApple` 返回三态：`TAKEN`（取了一组）/ `EMPTY`（没苹果了）/ `NO_SPACE`（放不下）。
- `NO_SPACE` 分支：`commitLootProgress()` → 关界面 → **不标已开、不计开箱数** → 记 `needPackAfterAscent = true` → `afterLoot()` 走升井。
- `onDecide` 看到 `needPackAfterAscent` 直接 `enterLowFuelLanding()`，不依赖阈值判断，双保险。
- 存盒完 `stationFinish` 回 `NEXT_TARGET`，因为没标已开，这个箱子仍是候选，会再飞回来取完。

### 3.「背包满自动返航」接线

- 开（默认）：满包走第 2 条，升井→存盒→回来。
- 关：满包不进升井，改为在井底 `pause("背包已满，自动返航已关闭")`。
- 另在 `onNextTarget` 起飞前补一道：开关开且空格为 0 时，先落地存盒再选目标，避免带着满包飞下一程。

### 4.「落点重选次数」接线

- 新增纯逻辑 `ancient/core/LandingSpotLogic`：对一个候选列给出 `OK / FLUID / FLOATING / TOO_CLOSE / UNLOADED`，并按顺序挑第一个可用点。
- `enterLowFuelLanding` 改为先生成候选表（离井 ≥8、半径 8~64、地表实体、上方 3 格空气、非液体、区块已加载），再按 `landingRetriesSetting` 最多试 N 个。
- N 个全废：回落现有 `findSafeLandingSpot`；仍没有就 `pause("没有可用补给落点")`。
- 只改 `description` 文案，设置名不动。

### 5. 连续 3 次落点偏拉黑（激活死变量）

- `onDrop` 落地判定：`off > 0.8` 记一次 `landingFailures++`；先按现有逻辑走回井口（20 秒走不回再按当前位置挖）。
- `landingFailures >= 3` → `blacklistCurrentChest(REASON_UNREACHABLE)`，不再这一箱反复试。
- 每程 `beginTakeoff` 清零（已有）。

### 6. 单箱 8 分钟（新增设置）

- 新增 `chestTicks`：从进入 `HOVER` 开始累加，覆盖盘旋、降落、下挖、开箱、升井；换目标清零。
- 新设置：**安全 →「单箱最长作业」**，默认 8，单位分钟，范围 0~30，0 关闭。
- 超时处理分两路：
  - 在 `DIG` / `LOOT` / `ASCEND`：走 `abortShaft("单箱超时", false, REASON_TIMEOUT)`，先升井再拉黑，绝不在地底切飞行。
  - 在 `HOVER` / `DROP`：直接 `blacklistCurrentChest(REASON_TIMEOUT)`。
- `EnchantedGoldStore` 新增常量 `REASON_TIMEOUT = "单箱超时"`。

### 7. 挖井自动丢碎石（建议不做）

客户端拦不住拾取：竖井里丢出的圆石就在脚下，立刻被吸回背包，丢了等于没丢。真要减压靠第 1、2 条。

如果仍要，只能做成「存盒前清包」——现有 `dropJunkForSpace` 已经是这个逻辑，不需要重复造。

## 三、文件改动

| 文件 | 改动 |
|---|---|
| `ancient/core/PackSpaceLogic.java` | 新增，空格阈值判定 |
| `ancient/core/LandingSpotLogic.java` | 新增，落点候选判定 |
| `ancient/core/LootBackpackPolicy.java` | 新增，满包三态决策 |
| `ancient/core/ResupplyGateLogic.java` | 签名加 `emptySlots`、`spaceThreshold` |
| `ancient/core/EnchantedGoldStore.java` | 加 `REASON_TIMEOUT` |
| `modules/FOEnchantedGoldCollector.java` | 接线：空格阈值、满包升井、返航开关、落点重选、落点偏计数、单箱计时 |
| `fo/gradle/libs.versions.toml` | `mod-version = "8.0p9"` |

不动：状态机枚举、任何现有设置名、飞行默认参数、竖井 5 列预检逻辑。

## 四、单测（全部放 `fo/src/test/java/com/fo/addon/ancient/`）

| 测试 | 覆盖 |
|---|---|
| `PackSpaceLogicTest` | 阈值 3：空格 3 触发、4 不触发；阈值 0 永不触发；满包必触发 |
| `LootBackpackPolicyTest` | 满包→升井存盒；有空格→继续拿；没苹果→结束；满包不标已开 |
| `LandingSpotLogicTest` | 液体/悬空/离井 <8/区块未加载全部拒绝；第一个可用点被选中；全废返回空 |
| `LandingAttemptLogicTest` | 0.8 容差内不计数；连续 3 次偏触发拉黑；中间成功一次清零 |
| `ChestTimeBudgetLogicTest` | 8 分钟边界；0 关闭；换目标清零 |
| `ResupplyGateLogicTest` | 补空格触发的 pack 用例，原有断言全保留 |

## 五、验收（实机）

1. `./gradlew build` 0 failures / 0 errors。
2. 创造模式挖井，中途把背包塞到只剩 3 格：本程结束自动落地存盒，再飞回同一箱取完。
3. 把「存盒空格阈值」设 0：不再因为空格停靠，只在苹果满 64 时存。
4. 关闭「背包满自动返航」：满包在井底暂停并提示，不自动升井。
5. 把「落点重选次数」设 1 和 3，在水面上触发补给：换点次数不同，全废时暂停。
6. 「单箱最长作业」设 0.5 分钟：自动拉黑换下一个，任务不停。
7. 造墙挡住井口让落点连续偏 3 次：自动拉黑，不无限重试。

## 六、风险

- `ResupplyGateLogic.decide` 改签名，调用点与现有测试必须同步，漏一处就编译失败。
- 满包升井后再回来，如果期间箱子被别的玩家开掉，会走 `REASON_TARGET_MISSING` 拉黑，符合现有逻辑。
- 单箱计时从盘旋起算，远距离目标不会被航程误伤；但盘旋前如果卡在巡航，仍由 5 分钟单程超时兜底。
