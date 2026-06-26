# ctj-delivery-workflow 验收检查

本文件定义 `ctj-delivery-workflow` 安装后验收与项目接入验收。验收只做只读检查，不安装依赖、不修改项目文件、不提交、不推送。

## 快速验证

- 安装验收：`检查 ctj-delivery-workflow 安装状态。`
- 项目接入验收：`检查 ctj-delivery-workflow 项目接入状态。`

## 验收分层

### 安装验收

目标：确认 `ctj-delivery-workflow` 技能包自身完整，并确认流程路由依赖的技能可用。

技能包必须包含：

- `SKILL.md`
- `references/entry-prompts.md`
- `references/acceptance-check.md`
- `references/routing.md`
- `references/stage-gates.md`
- `scripts/check-acceptance`（必须存在且可执行）
- `agents/openai.yaml`

P0 必须依赖技能：

- `ce-brainstorm`
- `ce-plan`
- `ce-work`
- `ce-code-review`
- `ce-compound`
- `ce-sessions`
- `ce-debug`
- `ce-ideate`
- `ce-commit-push-pr`
- `ce-compound-refresh`

P1 建议依赖技能：

- `test-driven-development`
- `systematic-debugging`
- `verification-before-completion`
- `receiving-code-review`
- `finishing-a-development-branch`

### 项目接入验收

目标：确认当前项目是否提供 `ctj-delivery-workflow` 执行项目规则所需的规则入口。

建议存在：

- `AGENTS.md`
- `docs/process/dev-constraints.md`
- `docs/process/testing-rules.md`
- `docs/process/document-rules.md`

这些文件属于项目侧规则输入，不属于技能安装依赖。缺失时技能仍可运行，但只能按通用流程或较弱的项目门禁执行。

<!-- @AI-Begin C5tL8 20260611 Codex -->
生产推广验收还必须确认技能包自身已接入 DevOps 工作项与提交门禁：

- `SKILL.md` 声明首轮输出包含 `DevOps工作项`
- `routing.md` 声明任务类型与 `taskID` / `bugID` 映射
- `stage-gates.md` 声明 `DevOps 工作项门禁`
- `stage-gates.md` 声明缺少有效工作项时不得进入 `ce-work`
- `stage-gates.md` 将 `DevOps 工作项门禁` 与 `提交参数门禁` 拆分，且明确 `-h` / `-s` 仅在代码提交阶段生效
- `stage-gates.md` 声明 `scrum -e` 必须与当前工作项一致，`-h` 必须大于 `0` 且允许小数，`-s` 必须在 `0` 到 `100` 范围内
- `entry-prompts.md` 支持 `#taskID:<纯数字>` / `#bugID:<纯数字>` 简写
- `entry-prompts.md` 的联调、评审、收尾和沉淀模板携带工作项简写；实际生成提示词只保留当前有效的一种工作项及其真实数字
- `entry-prompts.md` 中除“收尾并准备 PR / 提交准备”提示词外，其他提示词不得出现 `-h` / `-s`
- `entry-prompts.md` 声明评审修复返回 `ce-work` 时重新核对有效工作项
- `agents/openai.yaml` 不再出现“固定六字段”，并包含 DevOps 工作项、`ce-work` 前置门禁和下一步提示词工作项继承规则
<!-- @AI-End C5tL8 20260611 Codex -->

## 状态规则

- `FAIL`：技能包文件缺失，或任一 P0 必须依赖技能缺失。
- `WARN`：P0 齐全，但 P1 技能缺失、项目接入文件缺失，或技能包 DevOps 工作项 / 提交门禁缺失。普通模式返回成功以便本地诊断，`--strict-roots` 模式返回非零以阻断 CI。
- `PASS`：技能包完整、P0 齐全、P1 齐全、项目接入文件齐全。

## 验收失败处理与缺依赖补装指引

当验收结果出现 `MISS`、`WARN` 或 `FAIL` 时，按缺失类型处理技能包、依赖技能或项目接入文件。

