#!/usr/bin/env python3
import argparse
import sys
from pathlib import Path


TOOL_DIRS = {
    "codex": ".codex",
    "qoder": ".qoder",
    "cursor": ".cursor",
}

DOC_DIRS = [
    "docs/requirements",
    "docs/plans",
    "docs/designs",
    "docs/test-cases/dev",
    "docs/test-cases/qa",
    "docs/solutions/api",
    "docs/solutions/database",
    "docs/solutions/patterns",
    "docs/solutions/troubleshooting",
]


AGENTS_TEMPLATE = """# {system_code} 子系统规则入口

## 子系统目录约定

- `docs/`：业务交付文档和经验沉淀。
- `server/`：后端源码集合；真实工程按 `server/<server-module>/` 分层；无后端时不创建。
- `web/`：前端源码集合；真实工程按 `web/<web-app>/` 分层；无前端时不创建。
- `docs/context/`：可选长期上下文；没有长期背景材料时不创建。

## 规则继承

- 本子系统继承上层 `AGENTS.md`、`docs/process/*.md` 和当前工具规则目录。
- 多层规则冲突时采用更严格约束。
- 子系统覆盖上层规则时必须写明范围、原因和审批来源。

## 现有规则正文

当前子系统未发现独立生产级 `AGENTS.md` 或 `agent.md` 正文，默认使用上层项目规则。
"""


RULE_PROFILE_TEMPLATE = """version: 1
project: {system_code}
tool: {agent}
description: {system_code} project-level {agent} rule profile.
rules:
  project_entry_rule:
    source: AGENTS.md
    target: AGENTS.md
    trigger: always_on
  ai_code_gen_mark:
    path: rules/aiCodeGenMark.md
    trigger: always_on
    alwaysApply: true
"""


def validate_root(root):
    if not root.exists():
        raise ValueError(f"工作空间根目录不存在: {root}")
    if not root.is_dir():
        raise ValueError(f"工作空间根路径不是目录: {root}")


def normalize_rel(root, value, label):
    path = Path(value)
    candidate = path.resolve() if path.is_absolute() else (root / path).resolve()
    try:
        return str(candidate.relative_to(root))
    except ValueError:
        raise ValueError(f"{label} 必须位于工作空间根目录内: {value}")


def validate_confirmed_root(root, confirmed_root):
    if not confirmed_root:
        raise ValueError("缺少用户确认的业务系统目录。请传 --confirmed-root <目录名或完整路径>")
    if confirmed_root == root.name:
        return
    candidate = Path(confirmed_root)
    if candidate.is_absolute() and candidate.resolve() == root:
        return
    raise ValueError(f"用户确认的业务系统目录与实际 --root 不一致: confirmed={confirmed_root}, root={root}")


def write_if_missing(path, content):
    if path.exists():
        return "已存在"
    path.write_text(content, encoding="utf-8")
    return "已创建"


def ensure_dir(path):
    existed = path.exists()
    path.mkdir(parents=True, exist_ok=True)
    return "已存在" if existed else "已创建"


def main():
    parser = argparse.ArgumentParser(description="确认后生成 CTJ AI 工作空间基础脚手架。")
    parser.add_argument("--root", required=True, help="业务系统工作空间根目录。")
    parser.add_argument("--confirmed-root", help="用户明确反馈确认的业务系统目录名或完整路径。")
    parser.add_argument("--agent", required=True, choices=["codex", "qoder", "cursor"], help="要生成的工具目录。")
    parser.add_argument("--system-code", required=True, help="用户明确确认后的业务系统编码，例如 tm-defect。")
    parser.add_argument("--include-context", action="store_true", help="确认需要长期上下文时创建 docs/context。")
    parser.add_argument("--with-server", help="确认后的后端目录，例如 server/tm-defect-server。")
    parser.add_argument("--with-web", help="确认后的前端目录，例如 web/tm-defect-ui。")
    parser.add_argument("--confirmed", action="store_true", help="用户已明确确认后才允许写入。")
    args = parser.parse_args()

    if not args.confirmed:
        print("错误: 缺少 --confirmed。必须先获得用户确认后才能生成目录。", file=sys.stderr)
        sys.exit(3)

    root = Path(args.root).resolve()
    try:
        validate_root(root)
        validate_confirmed_root(root, args.confirmed_root)
    except ValueError as exc:
        print(f"错误: {exc}", file=sys.stderr)
        sys.exit(2)

    system_code = args.system_code.strip()
    if not system_code:
        print("错误: --system-code 不能为空。必须先确认调整后的 <system-code>/。", file=sys.stderr)
        sys.exit(3)
    try:
        server_rel = normalize_rel(root, args.with_server, "后端目标目录") if args.with_server else None
        web_rel = normalize_rel(root, args.with_web, "前端目标目录") if args.with_web else None
    except ValueError as exc:
        print(f"错误: {exc}", file=sys.stderr)
        sys.exit(4)

    results = []

    for rel in DOC_DIRS:
        results.append((rel, ensure_dir(root / rel)))
    if args.include_context:
        results.append(("docs/context", ensure_dir(root / "docs/context")))

    if server_rel:
        results.append((server_rel, ensure_dir(root / server_rel)))
    if web_rel:
        results.append((web_rel, ensure_dir(root / web_rel)))

    tool_dir = root / TOOL_DIRS[args.agent]
    for rel in [tool_dir, tool_dir / "rules", tool_dir / "skills"]:
        results.append((str(rel.relative_to(root)), ensure_dir(rel)))
    results.append((str((tool_dir / "rule-profile.yaml").relative_to(root)), write_if_missing(tool_dir / "rule-profile.yaml", RULE_PROFILE_TEMPLATE.format(system_code=system_code, agent=args.agent))))
    results.append(("AGENTS.md", write_if_missing(root / "AGENTS.md", AGENTS_TEMPLATE.format(system_code=system_code))))

    print("执行结果:")
    for rel, status in results:
        print(f"- {rel}: {status}")
    print("\n验证结果:")
    print("- 脚手架生成完成；未覆盖已存在文件。")


if __name__ == "__main__":
    main()
