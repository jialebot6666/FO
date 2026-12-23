# FO 附魔金采集 · 断点修复方案 v8

日期：2026-12-04　基线：8.0p8　目标版本：8.0p9（测试版，验完再转正）

按用户口径修订：**存盒只认 64 一组**，不按背包空格触发；丢碎石交给 AutoTrash；满包只做兜底。

## 一、为什么「64 一组存盒」还会满包

附魔金只占 1 格，64 个也就 1 格，不是满包的原因。真正占包的是挖竖井捡的方块：

- 1×1 井从地表挖到古城箱子（常见 Y=-40 左右），一路 60~100 格，深板岩、圆石、凝灰岩全进背包；
- 古城里还有幽匿方块、煤炭、青金石、铜矿、骨块；
- AutoTrash 只丢你配进去的物品，没配到的照样累积。

所以「64 一组存盒」和「背包可能满」并不矛盾：苹果没满 64，背包先被石头塞满了。

## 二、改法（5 条）

### 1. 存盒保持原样：64 一组

- `自动存盒` 默认开、`存盒门槛` 默认 64，代码已按此执行，**不动**。
- 不新增「空格阈值」，不按空格提前存盒。

### 2. 开箱满包 → 升井、存盒、再飞回来（核心修复）

- `lootOneApple` 返回三态：`TAKEN` / `EMPTY` / `NO_SPACE`。
- `NO_SPACE`：关界面、把已到手的苹果记进总数、**不标已开、不计开箱数**，记 `needPackAfterAscent`，走升井。
- `onDecide` 看到 `needPackAfterAscent` 直接落地，进存盒会话；这次存盒**强制装一次**，不足 64 也装，装完照常存回末影箱、挖回盒子。
- 存完 `NEXT_TARGET` 重选，因为没标已开，这个箱子还是候选，会飞回来取剩下的。

### 3.「背包满自动返航」接成第 2 条的开关

- 开（默认）：满包走第 2 条，升井存盒再回来。
- 关：满包不进升井，在井底 `pause("背包已满，自动返航已关闭")`。
- 不新增设置，只把这个死开关接上；只改 `description` 文案。

### 4.「落点重选次数」接线

- 新增纯逻辑 `LandingSpotLogic`：判定候选列 `OK / FLUID / FLOATING / TOO_CLOSE / UNLOADED`。
- `enterLowFuelLanding` 先生成候选表（离井 ≥8、半径 8~64、地表实体、上方 3 格空气、非液体、区块已加载），按 `landingRetriesSetting` 最多试 N 个。
- 全废回落 `findSafeLandingSpot`，仍没有就 `pause("没有可用补给落点")`。
- 设置名不动，只改描述。

### 5. 连续 3 次落点偏拉黑

- `onDrop` 落地 `off > 0.8` 记一次 `landingFailures++`，先按现有逻辑走回井口。
- `landingFailures >= 3` → `blacklistCurrentChest(REASON_UNREACHABLE)`。
- `landingFailures` 现在只清零不累加，复活它。

### 6. 单箱 8 分钟（新增设置）

- 新增 `chestTicks`：从进入 `HOVER` 开始累加，覆盖盘旋、降落、挖井、开箱、升井；换目标清零。
- 新设置：**安全 →「单箱最长作业」**，默认 8，单位分钟，范围 0~30，0 关闭。
- 超时：在井下走 `abortShaft` 先升井再拉黑；在空中直接拉黑。
- `EnchantedGoldStore` 新增 `REASON_TIMEOUT = "单箱超时"`。

### 不做

- 不按背包空格存盒（用户口径：64 一组）。
- 模块内不丢碎石（用户开 AutoTrash）。
- 不改状态机、不改任何现有设置名、不改飞行默认参数。

## 三、文件改动

| 文件 | 改动 |
|---|---|
| `ancient/core/LootBackpackPolicy.java` | 新增，满包三态决策 |
| `ancient/core/LandingSpotLogic.java` | 新增，落点候选判定 |
| `ancient/core/LandingAttemptLogic.java` | 新增，落点偏计数 |
| `ancient/core/ChestTimeBudgetLogic.java` | 新增，单箱计时判定 |
| `ancient/core/EnchantedGoldStore.java` | 加 `REASON_TIMEOUT` |
| `modules/FOEnchantedGoldCollector.java` | 满包升井、返航开关、落点重选、落点偏、单箱计时 |
| `fo/gradle/libs.versions.toml` | `mod-version = "8.0p9"` |

## 四、单测

| 测试 | 覆盖 |
|---|---|
| `LootBackpackPolicyTest` | 满包→升井；有空格→继续拿；没苹果→结束；满包不标已开 |
| `LandingSpotLogicTest` | 液体/悬空/离井 <8/未加载拒绝；选中第一个可用点；全废返回空 |
| `LandingAttemptLogicTest` | 0.8 容差内不计数；连续 3 次拉黑；成功一次清零 |
| `ChestTimeBudgetLogicTest` | 8 分钟边界；0 关闭；换目标清零 |

## 五、验收

1. `./gradlew build` 0 failures / 0 errors。
2. 挖井把背包塞满，开箱拿不下：自动升井、落地强制存盒、飞回来取完。
3. 关「背包满自动返航」：满包在井底暂停并提示。
4. 苹果满 64：照旧存一次，不受本次改动影响。
5. 「落点重选次数」设 1 和 3：水面落点换点次数不同，全废时暂停。
6. 「单箱最长作业」设 0.5 分钟：自动拉黑换下一个，任务不停。
7. 造墙让落点连续偏 3 次：自动拉黑，不无限重试。

## 六、风险

- 满包强制存盒需要精准采集镐；没有就 `pause`，这是既有硬缺口，不在本次改。
- 满包存盒期间箱子可能被别人开掉，回来会按 `REASON_TARGET_MISSING` 拉黑，符合现有逻辑。
- 单箱计时从盘旋起算，远距离目标不会误伤；巡航段仍由 5 分钟单程超时兜底。
