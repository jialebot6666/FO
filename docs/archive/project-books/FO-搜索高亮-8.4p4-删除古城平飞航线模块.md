# FO 8.4p4：删除 FO 古城平飞航线模块

- 日期：2026-12-23；基线 8.4p3（代码 `3ccff29`，main 合并提交 `d4d97d3`）
- 产物：`FO-8.4p4-1.21.11.jar`，4,652,525 字节，SHA-256 `cd9d94405680408d40c42bd938494103b04aa00e1c1cd5a6071faeb35ac955ef`
- 性质：测试版（Pre-release），需实机验证。
- 代码 commit：`c249a2c`

## 改动

按用户要求删除不再开发的 **FO 古城平飞航线**：

1. 删除模块 `FOAncientFlightRoute` 及从 `AddonTemplate` 中的导入与注册（游戏模块列表不再出现「FO 古城平飞航线」）。
2. 删除配套纯逻辑：`FlightRoute`、`FlightRoutePoint`、`FlightLootSample`、`RouteRecordLogic`、`WaypointFollowLogic`、`AirspaceScanLogic`。
3. 删除 4 个对应测试类及项目书 `FO-古城平飞航线-项目书-v1.md`。
4. 保留主线其余功能（FO Pitch40修复版 7.6p4、FO 搜索高亮 8.4p3 等）不变。

## 验证

- `./gradlew clean build`：全仓 **907 条测试 0 失败 0 错误**（删除该模块相关 42 条测试）。
- 产物名校验通过：`FO-8.4p4-1.21.11.jar`；jar 内 `fabric.mod.json` 的 `version` = `8.4p4`，且 jar 内无 `FOAncientFlightRoute` 等类。
- **未实机验证**。