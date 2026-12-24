# 硬性规范与发版流程

> **2026-12-25 起自动发版**：每次推送 `main` 会自动运行 `.github/workflows/release.yml`，完成构建+全量测试、按 `gradle/libs.versions.toml` 的 `mod-version` 创建/重建 `tag` 和 GitHub Release、上传 `FO-<版本>-<MC>.jar`，并删除其他 Release 里的 `.jar` 附件。测试版（版本号带 `p`）会自动标记 Pre-release。下面第 6 条的人工步骤保留作规则说明，日常不用再手动执行。

> 本文从 `docs/archive/AGENTS-full-2026-12.md` 原文摘出，内容未改。

1. **每次改动完成后，都必须创建一个对应的 Git commit**，以便后续追踪和回滚。
   - **推送前必须做一次凭据自检**（仓库是公开的）：`git grep -nE 'ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}'`，
     除文档里的占位符（如 `ghp_xxx`）外不得有任何命中；一旦命中，先吊销 token 再谈推送。
     本地 token 只许放 `.ghtoken`（已在 `.gitignore` 里），用完删掉。
2. **每次改动后，都必须编写或更新相关测试**，并在交付给用户前，确保所有测试和验证全部通过。
3. **前端全中文**：所有用户可见的界面文本（模块名、设置名、设置描述、下拉框选项、开关、按钮、提示消息、通知、聊天输出）一律使用中文，不得出现英文 UI 文本（代码标识符、物品 ID、内部类名除外）。
4. **务实说话**：没从代码里实际看到的、没验证过的，不说。不根据猜测推断功能，不编结论。不确定就说"不知道"或"需要看代码确认"。
5. **先讨论后动手**：涉及功能方案、模块设计、功能取舍、行为变化、默认值调整等方向性决策，必须先给出方案由用户拍板，未经确认不得直接改代码（与 `.github/skills/fo-development/SKILL.md` 铁律 5 一致）。
6. **每次发版在 GitHub 建正式 Release（jar 唯一分发渠道，且仓库里只保留最新版一个 jar）**：
   - 🚨 **发版/更新前必须先同步全部分支（硬性规则，2026-12-23 用户明确要求）**：
     所有改动开始前、以及每次发版前，都必须先执行 `git fetch origin --prune`，并用
     `git for-each-ref --sort=-committerdate refs/remotes/origin` 查看所有 `origin/feat/*` 分支有没有新提交。
     如果其他分支也更新了，**必须先把这些分支合并进 `main`（带上它们的功能并解决冲突、跑全量测试）**，
     再从合并后的 `main` 构建、提交、打 tag、发 Release；**禁止只从单条功能分支发一个缺少其他分支功能的 jar**。
   - ⚠️ **发版前先分档**（「命名规范」第 0 条）：**测试版** = 尾缀 `pN`（`6.7p37`）、Release 勾 **Pre-release**、随时可发；
     **正式版** = 去掉 `pN`（`6.7`），**必须经用户明确确认后才能创建**，AI 不得自行定版。
   - 每个版本交付时，构建产物 `FO-x.y-<MC版本>.jar` **不再提交到 releases/ 目录**
   （`.gitignore` 已用 `releases/*.jar` 拦截），流程固定为六步：
   ⓪ **同步其他分支并合入 `main`**（见上方硬性规则：先观察所有 `origin/feat/*`，把其他分支的更新全部合并进 `main` 并验证，不得漏功能）→
   ① commit（信息含模块名+摘要）→
   ② 打 tag `x.y`（**不带 V 前缀**，指向该版本 commit）→
   ③ 在 GitHub（jialebot6666/FO）创建 Release（**测试版勾 Pre-release、正式版不勾**）：标题 `FO x.y-<MC版本>`（测试版即 `FO 6.7p37-1.21.11`）、说明写该版本更新介绍、
      **附件就是构建产物本身，附件名必须与产物同名**（`FO-<mod版本>-<MC版本>.jar`）。
      ⚠️ **禁止**改名、加 `V`、加短哈希/日期后缀 —— 名字对不上就会被当成另一个文件，新旧两版并存；
   ④ **删除此前所有 Release 里的 `.jar` 附件**（做法见下方「Release 附件清理」），
      保证**全仓只保留本次发布（`main` 当前最新版本）这一个 jar**（2026-12-23 用户确认口径）→
      - ⚠️ **2026-12-23 用户改口径（覆盖此前「每条功能版本线各留一个」）**：因为发版前已把其他分支全部合入 `main`，
        每次发版后全仓库只留 `main` 当前最新版本这**一个** jar 附件；其他分支线 jar、旧测试版 jar、正式版 jar 全部删干净。
      - 群里旧的版本下载链接失效属预期，用户已明确接受，不要再为此补传或恢复。
   ⑤ 在 `releases/README.md` 版本清单加一行（版本 | commit | 说明）。
   - ⚠️ 这条**只约束发版**：纯文档 / 纯代码推送但没有新 jar 时，**不要**为了「清 jar」去动已有 Release 附件
     （会把唯一的下载入口删掉，仓库里就没有 jar 了）。
   - ⚠️ 用户口径：旧版 jar 不再提供下载；Release 的历史说明与 tag 保留，**只删 jar 附件**，
     不要为了清 jar 去删整个 Release 或 tag。
   - ⚠️ 历史 jar 仍可在 git 历史里回溯（`releases/FO-Vx.y.jar` 及更早，用 `git show <commit>:<path>`）；
     但「停止把 jar 归档进 releases/」之后的版本没有 git 内副本，删了附件就真的没有了。

