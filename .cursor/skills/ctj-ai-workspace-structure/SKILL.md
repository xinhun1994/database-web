---
name: ctj-ai-workspace-structure
description: "当业务系统 AI 工作空间结构不符合 CTJ 规范，或需要审计、规划、整改工作空间根目录与前后端工程归位方案时使用。"
---

# CTJ AI 工作空间结构

## 执行流程

按 M0-M5 阶段执行。未通过当前阶段门禁时，不进入下一阶段。

### M0 根目录识别

- 允许：只读判断输入路径是平台根、业务系统根、单后端工程还是单前端工程。
- 禁止：直接创建、移动、删除、重写目录；禁止仅凭目录名静默确定 `<system-code>`。
- 产物：输出候选 `<system-code>`、候选业务系统根、候选后端/前端目标。
- 门禁：用户未明确确认业务系统根时，只能停在 M0 或进入 M1 只读审计。

当输入路径疑似单后端或单前端工程（如 `*-server`、`*-ui`）时，只能把去掉后缀后的名称作为 `<system-code>` 候选，例如 `tm-viewtmpl-server` -> 候选 `tm-viewtmpl`。如果输入路径疑似平台根，只输出候选业务系统目录并要求用户确认，不继续给 server/web 迁移建议。

### M1 只读审计

- 命令：`scripts/audit_workspace.py --root <system-root> --agent auto`。
- 允许：读取目录结构、Git 状态、现有规则入口和工具目录。
- 禁止：写入文件；除非用户要求查看规范原文或审计结论存在争议，不读取 `references/structure-standard.md`。
- 产物：现有目录、缺失项、可选项、建议迁移目标。
- 门禁：审计发现当前路径是平台根时，停止并要求确认真实业务系统根。

### M2 迁移计划

- 命令：`scripts/plan_migration.py --root <system-root> --move <source>:<target>`。
- 允许：生成源到目标迁移清单，分析 Maven、`.gitmodules`、gitlink、CI/脚本/README/硬编码路径影响面。
- 禁止：执行移动或克隆；禁止替用户决定未反馈的目标目录。
- 产物：迁移表、影响面检查、风险项、待确认项。
- 门禁：涉及迁移时，后端 Maven、无父级工程、前端远程 Git 的分支处理必须引用“迁移规则”；未输出影响面检查时，不进入 M3。不涉及迁移时，必须明确标注“迁移计划不适用”，可进入 M3。

### M3 用户确认

用户明确确认前，不创建、不移动、不删除、不重写目录。确认块必须包含：

```text
system-code:
业务系统根:
工具目录:
后端源 -> 目标:
前端来源 -> 目标:
是否创建 docs/context:
是否允许更新父 pom/.gitmodules/README:
```

- 不涉及的字段必须填写“不适用”，不得留空，例如纯脚手架补齐时 `后端源 -> 目标: 不适用`。
- 门禁：确认块任一字段不清楚时，继续询问；不得进入 M4。

### M4 执行落地

- 允许：只执行 M3 确认范围。
- 禁止：覆盖已有文件；未确认存在后端或前端时创建空 `server/` 或 `web/`；默认创建所有工具目录；暂存、提交、推送。
- 要求：保留已有内容；工具目录默认只创建当前 agent 对应目录，用户明确多工具适配时才创建多个工具目录。
- 门禁：执行中发现未确认的新影响面，停止并回到 M3。

### M5 验证闭环

- 输出：最终目录结构摘要、迁移清单完成情况、真实执行过的验证命令、残留风险。
- 要求：验证命令必须替换成真实路径和模块名，不得只输出占位符。
- 门禁：按本次涉及面验证；涉及 Maven/Git/目录结构时必须验证通过，不涉及时明确标注“不适用”。应验证项未通过时，不得宣布完成。

## 工具目录规则

`.<tool>/` 是占位表达，不是字面目录名。

按当前 agent 推断工具目录：

- Codex -> `.codex/`
- Qoder -> `.qoder/`
- Cursor -> `.cursor/`

用户明确指定时，以用户指定为准。仍不明确时，写入前必须先问。Codex 会话默认使用 `.codex/`。

工具目录至少应包含：

```text
.<tool>/
├── rule-profile.yaml
├── rules/
└── skills/
```

已有工具目录可以保留。不要因为当前 agent 不是对应工具，就删除 `.qoder/`、`.cursor/` 或 `.codex/`。

## Server 和 Web 命名

根据 `system-code` 给出默认建议名，但在用户确认前只能作为建议：

- 业务系统根：`<system-code>/`
- 后端：`server/<system-code>-server`
- 前端：`web/<system-code>-ui`

以 `tm-defect` 为例：

- 建议后端目录：`server/tm-defect-server`
- 建议前端目录：`web/tm-defect-ui`

如果真实仓库名与默认约定不一致，以用户确认的真实名称为准。

注意：

