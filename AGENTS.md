# AGENTS.md — FO 开发入口

> **先读这一份（约 200 行），其余按需查。** 不要在没必要时通读 `docs/archive/`（历史资料，体积大）。
> 详细规则从原 AGENTS.md 原文摘出放在 `docs/dev/`；完整旧版（含 1100 行开发历史）在 `docs/archive/AGENTS-full-2026-12.md`。

## 项目

- FO —— Minecraft **Meteor Client (Fabric) 生存辅助全自动插件**，MC 1.21.11，包 `com.fo.addon`，模块统一 `FO ` 前缀、全中文 UI。
- 代码根：仓库根目录（原 `fo/` 已平铺到根）。版本号来自 `gradle/libs.versions.toml` 的 `mod-version`（当前 `8.9p1`），**不要在其他地方写死版本**。
- 构建产物：`build/libs/FO-<mod版本>-<MC版本>.jar`（例 `FO-8.9p1-1.21.11.jar`）。
- **模块清单 / 包结构 / 测试索引 → 只看 `docs/ARCHITECTURE.md`**（25 个模块、115 个测试类的定位表）。
- 版本与历史项目书：`CHANGELOG.md`；旧项目书在 `docs/archive/project-books/`（只查证，不要主动读）。
- `ref-src/`、`third_party/` 是外部参考源码/反编译产物，**不是本项目代码**，不改、不要主动读。

## 硬性规范（每次改动都必须做到，原文见 docs/dev/RELEASE.md）

1. **每次改动完成必须创建 Git commit**，信息含「模块名 + 摘要」。
2. **每次改动必须编写/更新相关测试**，交付前跑 `./gradlew build`，必须 **0 failures / 0 errors**。
3. **前端全中文**：所有用户可见文字（模块名、设置名/描述、下拉项、按钮、聊天提示）一律中文；代码标识符/物品 ID 除外。
4. **务实说话**：没从代码/测试里看到的、没验证的，不说；不确定就说「需要确认」。
5. **先讨论后动手**：功能方案、模块设计、行为变化、默认值调整，先给方案，用户确认后再改代码。
6. **发版走 GitHub Release，全仓只留最新一个 jar**（现已由 `.github/workflows/release.yml` 自动执行：每次推送 `main` 自动构建测试、创建/更新当前版本 tag 和 Release、清理其他 Release 里的 `.jar` 附件；版本命名规则不变）（细节见 `docs/dev/RELEASE.md`）：
   - 发版前先 `git fetch origin --prune`，检查所有 `origin/feat/*`；有更新必须**先合并进 `main`、跑全量测试**，禁止单分支发版。
   - 测试版尾缀 `pN`（Release 勾 Pre-release）；**去掉 `pN` 转正式版必须用户明确确认**。
   - 附件名必须与产物同名 `FO-<mod版本>-<MC版本>.jar`；先建新 Release 传附件 → 再删旧 Release 里的 `.jar`（只删 `.jar`，保留 Release 与 tag）。
   - **纯文档/纯代码推送没有新 jar 时，不动任何 Release 附件。**
7. **仓库一律浅克隆**：`git clone --depth=1 https://gh-proxy.com/https://github.com/jialebot6666/FO.git`；推送走 `api.github.com`（`docs/scripts/gh-deliver.ps1`）。不要全量 clone。
8. **推送前凭据自检**：`git grep -nE 'ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}'`，除占位符外不得命中；本地 token 只放 `.ghtoken`（已 gitignore）。

## 命名规范（摘要；唯一权威是 `docs/dev/NAMING.md`）

- 版本号**不带 V**：`6.25`。Git tag = `<mod版本>`；Release 标题 `FO <mod版本>-<MC版本>`。
- **测试版**：`<正式版号>p<N>`（如 `8.9p1`），产物 `FO-8.9p1-1.21.11.jar`；禁止 `-beta/-rc/-pre/-fix` 等后缀。
- **正式版**：去 `pN`，必须用户确认后才可定；`fabric.mod.json` 的 `version` 写纯 mod 版本（不带 MC 后缀）。
- 7.0 起**每条功能独立号段** `7.<功能号>p<迭代>`（已有：7.1 紫颂果打印机、7.2 自动上矿车…）；新功能取下一个空号段。

## 构建与测试

- **一条命令**：`./gradlew build`（JUnit 5 随 build 一起跑）。
- JDK 21：Linux `/home/user/jdks/jdk-21.0.12.1+1`；Windows 流程见 `docs/windows-build.md`。
- ⚠️ 不要改 `gradle.properties` 的 `org.gradle.java.home`；Windows 用 `-Dorg.gradle.java.home=<本地JDK>` 覆盖。
- ⚠️ 国内下载：`gradlew.bat` 拉发行版会失败，用腾讯镜像下好的 `gradle.bat`；依赖镜像配置见 `docs/windows-build.md` 第 10 节。
- Baritone 是本地 jar（`libs/baritone-api-fabric-1.21.11-SNAPSHOT.jar`，compileOnly），不用下载。
- 中文路径下 Gradle 测试会因 @argfile 编码报 ClassNotFoundException：在 ASCII 路径副本（如 `C:\fo-ascii\FO`）里构建再拷回。

## 设置页 UI 红线（摘要；细节见 `docs/dev/SETTINGS_UI.md`）

- 组名、设置名**就是配置键**：**禁止改名、禁止跨组搬移**；只能改创建顺序/组内顺序/description/枚举 label/控件绘制。
- 小标题 `FoSectionSetting` 的 name 不能与同组设置名重名（`get(name)` 先命中先声明者）。
- 展示型控件统一：`WTable` 两列 + 原生只读 textBox + `theme.button`；两列对齐直接用设置表自己的列，别再嵌 `WTable`。
- 分隔线：不要用 `theme.horizontalSeparator(text)`；要铺满整行用 `Cell.expandX()`。
- `description`：一句话说清，不写 `**`、不写 emoji，≤60 字。
- 聊天反馈统一 `【搬运】`/`【拉珍珠】`/`【三号】` 前缀，等级交给 info/warning/error。
- `table.removeRow(row)` 之后必须补一次 `table.row()`，否则首行越界崩溃。

## 上下文与仓库卫生（省 token 的规矩）

- **日志一律写本地 `logs/`（已 gitignore）**，不要提交、不要整份贴进对话；排查用 `grep -n` 抽片段。
- **一次任务只改一个模块、不超过 5 个文件**；超了先停下来说明。
- 单文件警戒线 800 行：新功能放对应子类层，不要继续往大文件里堆（拆分记录见 `docs/ARCHITECTURE.md`）。
- 新功能的设计/方案写到 `docs/design/<模块名>.md`，并在 `docs/design/README.md` 登记一行。
- 不要读 `docs/archive/`、`third_party/`，除非用户点名查历史。

## 详细执行流程

- 涉及 FO 模块开发、Bug 修复、参数调整、测试与交付：**必须加载 `.github/skills/fo-development/SKILL.md`** 并按其工作流执行。
- 其他细则：`docs/dev/RELEASE.md`（发版/硬性规范）、`docs/dev/NAMING.md`、`docs/dev/BUILD.md`、`docs/dev/SETTINGS_UI.md`；完整旧版 `docs/archive/AGENTS-full-2026-12.md`。