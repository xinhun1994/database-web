#!/usr/bin/env python3
"""校验 CTJ Skill 元数据、命名、关键文件和生产级输出契约。"""

from __future__ import annotations

import argparse
import re
from pathlib import Path

import yaml


VALID_SECTORS = {"gfmis", "ele", "pb", "perm", "evasp", "gdmcb", "eacc", "hi", "tm", "agency"}
REQUIRED_FILES = [
    "SKILL.md",
    "agents/openai.yaml",
    "references/specification-v1.md",
    "references/rule-model.md",
    "references/guard-test-patterns.md",
    "references/baseline-policy.md",
]
REQUIRED_SKILL_PHRASES = [
    "最小扫描基线",
    "生产级审查输出契约",
    "扫描结论",
    "优先级",
    "红线项",
    "治理项",
    "验证证据",
    "阻断判断",
]
REQUIRED_REPORT_FIELDS = [
    "summary:",
    "conclusion:",
    "priority:",
    "display_level:",
    "blocking:",
    "baseline_status:",
    "impact:",
    "acceptance:",
]
REPORT_SUMMARY_FIELDS = {
    "conclusion",
    "blocking",
    "scope",
    "red_line_count",
    "governance_count",
    "new_red_line_count",
    "baseline_red_line_count",
}
REPORT_VIOLATION_FIELDS = {
    "rule",
    "severity",
    "display_level",
    "priority",
    "status",
    "baseline_status",
    "blocking",
    "module",
    "source",
    "target",
    "evidence",
    "impact",
    "remediation",
    "acceptance",
    "owner",
    "first_seen",
}
REQUIRED_OPENAI_TERMS = [
    "Java架构review",
    "红线扫描",
    "优先级",
]
FORBIDDEN_PATTERNS = [
    "java-static-" + "specification",
    "Architecture" + "Con" + "stitution",
    "Consti" + "tution",
    "宪" + "法",
]


def load_frontmatter(skill_md: Path) -> dict[str, object]:
    text = skill_md.read_text(encoding="utf-8")
    match = re.match(r"^---\n(.*?)\n---", text, re.DOTALL)
    if not match:
        raise ValueError("SKILL.md 缺少 YAML frontmatter")
    data = yaml.safe_load(match.group(1))
    if not isinstance(data, dict):
        raise ValueError("SKILL.md frontmatter 必须是 YAML 对象")
    return data


def validate_name(name: str) -> None:
    if not re.fullmatch(r"ctj-[a-z0-9]+(?:-[a-z0-9]+)*", name):
        raise ValueError(f"name 不符合 ctj-* 小写中划线规范: {name}")
    if len(name) < 8 or len(name) > 64:
        raise ValueError(f"name 长度必须在 8 到 64 字符之间: {len(name)}")

    parts = name.split("-")
    if len(parts) < 4:
        raise ValueError("name 应符合 ctj-{sector?}-{type}-{name}，至少包含 type 和 name")
    if parts[1] in VALID_SECTORS and len(parts) < 5:
        raise ValueError("板块级 name 应符合 ctj-{sector}-{type}-{name}")


def validate_required_files(skill_dir: Path) -> None:
    missing = [path for path in REQUIRED_FILES if not (skill_dir / path).exists()]
    if missing:
        raise ValueError("缺少必要文件: " + ", ".join(missing))


def validate_no_forbidden_text(skill_dir: Path) -> None:
    hits: list[str] = []
    for path in skill_dir.rglob("*"):
        if not path.is_file() or path.suffix in {".pyc", ".class"}:
            continue
        if path.name == "validate_ctj_skill.py":
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for pattern in FORBIDDEN_PATTERNS:
            if pattern in text:
                hits.append(f"{path.relative_to(skill_dir)}: {pattern}")
    if hits:
        raise ValueError("存在旧命名或禁用术语残留: " + "; ".join(hits))


def validate_contains(path: Path, required: list[str], label: str) -> None:
    text = path.read_text(encoding="utf-8")
    missing = [item for item in required if item not in text]
    if missing:
        raise ValueError(f"{label} 缺少生产级契约字段: " + ", ".join(missing))


def load_report_example(rule_model: Path) -> dict[str, object]:
    text = rule_model.read_text(encoding="utf-8")
    match = re.search(r"## 扫描报告格式.*?```yaml\n(.*?)\n```", text, re.DOTALL)
    if not match:
        raise ValueError("rule-model.md 缺少扫描报告格式 YAML 示例")
    data = yaml.safe_load(match.group(1))
    if not isinstance(data, dict):
        raise ValueError("扫描报告 YAML 示例必须是对象")
    return data


def validate_report_example(rule_model: Path) -> None:
    data = load_report_example(rule_model)

    summary = data.get("summary")
    if not isinstance(summary, dict):
        raise ValueError("扫描报告 YAML 示例缺少 summary 对象")
    missing_summary = REPORT_SUMMARY_FIELDS - set(summary)
    if missing_summary:
        raise ValueError("summary 缺少字段: " + ", ".join(sorted(missing_summary)))

    violations = data.get("violations")
    if not isinstance(violations, list) or not violations:
        raise ValueError("扫描报告 YAML 示例缺少非空 violations 列表")
    first_violation = violations[0]
    if not isinstance(first_violation, dict):
        raise ValueError("violations 条目必须是对象")
    missing_violation = REPORT_VIOLATION_FIELDS - set(first_violation)
    if missing_violation:
        raise ValueError("violations 条目缺少字段: " + ", ".join(sorted(missing_violation)))

    legacy_fields = {"displayLevel", "baselineStatus"} & set(first_violation)
    if legacy_fields:
        raise ValueError("扫描报告字段必须使用 snake_case，发现旧字段: " + ", ".join(sorted(legacy_fields)))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("skill_dir", type=Path, help="Skill 目录")
    args = parser.parse_args()

    skill_dir = args.skill_dir
    data = load_frontmatter(skill_dir / "SKILL.md")
    allowed_keys = {"name", "description", "version"}
    extra_keys = set(data) - allowed_keys
    if extra_keys:
        raise ValueError("frontmatter 仅允许 name/description/version，发现: " + ", ".join(sorted(extra_keys)))

    name = data.get("name")
    if not isinstance(name, str):
        raise ValueError("name 必须是字符串")
    validate_name(name)

    description = data.get("description")
    if not isinstance(description, str) or len(description.strip()) < 20:
        raise ValueError("description 必须存在且足够说明用途")

    version = data.get("version")
    if not isinstance(version, str) or not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise ValueError("version 必须符合 x.y.z 格式")

    if skill_dir.name != name:
        raise ValueError(f"目录名必须与 name 一致: {skill_dir.name} != {name}")

    validate_required_files(skill_dir)
    validate_no_forbidden_text(skill_dir)
    validate_contains(skill_dir / "SKILL.md", REQUIRED_SKILL_PHRASES, "SKILL.md")
    validate_contains(skill_dir / "references" / "rule-model.md", REQUIRED_REPORT_FIELDS, "rule-model.md")
    validate_report_example(skill_dir / "references" / "rule-model.md")
    validate_contains(skill_dir / "agents" / "openai.yaml", REQUIRED_OPENAI_TERMS, "agents/openai.yaml")
    print("CTJ skill is valid!")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
