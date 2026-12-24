# FO 炼药大管家 · 抗火药水品种（8.8p1）

> 来源：PR #6（作者 LadenBoot5999，原版本号 8.4p5），按仓库规范对齐后并入 main，版本线取下一个空号段 8.8p1。

## 目标

在 FO 炼药大管家原有「神龟 / 力量」之外新增第三个药水品种「抗火」，复用现有展示框取料、多酿造台并行、自动补料与存成品链路。

## 配方链路（原版）

- 水瓶 →（地狱疣）→ 粗制 →（**岩浆膏**）→ 抗火（3:00）
- 延长：抗火 →（红石）→ 延长版抗火（8:00）
- 喷溅：最后一步 →（火药）→ 喷溅型（延长 / 喷溅可叠加）

## 设置变化

- 「药水品种」枚举新增「抗火」（默认仍为神龟）。
- 原「强化」设置（普通 / 强化 / 延长）**保留原名与原配置键**，仅在选抗火时隐藏（`visible(() -> target.get() != Target.FIRE_RESISTANCE)`）。
- 新增「变体」设置（`FireVariantMode`：普通 / 延长），仅在选抗火时显示（`visible(() -> target.get() == Target.FIRE_RESISTANCE)`）；原版没有抗火 II，所以不提供强化档。
- 喷溅型、运行次数、取料倍数等其余设置行为不变。

## 代码位置

- `utils/BrewPotionChain.java`：`Family.FIRE_RESISTANCE`、主材料 `MAGMA_CREAM`、按家族的 `variantIngredient(family, variant)` / `variantIngredient(batch)`、`potion()` 映射（`FIRE_RESISTANCE` / `LONG_FIRE_RESISTANCE`）、材料需求表、`MATERIAL_MARKERS` 与中文名。
- `modules/FOAutoBrewerConfig.java`：目标药水枚举、「变体」设置与显隐条件。
- `modules/FOAutoBrewerFlow.java`：`batch()` 按品种取家族与变体。
- `modules/FOAutoBrewerStand.java` / `FOAutoBrewerSupply.java`：改用按批次取变体材料。
- `modules/FOAutoBrewer.java`：模块描述同步「抗火」。

## 防御口径

- `batch()` 选抗火时只会产出 `BASE` / `LONG`，不会产生 `STRONG`。
- 若误传 `STRONG`：`variantIngredient(FIRE_RESISTANCE, STRONG)` 返回红石、`potion()` 映射 `LONG_FIRE_RESISTANCE`，两处一致按延长档处理。

## 测试

- `BrewPotionChainTest`（7 条，全绿）：枚举中文直接断言；配方与步骤顺序、变体材料/无强化档、药水映射、材料需求表、展示框标记、强化/变体显隐、流程/供料调用点改用 `variantIngredient(batch)` 走源码扫描守卫（测试环境不做 MC 注册表引导，无法直接实例化 `Items`/`Potions` 常量）。

## 未实机验证

- 本次仅按规范补齐单测与文档，未在游戏内实测抗火酿造；实机反馈需确认展示框里放岩浆膏能正确匹配取料容器。