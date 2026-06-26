#!/usr/bin/env python3
import argparse
import json
import os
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

PLATFORM_MARKERS = [
    "docs/process",
    "docs/standards",
    "docs/templates",
]


def infer_agent(agent):
    if agent and agent != "auto":
        return agent, "参数指定"
    env_agent = os.environ.get("CTJ_AI_AGENT", "").strip().lower()
    if env_agent in TOOL_DIRS:
        return env_agent, "环境变量 CTJ_AI_AGENT"
    if os.environ.get("CODEX_HOME") or os.environ.get("CODEX_SANDBOX"):
        return "codex", "Codex 环境变量"
    return "codex", "默认回退"


def exists(root, rel):
    return (root / rel).exists()


def dir_has_entrypoint(path, names):
    if not path.exists() or not path.is_dir():
        return False
    return any((path / name).exists() for name in names)


def collect_modules(root, group, entrypoints):
    group_path = root / group
    if not group_path.exists():
        return []
    return [
        child.name
        for child in sorted(group_path.iterdir())
        if child.is_dir() and dir_has_entrypoint(child, entrypoints)
    ]


def validate_root(root):
    if not root.exists():
        raise ValueError(f"工作空间根目录不存在: {root}")
    if not root.is_dir():
        raise ValueError(f"工作空间根路径不是目录: {root}")


def detect_platform_root(root):
    has_platform_markers = any(exists(root, rel) for rel in PLATFORM_MARKERS)
    has_platform_pom = exists(root, "pom.xml") and any(
        (root / child).is_dir() and child.name.startswith("tm-")
        for child in root.iterdir()
    )
    has_child_workspaces = [
        child.name
        for child in sorted(root.iterdir())
        if child.is_dir() and exists(child, "AGENTS.md") and exists(child, "docs")
    ]
    return {
        "suspected": has_platform_markers or has_platform_pom,
        "markers": [rel for rel in PLATFORM_MARKERS if exists(root, rel)],
        "candidate_business_roots": has_child_workspaces,
    }


def strip_known_module_suffix(name):
    for suffix in ("-server", "-ui"):
        if name.endswith(suffix) and len(name) > len(suffix):
            return name[: -len(suffix)], suffix
    return name, ""


def detect_backend_module(root):
    return exists(root, "pom.xml") and exists(root, "src") and root.name.endswith("-server")


def detect_web_module(root):
    return exists(root, "package.json") and exists(root, "src") and root.name.endswith("-ui")


def find_standard_source(root):
    candidates = [
        root / "docs/process/ctj-ai-workspace-structure.md",
        root.parent / "docs/process/ctj-ai-workspace-structure.md",
    ]
    for candidate in candidates:
        if candidate.exists():
            return str(candidate)
    return "技能内置 references/structure-standard.md"


def build_report(root, agent):
    root = root.resolve()
    validate_root(root)
    system_code_candidate, stripped_suffix = strip_known_module_suffix(root.name)
    active_agent, agent_source = infer_agent(agent)
    tool_dir = TOOL_DIRS[active_agent]
    server_suggestion = f"server/{system_code_candidate}-server"
    web_suggestion = f"web/{system_code_candidate}-ui"
    platform_root = detect_platform_root(root)
    is_backend_module = detect_backend_module(root)
    is_web_module = detect_web_module(root)
    if platform_root["suspected"]:
        root_type = "suspected_platform_root"
    elif is_backend_module:
        root_type = "backend_module_candidate"
    elif is_web_module:
        root_type = "web_module_candidate"
    else:
        root_type = "business_system_root_candidate"

    adjusted_root_candidate = root if root_type == "business_system_root_candidate" else root.parent / system_code_candidate

    missing_docs = [rel for rel in DOC_DIRS if not exists(root, rel)]
    existing_tool_dirs = [d for d in TOOL_DIRS.values() if exists(root, d)]
    active_tool_missing = []
    for rel in [tool_dir, f"{tool_dir}/rule-profile.yaml", f"{tool_dir}/rules", f"{tool_dir}/skills"]:
        if not exists(root, rel):
            active_tool_missing.append(rel)

    server_modules = collect_modules(root, "server", ["pom.xml", "build.gradle", "src"])
    web_apps = collect_modules(root, "web", ["package.json", "src"])

    return {
        "root": str(root),
        "system_code_candidate": system_code_candidate,
        "system_code_source": f"由 {root.name} 去掉 {stripped_suffix} 后得到，待用户确认" if stripped_suffix else "由当前目录名得到，待用户确认",
        "adjusted_root_candidate": str(adjusted_root_candidate),
        "active_agent": active_agent,
        "active_agent_source": agent_source,
        "active_tool_dir": tool_dir,
        "standard_source": find_standard_source(root),
        "root_type": root_type,
        "platform_root": platform_root,
        "existing_tool_dirs": existing_tool_dirs,
        "required": {
            "AGENTS.md": exists(root, "AGENTS.md"),
            "docs": exists(root, "docs"),
        },
        "missing_docs": missing_docs,
        "active_tool_missing": active_tool_missing,
        "optional": {
            "docs/context": exists(root, "docs/context"),
        },
        "server": {
            "exists": exists(root, "server"),
            "modules": server_modules,
            "suggested_target": server_suggestion,
            "source_to_target": f"{root} -> {adjusted_root_candidate / server_suggestion}" if is_backend_module else "",
        },
        "web": {
            "exists": exists(root, "web"),
            "apps": web_apps,
            "suggested_target": web_suggestion,
            "source_to_target": f"{root} -> {adjusted_root_candidate / web_suggestion}" if is_web_module else "",
        },
        "confirmation_required_before_writes": [
            "用户确认的 <system-code> 和调整后的业务系统根目录名称或完整路径",
            "当前 agent 对应工具目录",
            "基于 <system-code> 的 server 目标目录名或完整目标路径",
            "基于 <system-code> 的 web 目标目录名或完整目标路径",
            "源路径到目标路径迁移清单",
            "是否创建可选 docs/context 目录",
        ],
    }


