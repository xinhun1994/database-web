# 架构守护测试模式

## 首选 Java 工具

Java 工程优先使用 ArchUnit。它适合写架构守护测试，可读性较好，能接入 CI，并且基于编译后的 class 分析依赖关系。

Maven 依赖：

```xml
<dependency>
  <groupId>com.tngtech.archunit</groupId>
  <artifactId>archunit-junit5</artifactId>
  <version>${archunit.version}</version>
  <scope>test</scope>
</dependency>
```

Gradle 依赖：

```gradle
testImplementation "com.tngtech.archunit:archunit-junit5:${archunitVersion}"
```

版本策略：优先使用公司统一依赖版本；若项目已有 ArchUnit，则沿用项目版本；若项目没有统一版本，再选择当前团队验证通过的稳定版本。

## 分层规则

生成或手写规则时，至少覆盖：

- 禁止接口层访问基础设施层。
- 禁止领域层访问接口层和基础设施层。
- 禁止 controller 依赖 repository、mapper、`JdbcTemplate`、MyBatis mapper、JPA repository。
- 禁止跨模块直接依赖其他模块的 internal、mapper、repository 等内部实现包。
- 禁止包切片出现循环依赖。

ArchUnit 起始模板：

```java
package com.company.archtest;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

class JavaStaticSpecificationTest {
    private final JavaClasses classes = new ClassFileImporter().importPackages("com.company");

    @Test
    void interfaceLayerMustNotAccessPersistence() {
        noClasses().that().resideInAnyPackage("..controller..", "..api..")
            .should().dependOnClassesThat().resideInAnyPackage("..mapper..", "..repository..", "..persistence..")
            .because("C05 禁止接口层直接访问持久化实现")
            .check(classes);
    }

    @Test
    void domainMustStayTechnologyIndependent() {
        noClasses().that().resideInAnyPackage("..domain..", "..biz..", "..model..")
            .should().dependOnClassesThat().resideInAnyPackage("..controller..", "..mapper..", "..repository..", "..persistence..")
            .because("C02 和 C04 要求依赖单向且领域逻辑保持纯净")
            .check(classes);
    }

    @Test
    void packagesMustNotCycle() {
        slices().matching("com.company.(*)..")
            .should().beFreeOfCycles()
            .because("C07 禁止包和模块循环依赖")
            .check(classes);
    }

    @Test
    void demoInternalPackagesMustNotBeAccessedByPaymentModule() {
        noClasses().that().resideInAnyPackage("com.company.payment..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "com.company.demo.internal..",
                "com.company.demo.mapper..",
                "com.company.demo.repository.."
            )
            .because("C06 禁止跨模块直接依赖其他模块内部实现")
            .check(classes);
    }
}
```

C06 模块边界规则应使用 `modules[].base` 判断“其他模块”。不要只用 `public + internal` 作为允许范围，否则同模块的 service/application/domain 访问本模块 internal 时会被误判。

## 历史基线策略

存量系统的 baseline、例外和 CI 阻断策略读取 `baseline-policy.md`。这里不重复定义，避免规则分叉。

## CI 门禁

推荐流程：

1. 编译测试类。
2. 运行 ArchUnit 架构测试。
3. 生成违规报告。
4. 与 baseline 对比。
5. 新增红线违规则失败。
6. 发布治理指标。

## ArchUnit 不足时的补充工具

以下规则通常需要额外工具：

- 方法长度或圈复杂度。
- 依赖注入数量。
- Maven 模块依赖图。
- 重复代码或大型静态工具依赖。

可补充使用 Checkstyle、PMD、SonarQube、jQAssistant 或基于 JavaParser 的自定义脚本。
