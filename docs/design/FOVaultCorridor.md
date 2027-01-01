# FO 不详宝库盾构机（FOVaultCorridor）8.10p2 改动说明

## 1. 施工方式回退到 8.2p13（无空气放置、无外壳）

- 恢复设置「用男中音施工」（默认开）：每面先交给男中音 Builder 挖通道、铺地板与背排；
  Builder 不可用或返回无目标时回退自写 `CorridorDigger`，用 `LegalPlacer` 蹲下找真实支撑面放置（必要时搭临时支撑），不再是空中直放。
- 删除 8.2p14 引入的空中放置与外壳：`CorridorShellPlanner`、`AirPlaceLogic`、`BlockClicker.airPlace`、
  「外壳方块」「替换实心方块」设置、琥珀色外壳预览与外壳验收。
- 恢复 p13 的验收/加载检查（通道空气、头顶净空、主地板、背排支撑）；`可及距离` 回到 3~5（硬夹 4.5）。
- 前往起点与段间转场恢复男中音隧道模式（允许挖/放/垫脚），图内走位仍只走不挖。
- 现场影响：旧空气版已铺出的外壳方块不会被主动拆；压到新施工格子的会被正常挖换。

## 2. 通道宽高可调（2~3）

- 新增设置：`通道宽度` 2~3（默认 3）、`通道高度` 2~3（默认 2）；支持 2 宽 3 高。
- `CorridorGeometry.Face` 记录 `width`/`height`（旧构造器/旧断点默认 3×2）：
  - 宝库永远在前进方向最右列；`center` 仍是玩家走的锚点列。3 宽时三列为 center±1；
    2 宽时为 `center` 与朝右一列（宝库紧贴玩家右侧），`rightCenter` 公式不变。
  - 净空 = 脚层起 `height` 层；台阶头顶净空 = `height + 2` 层（2 高→4 格，3 高→5 格），新面与上台阶旧站位都补。
  - 主地板、背排、拐角补格、预览方框、Builder 施工图、自写回退/验收、现场证据全部读同一份几何自动跟随。
- 规划入口（`CorridorGeometry.planRoute*`、`CorridorPlan`、`TrialChainPlan`）新增 `Spec` 重载，旧签名默认 3×2 保持兼容。
- 断点 JSON 的面数组追加 width/height 两列（旧 6 字段仍可读，默认 3×2）；恢复时若宽高与当前设置不一致则作废并重新预演。
- 修改宽度/高度会即时清掉旧图纸、断点并重新预演（`lastCorridorWidth/Height` 监测）。
- 现场证据 `VaultConnectionEvidence` 按当前尺寸判断，同时兼容旧的 3×2 到达面。

## 3. 独立控制面板（VaultCorridorScreen）

- 右键盾构机模块直接打开独立 `WindowScreen`（`GuiThemeMixin` 路由，仿地狱飞行 `HellFlightScreen`）；
  所有控件直接读写原 Setting 对象，不改设置名/组名/配置键。
- 页签：`总览`（状态/进度/已连/图纸/通道尺寸 + 开始/暂停/继续/预先渲染/调试/清空按钮）、
  `试炼之地`（列表逐行删除 + 记录/删最后/清空）、`手动接驳`（起点/接点卡片 + 路线摘要）、
  `通道`（宽度/高度步进器、地板方块、男中音施工、清理周围、自动重试；高级设置默认收起）、
  `渲染`（4 个渲染开关）、`种子`（种子输入 + 应用并重新预演）。
- 底部「原生设置页」通过 `NativeSettingsBridge` 临时绕开面板接管，用于调颜色等全部原生设置；另有「恢复默认」「完成」。

## 4. 测试

- 回退后原 854 项测试全绿；新增 `CorridorSizeTest`（2 宽列规则、2×3 规划、台阶 5 格净空、预览=施工、拐角、手动接入、链路规划、断点往返/旧 JSON、2×3 现场证据）与
  `VaultCorridorPanelLogicTest`；`VaultCorridorCheckpointStoreTest` 等旧测试保持通过。
