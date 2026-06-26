#!/usr/bin/env python3
import argparse
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def parse_move(value):
    if ":" not in value:
        raise argparse.ArgumentTypeError("迁移项必须使用 source:target 格式")
    source, target = value.rsplit(":", 1)
    if not source or not target:
        raise argparse.ArgumentTypeError("source 和 target 不能为空")
    return source, target


def validate_root(root):
    if not root.exists():
        raise ValueError(f"工作空间根目录不存在: {root}")
    if not root.is_dir():
        raise ValueError(f"工作空间根路径不是目录: {root}")


def normalize_target(root, value):
    path = Path(value)
    if path.is_absolute():
        try:
            return str(path.resolve().relative_to(root))
        except ValueError:
            raise ValueError(f"目标路径必须位于工作空间根目录内: {path}")
    try:
        return str((root / path).resolve().relative_to(root))
    except ValueError:
        raise ValueError(f"目标路径必须位于工作空间根目录内: {path}")


def source_path(root, value):
    path = Path(value)
    return path if path.is_absolute() else root / path


def is_remote_source(value):
    return (
        value.startswith("git@")
        or value.startswith("http://")
        or value.startswith("https://")
        or value.startswith("ssh://")
    )


def find_parent_relative_path(pom_path):
    try:
        tree = ET.parse(pom_path)
        root = tree.getroot()
        namespace = ""
        if root.tag.startswith("{"):
            namespace = root.tag.split("}", 1)[0] + "}"
        node = root.find(f"{namespace}parent/{namespace}relativePath")
        if node is not None and node.text:
            return node.text.strip()
    except ET.ParseError:
        pass
    text = pom_path.read_text(encoding="utf-8", errors="ignore")
    match = re.search(r"<relativePath>\s*([^<]+?)\s*</relativePath>", text)
    return match.group(1).strip() if match else ""


def expected_parent_relative_path(root, target_rel):
    target_dir = root / target_rel
    return Path(os.path.relpath(root / "pom.xml", target_dir)).as_posix()


def has_parent_aggregator_pom(root):
    return (root / "pom.xml").exists()


def build_maven_checks(root, source, target, source_exists, target_valid):
    if not target_valid or is_remote_source(source):
        return []
    current_source_path = source_path(root, source)
    source_pom = current_source_path / "pom.xml"
    if not source_exists or not source_pom.exists():
        return []

    current_relative_path = find_parent_relative_path(source_pom)
    if not has_parent_aggregator_pom(root):
        checks = [
            {
                "type": "standalone_maven_project",
                "file": f"{target}/pom.xml",
                "required": "未发现父级聚合 pom.xml；不新增父 <module>，不强制新增 parent.relativePath",
                "current": current_relative_path or "未配置",
                "status": "not_applicable",
            }
        ]
        if (root / ".gitmodules").exists():
            checks.append(
                {
                    "type": "gitmodules_path",
                    "file": ".gitmodules",
                    "required": f"path = {target}",
                    "current_old": f"path = {source}",
                    "status": "must_update",
                }
            )
        return checks

    expected_relative_path = expected_parent_relative_path(root, target)
    checks = [
        {
            "type": "parent_module_path",
            "file": "pom.xml",
            "required": f"<module>{target}</module>",
            "current_old": f"<module>{source}</module>",
            "status": "must_update",
        },
        {
            "type": "child_parent_relativePath",
            "file": f"{target}/pom.xml",
            "required": f"<relativePath>{expected_relative_path}</relativePath>",
            "current": current_relative_path or "未配置",
            "status": "ok" if current_relative_path == expected_relative_path else "must_update",
        },
    ]
    if (root / ".gitmodules").exists():
        checks.append(
            {
                "type": "gitmodules_path",
                "file": ".gitmodules",
                "required": f"path = {target}",
                "current_old": f"path = {source}",
                "status": "must_update",
            }
        )
    return checks


def build_plan(root, moves):
    validate_root(root)
    planned = []
    problems = []
    for source, target in moves:
        remote_source = is_remote_source(source)
        current_source_path = None if remote_source else source_path(root, source)
        target_valid = True
        try:
            normalized_target = normalize_target(root, target)
        except ValueError as exc:
            problems.append(str(exc))
            normalized_target = target
            target_valid = False
        target_path = root / normalized_target if target_valid else None
        target_exists = target_path.exists() if target_path else False
        source_exists = False if remote_source else current_source_path.exists()
        if not target_valid:
            action = "invalid_target"
        elif remote_source and not target_exists:
            action = "clone_or_add_submodule"
        elif source_exists and not target_exists:
            action = "move"
        else:
            action = "needs_review"
        planned.append(
            {
                "source": source,
                "target": normalized_target,
                "source_type": "remote_git" if remote_source else "filesystem",
                "source_exists": source_exists,
                "target_exists": target_exists,
                "action": action,
                "maven_checks": build_maven_checks(root, source, normalized_target, source_exists, target_valid),
            }
        )
    return {"root": str(root), "moves": planned, "problems": problems}


def print_markdown(plan):
    print("迁移计划:")
    print(f"- 工作空间根目录: {plan['root']}")
    print("\n迁移清单:")
    if not plan["moves"]:
        print("- 未提供迁移项。请让用户明确反馈要迁移的源目录和目标目录。")
    for item in plan["moves"]:
        print(f"- {item['source']} -> {item['target']} | 来源: {item['source_type']} | 源存在: {item['source_exists']} | 目标存在: {item['target_exists']} | 动作: {item['action']}")

    print("\n影响面检查:")
    has_checks = False
    for item in plan["moves"]:
        for check in item["maven_checks"]:
            has_checks = True
            current = f" | 当前: {check['current']}" if "current" in check else ""
            current_old = f" | 旧值: {check['current_old']}" if "current_old" in check else ""
            print(f"- {item['source']} -> {item['target']} | {check['type']} | {check['file']} | 必须: {check['required']}{current}{current_old} | 状态: {check['status']}")
    if not has_checks:
        print("- 未发现需自动提示的 Maven POM 关系；远程前端来源按子模块/克隆路径单独确认。")
    print("\n问题:")
    if plan["problems"]:
        for problem in plan["problems"]:
            print(f"- {problem}")
    else:
        print("- 无")
    print("\n确认门禁:")
    print("- 该脚本只生成迁移计划，不执行移动。用户确认目标目录后，才能执行迁移或脚手架生成。")
    print("- 有父级聚合 pom.xml 时，后端 Maven 模块迁移必须同步完成父 pom.xml <module>、子 pom.xml parent.relativePath、.gitmodules path，并用 Maven 命令验证。")
    print("- 无父级聚合 pom.xml 时，不新增父 <module> 或 parent.relativePath；只验证子工程 pom.xml、Git 状态和目录结构。")


def main():
    parser = argparse.ArgumentParser(description="生成 CTJ AI 工作空间迁移计划，不执行移动。")
    parser.add_argument("--root", required=True, help="业务系统工作空间根目录。")
    parser.add_argument("--move", action="append", type=parse_move, default=[], help="迁移项，格式 source:target，可重复。")
    parser.add_argument("--format", default="markdown", choices=["markdown", "json"], help="输出格式。")
    args = parser.parse_args()

    try:
        plan = build_plan(Path(args.root).resolve(), args.move)
    except ValueError as exc:
        print(f"错误: {exc}", file=sys.stderr)
        sys.exit(2)

    if args.format == "json":
        print(json.dumps(plan, ensure_ascii=False, indent=2))
    else:
        print_markdown(plan)
    if plan["problems"]:
        sys.exit(4)


if __name__ == "__main__":
    main()
