---
trigger: always_on
---

{
  "version": "1.0",
  "name": "tdd-mandatory",
  "description": "TDD（测试驱动开发）强制规范 - 适用于所有代码开发活动",
  "enabled": true,
  "scope": "all_sessions",
  "trigger": "always_on",
  "priority": "high",
  
  "tdd_principles": {
    "description": "TDD 核心原则",
    "rules": [
      "测试文件必须先于实现文件创建",
      "必须经历 Red → Green → Refactor 三阶段循环",
      "每个功能必须有对应的单元测试",
      "测试粒度要小步快跑，验证单一场景"
    ]
  },
  
  "red_phase": {
    "name": "编写失败测试（Red）",
    "requirements": [
      "为每个功能创建对应的测试类（如 *Test.java）",
      "编写测试方法，定义期望行为",
      "运行 mvn test 确认测试失败（Red）",
      "【强制】必须实际创建测试文件，不能仅标记 tasks.md"
    ],
    "verification": "mvn test 必须显示测试失败，证明测试有效"
  },
  
  "green_phase": {
    "name": "编写最小实现（Green）",
    "requirements": [
      "创建实现类使测试通过",
      "只写足够让测试通过的最小代码",
      "运行 mvn test 确认测试通过（Green）"
    ],
    "verification": "mvn test 必须显示所有测试通过"
  },
  
  "refactor_phase": {
    "name": "重构优化（Refactor）",
    "requirements": [
      "优化代码结构，消除重复",
      "保持测试通过的前提下改进设计",
      "运行 mvn test 确保重构后测试仍通过"
    ],
    "verification": "mvn test 必须持续通过"
  },
  
  "enforcement": {
    "description": "强制执行检查点",
    "checks": [
      {
        "id": "E1",
        "check": "测试文件存在性",
        "path": "src/test/java/**/*Test.java",
        "failure_action": "停止执行，要求先创建测试文件"
      },
      {
        "id": "E2",
        "check": "mvn test 执行结果",
        "command": "mvn test",
        "failure_action": "停止执行，修复测试后再继续"
      },
      {
        "id": "E3",
        "check": "tasks.md TDD 顺序",
        "rule": "测试任务编号必须在实现任务之前",
        "failure_action": "停止执行，修正 tasks.md 任务顺序"
      }
    ],
    "global_violation_action": "停止执行，要求重新执行完整的 TDD 流程"
  },
  
  "prohibitions": {
    "description": "严格禁止的行为",
    "rules": [
      "禁止仅通过修改 tasks.md 标记测试任务完成而不实际创建测试文件",
      "禁止先写实现代码后补测试",
      "禁止跳过 Red 或 Green 阶段直接进入 Refactor",
      "禁止不运行 mvn test 就标记任务完成"
    ]
  },
  
  "applicability": {
    "description": "适用范围",
    "scopes": [
      "Superpower-OpenSpec 工作流",
      "任何代码开发活动",
      "所有新增功能和重构任务"
    ]
  }
}