### 技能包文件缺失

说明：`missing_package_files` 不为 `none` 时，表示当前 `ctj-delivery-workflow` 技能包不完整，或 `scripts/check-acceptance` 不可执行。

- 典型现象：`SKILL.md`、`references/*`、`agents/openai.yaml` 或 `scripts/check-acceptance` 出现 `MISS`
- 处理原则：重新同步或安装 `ctj-delivery-workflow` 技能包，并确认脚本具备可执行权限

### 缺少 `ce-*` 技能

说明：`ce-brainstorm`、`ce-plan`、`ce-work`、`ce-code-review`、`ce-compound` 等来自 Compound Engineering Plugin。

- 官方仓库：[compound-engineering-plugin](https://github.com/EveryInc/compound-engineering-plugin)
- 典型现象：`missing_required_skills` 中出现 `ce-*`
- 处理原则：先安装 Compound Engineering Plugin，再重新执行验收

示例安装方式（仅以 opencode 为例，其他工具按对应技能根安装）：

```bash
bunx @every-env/compound-plugin install compound-engineering --to opencode
```

### 缺少 Superpowers 技能

说明：`test-driven-development`、`systematic-debugging`、`verification-before-completion`、`receiving-code-review`、`finishing-a-development-branch` 等来自 Superpowers。

- 官方仓库：[superpowers](https://github.com/obra/superpowers)
- 典型现象：`missing_recommended_skills` 中出现上述方法类技能
- 处理原则：先安装 Superpowers，再重新执行验收

示例安装方式（仅以 opencode 为例，其他工具按对应技能根安装）：

```text
Fetch and follow instructions from
https://raw.githubusercontent.com/obra/superpowers/refs/heads/main/.opencode/INSTALL.md
```

### 安装路径与根目录说明

- 当前技能默认优先检查项目技能根，例如 `.codex/skills`
- 非严格模式下，会按当前 agent 自动追加全局根：`~/.<agent>/skills`、`~/.<agent>/superpowers/skills`、`~/.<agent>/rules`
- Codex、Qoder、Cursor、trae-cn 等工具推广时，验收以实际安装的技能根为准，例如 `~/.codex/skills`、`~/.qoder/skills` 或项目内 `.codex/skills`
- 若依赖安装在其他工具目录，必须显式传入 `--extra-skill-root <path>`
- 若要验证目标环境是否真正自包含，使用 `--strict-roots`

补装完成后，重新执行：

- 安装验收：`scripts/check-acceptance --no-project`
- 项目接入验收：`scripts/check-acceptance --project-root <当前项目根目录>`

## 检查脚本

运行：

```bash
scripts/check-acceptance
```

常用参数：

- `--skills-root <path>`：指定主技能根目录，例如项目 `.codex/skills`。
- `--extra-skill-root <path>`：额外指定一个明确的技能根目录；可重复传入多个，不再自动猜本机工具目录。
- `--project-root <path>`：指定项目根目录；未指定时优先使用当前 Git 根目录。
- `--no-project`：只做安装验收，不检查项目接入。
- `--strict-roots`：严格模式，只检查 `--skills-root` 与显式传入的 `--extra-skill-root`，适用于 CI、目标环境验收或排查依赖来源。

默认本机模式会根据当前技能所在工具目录动态识别 `.<agent>/skills` 形式的 agent 名称，例如 `codex`、`qoder`、`cursor`、`trae-cn` 或其他新工具，并只追加当前 agent 自己的全局技能根：`~/.<agent>/skills`、`~/.<agent>/superpowers/skills`、`~/.<agent>/rules`。识别结果为 `unknown` 时不自动追加任何全局根；跨工具复用依赖时必须显式传入 `--extra-skill-root`。需要验证目标环境真实自包含能力时，使用 `--strict-roots` 并显式提供所有允许的技能根。

脚本输出缺失清单，供后续安装或项目规则补齐使用。