7. **仓库拉取一律浅克隆**：新设备/新环境拉取 FO 仓库用 `git clone --depth=1 https://gh-proxy.com/https://github.com/jialebot6666/FO.git`（只拉最新代码，秒级完成；github.com 直连慢且常超时，历史里还保留着 100+ 个 jar 二进制，全量 clone 要很久）。日常开发增量 `git pull` 即可；确需完整历史时才 `git fetch --unshallow`。不要全量 clone。

### Release 附件清理（每次发版必做，硬性规范 6 第 ④ 步）

用 GitHub REST API（token 需要 **Contents: Read and write**）。顺序不能反：**先建好新 Release 并传完附件，再删旧的**。

```bash
# 1) 列出全部 Release（默认只返回 30 条，必须带 per_page=100；超过 100 个再翻页）
curl -s -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/jialebot6666/FO/releases?per_page=100"

# 2) 对每个 tag_name != 本次版本 的 Release，列出它的附件
curl -s -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/jialebot6666/FO/releases/{release_id}/assets"

# 3) 逐个删除 .jar 附件（只删 .jar；其它附件如 .sha1 / 说明文件不要动）
curl -s -X DELETE -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/jialebot6666/FO/releases/assets/{asset_id}"
```

**删完必须校验**（目标输出只有一行，且 tag 是本次版本）：

```bash
curl -s -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/jialebot6666/FO/releases?per_page=100" \
  | python -c "import sys,json; [print(r['tag_name'],a['name']) for r in json.load(sys.stdin) for a in r['assets'] if a['name'].endswith('.jar')]"
```

判定标准：① 结果只剩本次发布这一行（`main` 当前最新版本，文件名正确），全仓没有其他分支线 jar、旧测试版 jar 或正式版 jar；② 本次发布的版本在列表里且文件名正确。两条都满足才算发版完成。

Windows / PowerShell 等价写法（没有 `python` / `jq` 时用）：

```powershell
$H = @{ Authorization = "Bearer $env:GH_TOKEN"; "User-Agent" = "fo-release" }
$rels = Invoke-RestMethod -Headers $H "https://api.github.com/repos/jialebot6666/FO/releases?per_page=100"
$rels | ForEach-Object { $t = $_.tag_name; $_.assets | Where-Object { $_.name -like '*.jar' } |
    ForEach-Object { "$t`t$($_.name)" } }
```
