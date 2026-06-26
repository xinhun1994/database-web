---
trigger: always_on
---
{
  "version": "1.0",
  "name": "openspec-change-naming",
  "description": "OpenSpec 变更命名规范 - 自动添加需求编号前缀",
  "enabled": true,
  "scope": "all_sessions",
  "trigger": "on_openspec_new_change",
  "priority": "high",
  
  "naming_convention": {
    "description": "变更目录命名规范",
    "format": "story-{需求编号}-{变更名称}",
    "rules": [
      "变更名称统一以 story- 开头",
      "需求编号支持多种格式：CRM编号、纯数字编号、storyId等",
      "变更名称使用 kebab-case（短横线连接的小写字母）"
    ],
    "examples": [
      "story-CRM202602254501-quota-occupation-log-query",
      "story-26011720-unified-ui-style",
      "story-26011721-feature-name"
    ]
  },

  "auto_detection": {
    "description": "自动从用户输入中提取需求编号，支持多种格式",
    "patterns": [
      {
        "name": "CRM编号格式",
        "pattern": "(?:需求编号|编号)[是为:]?\\s*(CRM\\d+)",
        "example": "需求编号CRM202602254501"
      },
      {
        "name": "纯数字编号格式",
        "pattern": "(?:需求编号|编号)[是为:]?\\s*(\\d{5,})",
        "example": "26011720 前端UI页面统一"
      },
      {
        "name": "storyId格式",
        "pattern": "(?:storyId|story)[是为:]?\\s*(\\d+)",
        "example": "storyId为26011721"
      },
      {
        "name": "中括号编号格式",
        "pattern": "\\[(\\d+)\\]",
        "example": "[26011720] 前端UI页面统一"
      },
      {
        "name": "井号编号格式",
        "pattern": "#(\\d+)",
        "example": "#26011720 前端UI页面统一"
      }
    ],
    "action": "提取匹配的需求编号并自动添加 story- 前缀到变更名称"
  },
  
  "enforcement": {
    "description": "强制执行检查",
    "checks": [
      {
        "id": "N1",
        "check": "变更名称是否以需求编号开头",
        "failure_action": "提示用户输入需求编号并自动添加前缀"
      }
    ]
  },
  
  "user_prompt_template": {
    "description": "当检测到需求编号时，向用户确认变更名称",
    "template": "检测到需求编号：{requirement_id}\n建议的变更名称为：story-{requirement_id}-{change_name}\n\n是否确认使用此名称创建变更？",
    "options": [
      "确认使用 story-{requirement_id}-{change_name}",
      "仅使用 {change_name}（不添加前缀）",
      "手动输入其他名称"
    ]
  }
}
