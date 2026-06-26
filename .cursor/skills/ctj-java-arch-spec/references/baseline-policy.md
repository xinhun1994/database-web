# 历史基线、例外与 CI 门禁策略

## 基本原则

存量工程先扫描、再治理，不对历史问题立即一刀切阻断。CI 必须阻断新增红线违规；历史红线违规进入 baseline 和季度治理计划。

## Baseline 文件

建议将 baseline 存放在工程内可审查路径，例如：

```text
architecture/baseline/ctj-java-arch-spec-baseline.json
```

推荐结构：

```json
{
  "system": "reimbursement-core",
  "version": "1.0",
  "createdAt": "2026-05-08",
  "ruleset": "ctj-java-arch-spec-v1",
  "violations": [
    {
      "fingerprint": "C05|com.company.demo.controller.OrderController|com.company.demo.mapper.OrderMapper",
      "rule": "C05",
      "severity": "red_line",
      "module": "demo",
      "source": "com.company.demo.controller.OrderController",
      "target": "com.company.demo.mapper.OrderMapper",
      "owner": "demo-team",
      "reason": "历史 controller 直连 mapper，已纳入治理",
      "createdAt": "2026-05-08",
      "expires": "2026-12-31"
    }
  ]
}
```

## 新增违规判断

使用稳定指纹判断是否为新增违规。推荐指纹字段：

```text
rule|source|target
```

当某条扫描结果的指纹不在 baseline 中，并且 `severity=red_line`，CI 应失败。

## 例外策略

例外不是允许规则，只是带期限的历史债务记录。每条例外必须包含：

- rule
- owner
- reason
- from 或 source
- to 或 target
- expires
- status

例外到期后仍存在时，CI 可以按公司策略失败或升级为高优先级治理问题。

## CI 输出

CI 至少输出：

- 新增红线违规数。
- 存量红线违规数。
- 已过期例外数。
- 治理项数量。
- 违规明细报告路径。

推荐失败条件：

```text
new_red_line_violation_count > 0
expired_exception_count > 0
```

如果团队处于试点期，可仅对 `new_red_line_violation_count > 0` 失败，对过期例外先报警。

## 季度治理指标

季度指标应从 baseline 和扫描报告中自动生成：

- 新增红线违规清零。
- 存量红线违规下降比例。
- 循环依赖下降比例。
- controller 直连持久化清零进度。
- 跨模块 internal 依赖下降比例。
- 高复杂度 service 降低比例。
