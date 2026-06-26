# 规则元模型与本地映射

## 公司规则元数据

每条规范条款和扫描规则都要有稳定规则编号。公司规则元数据保持通用，不写死具体产品线包名。

```yaml
layers:
  - name: interface
    match: "..controller..|..api..|..facade.."
  - name: application
    match: "..application..|..service.."
  - name: domain
    match: "..domain..|..biz..|..model.."
  - name: infrastructure
    match: "..repository..|..mapper..|..persistence..|..infra..|..client.."

rules:
  - id: C01
    type: layer_presence
    severity: governance
  - id: C02
    type: layer_dependency
    severity: red_line
    forbid:
      interface: [infrastructure]
      domain: [interface, infrastructure]
  - id: C05
    type: persistence_access
    severity: red_line
    persistence_layers: [infrastructure]
  - id: C06
    type: module_boundary
    severity: red_line
  - id: C07
    type: no_cycle
    severity: red_line
```

## 本地工程映射

各团队维护自己工程的映射文件，负责把公司抽象规则落到本工程包结构。

```yaml
system: reimbursement-core

base_packages:
  - com.company.reimbursement

layer_mapping:
  interface:
    - com.company.reimbursement.controller..
    - com.company.reimbursement.openapi..
  application:
    - com.company.reimbursement.application..
    - com.company.reimbursement.service..
  domain:
    - com.company.reimbursement.domain..
    - com.company.reimbursement.biz..
  infrastructure:
    - com.company.reimbursement.infrastructure..
    - com.company.reimbursement.mapper..
    - com.company.reimbursement.repository..

modules:
  - name: reimbursement
    base: com.company.reimbursement..
    public:
      - com.company.reimbursement.api..
      - com.company.reimbursement.facade..
    internal:
      - com.company.reimbursement.internal..
      - com.company.reimbursement.mapper..
  - name: budget
    base: com.company.budget..
    public:
      - com.company.budget.api..
    internal:
      - com.company.budget.internal..
      - com.company.budget.mapper..

exceptions:
  - rule: C02
    owner: reimbursement-team
    reason: baseline 前已存在的历史依赖
    expires: 2026-12-31
    from: com.company.reimbursement.legacy..
    to: com.company.reimbursement.mapper..
    status: active
```

## 脚本用 JSON 映射

`scripts/generate_arch_guard.py` 使用 JSON 映射生成 ArchUnit 测试骨架。可直接复制 `example-mapping.json` 后替换包名和模块名。

```json
{
  "package": "com.company.archtest",
  "system": "reimbursement-core",
  "basePackages": ["com.company.reimbursement"],
  "layers": {
    "interface": ["..controller..", "..api..", "..facade.."],
    "application": ["..application..", "..service.."],
    "domain": ["..domain..", "..biz..", "..model.."],
    "infrastructure": ["..repository..", "..mapper..", "..persistence..", "..infra..", "..client.."]
  },
  "modules": [
    {
      "name": "reimbursement",
      "base": "com.company.reimbursement..",
      "public": ["com.company.reimbursement.api..", "com.company.reimbursement.facade.."],
      "internal": ["com.company.reimbursement.internal..", "com.company.reimbursement.mapper.."]
    },
    {
      "name": "budget",
      "base": "com.company.budget..",
      "public": ["com.company.budget.api.."],
      "internal": ["com.company.budget.internal..", "com.company.budget.mapper.."]
    }
  ]
}
```

## 扫描报告格式

每条违规输出一条记录。面向用户展示时使用中文分级；机器报告中保留 `severity` 便于 baseline 和 CI 判断。

```yaml
summary:
  conclusion: 不通过
  blocking: true
  scope: reimbursement-core
  red_line_count: 1
  governance_count: 0
  new_red_line_count: 1
  baseline_red_line_count: 0
violations:
  - rule: C05
    severity: red_line
    display_level: 红线项
    priority: P0
    status: new
    baseline_status: new
    blocking: true
    module: reimbursement
    source: com.company.reimbursement.controller.OrderController
    target: com.company.reimbursement.mapper.OrderMapper
    evidence: controller 直接 import mapper
    impact: controller 绕过应用服务直接访问持久化实现，破坏分层边界并扩大变更影响面
    remediation: 将数据库访问收口到 application service 后方
    acceptance: controller 不再 import mapper，架构扫描和相关单测通过
    owner: reimbursement-team
    first_seen: 2026-05-08
```

字段要求：

- `priority`：P0/P1/P2/P3；用于处置顺序。
- `display_level`：面向用户展示的中文分级，只使用`红线项`或`治理项`。
- `blocking`：是否阻断提交、合并、发布或 CI。
- `baseline_status`：`new`、`baseline`、`expired` 或 `not_applicable`。
- `impact`：说明风险影响，不只重复规则名称。
- `acceptance`：说明验收方式，必须可执行或可核对。

## 生成脚本支持范围

当前 `generate_arch_guard.py` 支持：

- `basePackages`：生成 class 导入范围。
- `layers.interface`、`layers.domain`、`layers.infrastructure`：生成 C02/C05 分层依赖规则。
- `modules.base`、`modules.internal`：生成 C06 跨模块内部包禁止依赖规则。同模块内代码访问本模块 internal 不视为跨模块违规。
- `cyclePattern`：覆盖默认包循环切片表达式。

`exceptions` 用于 baseline 和 CI 对比，不直接写入 ArchUnit 测试规则。例外不得改变规则本身，只能在扫描报告与 baseline 对比阶段作为历史债务处理。

注意：生成脚本当前覆盖的是“禁止访问声明的 internal 包”这一硬门禁。全量“跨模块只能访问 public 包”的判断仍应在扫描报告阶段结合 `modules.public` 与 import 依赖检查完成，避免把未声明为 internal 的实现包误判为允许边界。

## 指标词汇

- `red_line_violation_count`：当前红线违规总数。
- `new_red_line_violation_count`：不在历史基线中的新增红线违规数。
- `cycle_count`：包循环或模块循环数量。
- `controller_persistence_penetration_count`：controller 直连持久化数量。
- `cross_module_internal_dependency_count`：跨模块依赖对方内部包数量。
- `high_complexity_service_count`：超过依赖数或复杂度阈值的 service 数量。
