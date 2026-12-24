# FO 模块改名计划书（只改 LogPlus 一个）

> 状态：待你确认，确认前不动代码。

## 一、这次做什么

只把一个模块的显示名改掉，其余 16 个模块名字一律不动。

| 模块类 | 现在显示名 | 改成 |
|---|---|---|
| `modules/AutoLog` | FO 自动LogPlus | **FO Log增强版** |

功能一个字不改：低于 Y / 护甲耐久低 / 传送门超时 / 靠近坐标 / 服务器无响应，任一条件触发就断开服务器。

## 二、要动的文件（共 6 处）

| 文件 | 改什么 |
|---|---|
| `fo/src/main/java/com/fo/addon/modules/AutoLog.java` | 构造函数里的显示名 `"FO 自动LogPlus"` → `"FO Log增强版"` |
| `fo/src/main/java/com/fo/addon/modules/AutoMining.java` | 挖矿启动时那句提醒：`建议打开自动LogPlus 模块…` → 新名字；上面一行注释同步 |
| `fo/src/main/resources/fabric.mod.json` | mod 描述里列的模块名 `自动LogPlus` → `Log增强版` |
| `AGENTS.md` | 模块清单第 4 条 `FO 自动LogPlus（modules/AutoLog）` → 新名字 |
| `AutoLog.java` / `RepairLogic.java` / `RepairLogicTest.java` | 头注释里写的老名字同步（纯注释，不影响逻辑） |

**不动的**：

- 类名 `AutoLog`、包名、所有设置项、触发逻辑、断线方式（一个字不改）。
- `ref-src/stashhunting/` 里的参考源码（那是别人的原版，保持原样）。
- `releases/README.md` 的历史行（历史记录不改写，只在 6.9p33 这一行里写新名字）。
- 另外 16 个模块的名字（按你说的「这些都不变」）。

## 三、你要知道的代价

1. **AutoLog 的旧设置会回默认**。Meteor 是按模块显示名存配置的，名字一换就等于新建了一个模块。要重调的只有它自己的几项：触发 Y、护甲耐久阈值、无响应秒数、触发距离、重连等待。其他 16 个模块的设置全都不受影响。
2. **名字里带英文 `Log`**，和仓库 `AGENTS.md`「前端全中文」的硬性规范冲突。这次按你指定的名字执行；以后想换纯中文（比如「FO 断线保护」）随时一句话就能换。
3. 模块列表里的排序位置会变（Meteor 按名字排），看着像换了个位置，不是丢了。

## 四、做完怎么验

1. `./gradlew build`：编译通过、全量单测 0 失败 0 错误。
2. 进游戏看模块列表：出现「FO Log增强版」，旧的「FO 自动LogPlus」不再出现。
3. 开「FO 挖矿」，如果没开这个模块，聊天栏提示应该是新名字。
4. 确认它自己的设置是默认值（预期行为），按需重调。

## 五、版本与交付

- 版本号：`6.9p33`（测试版，勾 Pre-release）。
- 构建产物：`FO-6.9p33-1.21.11.jar`，推 `main` 后打 tag、发 Release、清掉上一版测试 jar。
- jar 用 `present_files` 直接给你。

## 六、动手顺序

1. 改显示名 → 2. 改 3 处引用（挖矿提示、mod 描述、AGENTS 清单）→ 3. 改注释 → 4. 构建 + 测试 → 5. 提交推送发版 → 6. 交付 jar。

你回一句「按这个改」，我就开始。