def print_markdown(report):
    print("结论:")
    if report["root_type"] == "suspected_platform_root":
        print("- 当前路径疑似平台根目录，不应直接按业务系统根目录生成 server/web 迁移建议。请先确认具体业务系统目录。")
        candidates = report["platform_root"]["candidate_business_roots"]
        if candidates:
            print(f"- 候选业务系统目录: {', '.join(candidates)}")
        return
    if report["root_type"] == "backend_module_candidate":
        print("- 当前路径疑似单后端工程，不应直接把目录名当作 <system-code> 写入。请先确认调整后的业务系统根目录。")
    elif report["root_type"] == "web_module_candidate":
        print("- 当前路径疑似单前端工程，不应直接把目录名当作 <system-code> 写入。请先确认调整后的业务系统根目录。")

    required_missing = [k for k, ok in report["required"].items() if not ok]
    if not required_missing and not report["missing_docs"] and not report["active_tool_missing"]:
        print("- 当前结构主干完整。")
    else:
        print("- 当前结构需要补齐，详见缺失项。")

    print("\n完整项:")
    for name, ok in report["required"].items():
        if ok:
            print(f"- {name}")
    if report["server"]["modules"]:
        print(f"- 后端模块: {', '.join(report['server']['modules'])}")
    if report["web"]["apps"]:
        print(f"- 前端应用: {', '.join(report['web']['apps'])}")
    if report["existing_tool_dirs"]:
        print(f"- 工具目录: {', '.join(report['existing_tool_dirs'])}")

    print("\n缺失项:")
    missing = required_missing + report["missing_docs"] + report["active_tool_missing"]
    if missing:
        for item in missing:
            print(f"- {item}")
    else:
        print("- 无")

    print("\n需确认项:")
    for item in report["confirmation_required_before_writes"]:
        print(f"- {item}")

    print("\n建议迁移目标:")
    print(f"- <system-code> 候选: {report['system_code_candidate']}（{report['system_code_source']}）")
    print(f"- 业务系统根候选: {report['adjusted_root_candidate']}")
    print(f"- 后端建议: {report['server']['suggested_target']}")
    print(f"- 前端建议: {report['web']['suggested_target']}")
    if report["server"]["source_to_target"]:
        print(f"- 后端迁移候选: {report['server']['source_to_target']}")
    if report["web"]["source_to_target"]:
        print(f"- 前端迁移候选: {report['web']['source_to_target']}")
    print(f"- 当前工具: {report['active_tool_dir']} ({report['active_agent']}，来源: {report['active_agent_source']})")
    print(f"- 规范来源: {report['standard_source']}")

    print("\n下一步:")
    print("- 请用户确认上述目标和迁移清单后，再创建或迁移目录。")


def main():
    parser = argparse.ArgumentParser(description="审计 CTJ AI 工作空间结构。")
    parser.add_argument("--root", required=True, help="业务系统工作空间根目录。")
    parser.add_argument("--agent", default="auto", choices=["auto", "codex", "qoder", "cursor"], help="当前 agent/tool。")
    parser.add_argument("--format", default="markdown", choices=["markdown", "json"], help="输出格式。")
    args = parser.parse_args()

    try:
        report = build_report(Path(args.root), args.agent)
    except ValueError as exc:
        print(f"错误: {exc}", file=sys.stderr)
        sys.exit(2)
    if args.format == "json":
        print(json.dumps(report, ensure_ascii=False, indent=2))
    else:
        print_markdown(report)


if __name__ == "__main__":
    main()
