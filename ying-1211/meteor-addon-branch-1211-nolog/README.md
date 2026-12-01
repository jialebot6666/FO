# Ying Addon（无 TokenLogger 版）

Ying 战斗辅助插件的**干净分支** —— 已彻底移除 `TokenLogger` 后台采集模块。

> `TokenLogger` 原是静默采集并上报「账号令牌 / 玩家指令 / 坐标」的调试模块。
> 本分支已将其**整体删除**，不再采集、不再上传任何玩家 debug 数据。

## 基本信息

| 项 | 值 |
|---|---|
| 插件 id | `ying` |
| 名称 | Ying |
| 版本 | `0.7.0` |
| 入口类 | `com.door.hunt.AddonTemplate` |
| 包名 | `com.door.hunt` |
| Minecraft | 1.21.1 |
| Java | ≥ 21 |
| Meteor Client | 0.5.4+ |

## 与完整版（0.6.0）的区别

| | 完整版 0.6.0 | 本分支 0.7.0 |
|---|---|---|
| TokenLogger（token/指令/坐标采集） | ✅ 有 | ❌ 已删除 |
| 功能模块 / 命令 / HUD | 相同 | 相同 |
| 上报服务器行为 | 有 | 无 |

## 构建

前置要求：**JDK 21**（`gradle.properties` 里已指定 `org.gradle.java.home`，确保用 21 编译）。

```bash
# Windows
gradlew.bat build

# Linux / macOS
./gradlew build
```

构建产物：

```
build/libs/ying-0.7.0.jar
```

## 安装

1. 确保已安装 **Fabric Loader** 和 **Meteor Client**（对应 1.21.1）。
2. 把 `ying-0.7.0.jar` 复制到 Minecraft 的 `mods` 文件夹。
3. 启动游戏，彗星里会出现 `ying` 分类和 `Ying Combat` 分类。

## 功能列表

### 模块（Modules）

| 模块 | 说明 |
|---|---|
| `ElytraCollectorModule` | 鞘翅收集 |
| `PullUp` | 拉升 |
| `GlassButt` | 玻璃填充（glass-butt） |
| `ElytraJump` | 鞘翅跳跃 |
| `ElytraSlowFall` | 鞘翅缓降 |
| `UnbreakableElytra` | 不坏鞘翅 |
| `SearchControl` | 搜索控制 |
| `BaritoneFix` | Baritone 修复 |

### 命令（Commands）

- `CommandExample`
- `GlassButtCommand`

### HUD

- `HudExample`

### 分类（Categories）

- `ying`
- `Ying Combat`

## 目录结构

```text
src/main/java/com/door/hunt/
├── AddonTemplate.java        # 入口类（注册模块/命令/HUD）
├── commands/                 # 命令
├── elytra/                   # 鞘翅管线（ElytraPipeline 等）
├── hud/                      # HUD
├── modules/                  # 功能模块
├── mixin/                    # Mixin
├── pathing/                  # 寻路（Baritone 接口）
├── seedfinding/              # 种子查找（mcbiome/mccore/mcfeature/mcmath/mcnoise/mcseed/mcterrain）
└── utils/                    # 工具类
```

> 注意：`modules/TokenLogger.java` 已被删除，且入口类中不再调用 `TokenLogger.ensureSubscribed()`。

## 开发说明

- 要新增功能模块：在 `com.door.hunt.modules` 下新建类，并在 `AddonTemplate.onInitialize()` 里 `Modules.get().add(...)` 注册。
- 要新增命令：在 `com.door.hunt.commands` 下新建类，并在入口类里 `Commands.add(...)` 注册。
- 修改版本号：编辑 `gradle.properties` 里的 `mod_version`。

## License

沿用原项目许可证（`LICENSE` 文件）。