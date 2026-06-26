# CTJ AI 工作空间结构规范

该文件作为技能内置规范引用。项目内真实规范可能位于 `docs/process/ctj-ai-workspace-structure.md`；当两者同时存在时，项目内规范优先。

## 核心原则

- 业务系统以 `<system-code>/` 作为 AI 工作空间根目录。
- 业务交付文档统一放在 `<system-code>/docs/`。
- 可被工具识别的规则放在 `.<tool>/` 或等价工具目录中，例如 `.codex/`、`.qoder/`、`.cursor/`。
- `docs/` 存放交付文档、过程文档、方案沉淀和长期上下文。只有被 `AGENTS.md`、规则映射或流程技能显式引用的文档才参与执行。
- 后端源码放在 `server/<server-module>/`。
- 前端源码放在 `web/<web-app>/`。
- `server/` 和 `web/` 只是角色分组层，不直接承载源码。
- 只有后端或只有前端的项目，不需要创建空的另一侧目录。
- `docs/context/` 是可选目录，仅在存在长期架构背景、领域模型、集成关系或 ADR 时创建。

## 必需或条件目录

```text
<system-code>/
├── AGENTS.md
├── .<tool>/
│   ├── rule-profile.yaml
│   ├── rules/
│   └── skills/
├── docs/
│   ├── requirements/
│   ├── plans/
│   ├── designs/
│   ├── test-cases/
│   │   ├── dev/
│   │   └── qa/
│   ├── solutions/
│   │   ├── api/
│   │   ├── database/
│   │   ├── patterns/
│   │   └── troubleshooting/
│   └── context/
├── server/
│   └── <server-module>/
└── web/
    └── <web-app>/
```

`AGENTS.md` 和 `docs/` 是业务系统工作空间必需项。详细文档子目录在交付生命周期需要或用户确认标准脚手架时创建。`docs/context/`、`server/` 和 `web/` 是条件目录。

## AGENTS.md 前置块

使用前置块声明：

- 子系统目录职责
- 规则继承关系
- 冲突时采用更严格约束
- 保留现有生产级规则正文

除非用户明确批准，不改写现有生产级 `AGENTS.md` 或 `agent.md` 的语义。

## 迁移确认要求

目录迁移不能只按默认建议执行。必须先让用户确认源路径和目标路径：

- 业务系统目录本身必须先确认，例如用户明确认可 `tm-defect` 是本次工作空间根目录。
- 后端目标通常建议为 `server/<system-code>-server`，但以用户确认为准。
- 前端目标通常建议为 `web/<system-code>-ui`，但以用户确认为准。
- 用户确认前，只输出迁移计划和影响面，不执行文件移动。
- 用户确认后，执行结果必须回报目录结果、迁移清单完成情况、验证结果和剩余风险。
