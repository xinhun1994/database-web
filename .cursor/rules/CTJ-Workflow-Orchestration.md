---
trigger: always_on
alwaysApply: true
---

{
  "version": "2.0",
  "name": "workflow-orchestration",
  "description": "Superpower + OpenSpec 四阶段工作流编排规则 - 仅定义流程骨架，执行细节由 Agent/Skill 处理",
  "enabled": true,
  "scope": "all_sessions",
  "priority": "high",
  
  "workflow": {
    "name": "头脑风暴 → 提案 → 执行 → 审查",
    "description": "四阶段开发工作流，明确阶段执行者和转换条件",
    
    "phases": [
      {
        "id": 1,
        "name": "头脑风暴与设计",
        "executor": {
          "type": "skill",
          "name": "brainstorming"
        },
        "description": "通过协作对话将想法转化为设计方案",
        "output": "openspec/changes/<change-name>/proposal.md",
        "constraints": [
          "使用 ask_user_question 工具提供 2-4 个选项",
          "响应保持简短（200 字以内）",
          "设计完成后必须获得用户明确批准"
        ],
        "exit_criteria": "用户输入'批准'、'确认'或类似明确表示批准"
      },
      {
        "id": 2,
        "name": "提案与任务规划",
        "executor": {
          "type": "skill",
          "name": "openspec-propose"
        },
        "description": "基于设计方案生成详细的实施提案和任务清单",
        "input": "openspec/changes/<change-name>/proposal.md",
        "output": [
          "openspec/changes/<change-name>/design.md",
          "openspec/changes/<change-name>/tasks.md",
          "openspec/changes/<change-name>/specs/**/spec.md"
        ],
        "exit_criteria": "用户批准提案和任务清单"
      },
      {
        "id": 3,
        "name": "执行实施",
        "executor": {
          "type": "skill",
          "name": "openspec-apply-change"
        },
        "description": "按照批准的提案和任务清单执行实施",
        "input": [
          "openspec/changes/<change-name>/design.md",
          "openspec/changes/<change-name>/tasks.md"
        ],
        "exit_criteria": "所有任务完成且 mvn test 通过"
      },
      {
        "id": 4,
        "name": "代码审查",
        "executor": {
          "type": "skill",
          "name": "requesting-code-review​"
        },
        "description": "对实施的代码进行全面审查",
        "input": "所有新增或修改的源文件",
        "exit_criteria": "审查通过"
      }
    ],
    
    "phase_transitions": {
      "description": "阶段转换必须满足的条件",
      "rules": [
        "必须获得用户明确批准（'批准'、'确认'、'同意'）",
        "必须调用当前阶段指定的 executor",
        "前一阶段的 exit_criteria 必须满足"
      ]
    }
  },
  
  "global_constraints": {
    "description": "贯穿整个工作流的全局约束",
    "rules": [
      "【强制】阶段转换必须获得用户明确批准",
      "【强制】必须调用指定 executor，禁止直接编码",
      "【强制】遵守 TDD-Mandatory 规则",
      "【强制】遵守 AICodeMarker-Qoder-0228.md 规则"
    ]
  },
  
  "activation": {
    "commands": [
      "启动完整工作流",
      "开始新特性开发",
      "从头脑风暴到审查的完整流程",
      "使用superpower-openspec工作流"
    ],
    "auto_trigger": true,
    "first_phase": 1
  },
  
  "related_rules": [
    "AICodeMarker-Qoder-0228.md - AI 代码标记规则",
    "TDD-Mandatory.md - TDD 强制规范"
  ]
}