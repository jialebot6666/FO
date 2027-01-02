# 模块设计文档索引（docs/design）


> **以后新增功能的设计/方案写在本目录**：`docs/design/<模块名>.md`，并在下表登记。
> 历史项目书已归档到 `docs/archive/project-books/`，只作查证用，**AI 不要主动读**。


| 模块 | 源码 | 历史项目书（archive/project-books/） |
|---|---|---|
| FO 鞘翅采集 | `modules/ElytraCollector.java` | — |
| FO 自动种树 | `modules/AutoTree.java` | — |
| FO 自动扔垃圾 | `modules/AutoTrash.java` | — |
| FO Log增强版 | `modules/AutoLog.java` | FO-模块改名-Log增强版-计划书 |
| FO 自动挖沙 | `modules/AutoMineSand.java` | — |
| FO 自动挖矿 | `modules/AutoMining.java` | — |
| FO 杀戮光环 | `modules/FOKillAura.java` | — |
| FO 古城战利品搜索 | `ancient/modules/FOAncientCitySearch.java` | — |
| FO 附魔金采集 | `modules/FOEnchantedGoldCollector.java` | 全流程项目书（v3 定稿）；鞘翅同构版-项目书-v6；修复项目书-v4/v5；断点修复方案-v7/v8 |
| FO 自动搬运 | `modules/StashMover.java` | — |
| FO 结构搜索 | `modules/FOStructureSearch.java` | — |
| FO 蘑菇岛定位 | `modules/FOMushroomFinder.java` | — |
| FO 3C萌新判断 | `modules/FOThreeCNewbieCheck.java` | — |
| FO 进食拉升 | `modules/FOEatLift.java` | — |
| FO 不祥宝库 ESP | `modules/FOVaultEsp.java` | — |
| FO 不祥宝库战利品定位 | `modules/FOVaultLoot.java` | — |
| FO 宝库连廊/盾构机 | `modules/FOVaultCorridor.java`、`modules/VaultCorridorScreen.java` | 宝库连廊-项目书 v1/v2；盾构机 8.2p3~p14 系列 12 篇；盾构机-手动选择试炼之地-项目书-v1；盾构机-路线重做与跨号施工-方案-v1；[FOVaultCorridor.md](FOVaultCorridor.md) |
| FO 地狱飞行 | `modules/FOHellFlight.java` | — |
| FO 炼药大管家 | `modules/FOAutoBrewer.java` | FO-PR5-合并计划-6.9p34；FO-PR5-炼药大管家-审查与合并计划 |
| FO 紫颂果农场打印机 | `modules/FOChorusFarmPrinter.java` | 紫颂果农场打印机-计划书 v1/v2 |
| FO 自动上矿车 | `modules/FOAutoMinecart.java` | 自动上矿车-计划书 v1/v2 |
| FO Pitch40修复版 | `modules/FOPitch40Fix.java` | — |
| FO 风暴三合成 | `modules/FOWindBurstSynthesis.java` | 风暴三合成 8.3p1/8.3p2 两篇 |
| FO 搜索高亮 | `modules/FOSearchHighlight.java` | 搜索高亮 8.4p1~8.4p4 四篇 |
| FO 自动修复 | `modules/FOAutoRepair.java` | — |
| FO 下界岩采集 | `modules/FONetherrackCollector.java` | — |
| FO 迪克堵高速 | `modules/FODickHighway.java` | [FODickHighway.md](FODickHighway.md) |
| FO 地面贴画 | `modules/FOAutoPlaceMap.java` | [FOAutoPlaceMap.md](FOAutoPlaceMap.md) |
| FO 投影打印机 | `modules/FOPrinter.java` | [FOPrinter.md](FOPrinter.md) |

## 当前有效设计稿

- [FO 地面贴画（8.10p5）](FOAutoPlaceMap.md)：移植 Lotus M自动贴画并新增地面 / 天花板支持、状态机与顺序规则
- [FO 投影打印机（8.11p1）](FOPrinter.md)：照搬 GGBOY 投影打印机 + 修半砖缓存过期（保留每 tick 数量原行为）
- [FO 炼药大管家 · 抗火（8.8p1）](FOAutoBrewer.md)：抗火配方链路、无强化档的「变体」设置与显隐
