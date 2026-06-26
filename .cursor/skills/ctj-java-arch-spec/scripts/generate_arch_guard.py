#!/usr/bin/env python3
"""根据 JSON 映射文件生成 ArchUnit 静态架构规范测试骨架。"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from string import Template


TEMPLATE = Template(
    """package ${package_name};

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

class JavaStaticSpecificationTest {
    private final JavaClasses classes = new ClassFileImporter().importPackages(${base_packages});

    @Test
    void interfaceLayerMustNotAccessPersistence() {
        noClasses().that().resideInAnyPackage(${interface_packages})
            .should().dependOnClassesThat().resideInAnyPackage(${infrastructure_packages})
            .because("C05 禁止接口层直接访问持久化实现")
            .check(classes);
    }

    @Test
    void domainMustStayTechnologyIndependent() {
        noClasses().that().resideInAnyPackage(${domain_packages})
            .should().dependOnClassesThat().resideInAnyPackage(${forbidden_for_domain})
            .because("C02 和 C04 要求依赖单向且领域逻辑保持纯净")
            .check(classes);
    }

    @Test
    void packagesMustNotCycle() {
        slices().matching("${cycle_pattern}")
            .should().beFreeOfCycles()
            .because("C07 禁止包和模块循环依赖")
            .check(classes);
    }
${module_boundary_rules}
}
"""
)


MODULE_BOUNDARY_TEMPLATE = Template(
    """

    @Test
    void ${method_name}InternalPackagesMustNotBeAccessedByOtherModules() {
        noClasses().that().resideInAnyPackage(${other_module_base_packages})
            .should().dependOnClassesThat().resideInAnyPackage(${internal_packages})
            .because("C06 禁止跨模块直接依赖其他模块内部实现")
            .check(classes);
    }
"""
)


def java_args(values: list[str]) -> str:
    if not values:
        raise ValueError("包匹配列表不能为空")
    return ", ".join(json.dumps(value) for value in values)


def require_layers(layers: dict[str, list[str]]) -> None:
    required = ["interface", "domain", "infrastructure"]
    missing = [name for name in required if not layers.get(name)]
    if missing:
        raise ValueError(f"映射文件缺少必要层配置: {', '.join(missing)}")


def method_suffix(name: str) -> str:
    cleaned = "".join(ch if ch.isalnum() else " " for ch in name)
    parts = cleaned.split()
    if not parts:
        return "Module"
    first, *rest = parts
    suffix = first[:1].lower() + first[1:] + "".join(part[:1].upper() + part[1:] for part in rest)
    if not suffix[0].isalpha() and suffix[0] != "_":
        return f"module{suffix[:1].upper()}{suffix[1:]}"
    return suffix


def module_boundary_rules(modules: list[dict[str, object]]) -> str:
    rules: list[str] = []
    for module in modules:
        name = str(module.get("name") or "module")
        base_package = str(module.get("base") or "").strip()
        internal_packages = list(module.get("internal") or [])
        if not internal_packages:
            continue
        if not base_package:
            raise ValueError(f"模块 {name} 配置了 internal，但缺少 base")
        other_module_bases = [
            str(other.get("base")).strip()
            for other in modules
            if other is not module and str(other.get("base") or "").strip()
        ]
        if not other_module_bases:
            continue
        rules.append(
            MODULE_BOUNDARY_TEMPLATE.substitute(
                method_name=method_suffix(name),
                other_module_base_packages=java_args(other_module_bases),
                internal_packages=java_args(internal_packages),
            )
        )
    return "".join(rules)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mapping", type=Path, help="JSON 映射文件")
    parser.add_argument("--out", type=Path, required=True, help="输出 Java 测试文件")
    args = parser.parse_args()

    data = json.loads(args.mapping.read_text(encoding="utf-8"))
    layers = data["layers"]
    require_layers(layers)
    package_name = data.get("package", "com.company.archtest")
    base_packages = data.get("basePackages") or data.get("base_packages")
    if not base_packages:
        raise ValueError("映射文件必须定义 basePackages")

    interface_packages = layers.get("interface", [])
    domain_packages = layers.get("domain", [])
    infrastructure_packages = layers.get("infrastructure", [])
    forbidden_for_domain = layers.get("interface", []) + infrastructure_packages
    modules = list(data.get("modules") or [])

    first_base = base_packages[0].rstrip(".")
    cycle_pattern = data.get("cyclePattern") or f"{first_base}.(*).."

    output = TEMPLATE.substitute(
        package_name=package_name,
        base_packages=java_args(base_packages),
        interface_packages=java_args(interface_packages),
        domain_packages=java_args(domain_packages),
        infrastructure_packages=java_args(infrastructure_packages),
        forbidden_for_domain=java_args(forbidden_for_domain),
        cycle_pattern=cycle_pattern,
        module_boundary_rules=module_boundary_rules(modules),
    )

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(output, encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