- `<system-code>` 必须先由用户明确确认，不能由模型静默决定。
- `tm-defect` 本身也是候选业务系统目录，必须由用户确认后才能作为写入目标。
- `server/tm-defect-server` 和 `web/tm-defect-ui` 只是基于 `tm-defect` 的参考建议，不是默认执行结果。
- 对 `tm-viewtmpl-server` 这类输入路径，正确流程是先提示候选 `<system-code> = tm-viewtmpl`，再建议 `tm-viewtmpl/server/tm-viewtmpl-server` 和 `tm-viewtmpl/web/tm-viewtmpl-ui`，确认前不得执行目录调整。

## 迁移规则

迁移前必须先输出源路径到目标路径的迁移表，并等待用户确认。

使用 `scripts/plan_migration.py --root <system-root> --move <source>:<target>` 生成迁移计划。该脚本只输出计划，不执行移动。用户没有反馈目标目录时，只能输出建议和待确认项，不能替用户决定。

迁移计划必须检查并覆盖以下影响面：

- 平台父 `pom.xml` 的 module 路径
- 子模块 `parent.relativePath`
- `.gitmodules`、gitlink 和嵌套仓库归属
- CI 文件、启动脚本、部署脚本、README 和文档链接
- 使用 `rg` 找到的旧路径硬编码引用

后端 Maven 模块从平台根移动到 `server/<module>` 或更深层目录时，迁移计划必须显式输出以下必改项；不得只修改父 `pom.xml`：

- 父工程 `pom.xml`：旧 `<module>xxx-server</module>` 必须改为新相对路径，例如 `<module>tm-basic/server/tm-basic-server</module>`。
- 子模块 `pom.xml`：`<parent>` 下必须配置移动后能指向平台父 POM 的 `<relativePath>`，例如 `server/<module>` 深度下通常为 `../../../pom.xml`。
- `.gitmodules`：后端子模块 `path` 必须改为新路径。
- 本地子模块移动后必须确认 `.git` 文件和 `.git/modules/<submodule>/config` 的 `core.worktree` 指向新路径。

如果业务系统根或迁移根不存在平台父级聚合 `pom.xml`，必须按“独立工程/无父级工程”处理：

- 不强制新增父工程 `<module>`。
- 不强制给子模块新增指向不存在父 POM 的 `<relativePath>`。
- 若子模块 `pom.xml` 已有 `<parent>`，只检查它原本的父依赖是否仍可解析；不得臆造本地父级路径。
- 验证命令改为 `mvn -f <新模块路径>/pom.xml -DskipTests validate`，不使用 `mvn -pl <新模块路径> -am`。
- 输出中必须明确标注“未发现父级聚合 pom.xml，父 module/relativePath 不适用”。

前端来源如果是 `git@host:path.git`、`ssh://`、`http(s)://` 等远程 Git URL，不按本地 `move` 处理；必须作为 `clone_or_add_submodule` 单独列入迁移清单，并确认目标路径、远程 URL 和分支要求。

用户确认后，才能移动文件并修正引用。除非用户单独要求，不暂存、不提交、不推送。

迁移执行后的最小验证门禁：

```bash
rg -n "<module>旧模块名</module>|path = 旧模块路径" .gitmodules pom.xml
rg -n "<module>新模块路径</module>|path = 新模块路径|<relativePath>.+pom.xml</relativePath>" .gitmodules pom.xml <新模块路径>/pom.xml
mvn -pl <新模块路径> -am -DskipTests validate
mvn -f <新模块路径>/pom.xml -DskipTests validate
git -C <新模块路径> status --short --branch
```

无父级聚合 `pom.xml` 时，跳过第一条中新父/旧父 module 检查，并跳过 `mvn -pl ... -am`；改为仅验证子工程 `pom.xml`、Git 状态和目录结构。

若第一条命令仍命中旧父 POM module 或旧 `.gitmodules path`，不得宣布迁移完成。`tm-basic-server` 这类服务名出现在 `artifactId`、`description`、`application.yml`、锁 key 或业务配置中不属于目录迁移残留，除非用户要求改服务名。

## 脚手架生成规则

确认只补齐目录和基础入口时，使用 `scripts/apply_scaffold.py`。该脚本必须带 `--confirmed` 才能写入，例如：

```bash
scripts/apply_scaffold.py \
  --root /path/to/tm-defect \
  --confirmed-root tm-defect \
  --agent codex \
  --system-code tm-defect \
  --with-server server/tm-defect-server \
  --with-web web/tm-defect-ui \
  --confirmed
```

执行约束：

- 不覆盖已存在文件。
- `--confirmed-root` 必须与用户确认的业务系统目录一致，可传目录名 `tm-defect` 或完整路径 `/path/to/tm-defect`。
- `--system-code` 必须显式传入用户确认后的值，禁止默认使用目录名替代用户确认。
- `server/`、`web/` 只有在用户确认目标目录后才创建。
- `docs/context/` 只有在用户确认需要长期上下文时才通过 `--include-context` 创建。
- `AGENTS.md` 和 `rule-profile.yaml` 只在不存在时生成最小生产入口。

## 输出格式

审计类任务按以下结构输出：

```text
结论:
完整项:
缺失项:
需确认项:
建议迁移目标:
下一步:
```

执行完成后按以下结构输出：

```text
执行结果:
目录结果:
迁移清单完成情况:
验证结果:
剩余风险/待确认:
```

措辞保持中文、生产级、简洁可执行。
