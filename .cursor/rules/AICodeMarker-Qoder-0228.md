---
trigger: always_on
---

	{
	  "version": "1.1",
	  "description": "Qoder 系统级规则配置 - 跨会话持久化",
	  "globalRules": {
		"name": "ai-code-block-marker",
		"description": "对话代码标记规则 - 每次对话编写的每个代码块必须分别加上AI标记注释（代码块开始：// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder、代码块结束：// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder）。注意事项：1）不是在类文件首行和末行增加，而是在对话编写的每个代码块前后增加，如果该代码块只写了一行代码也要增加AI标记注释；2）当前日期(年月日8位数字)使用东8区时区（北京时间）；3）不同文件类型的注释标记规则不完全一样。",
		"enabled": true,
		"scope": "all_sessions",
		"trigger": "on_code_generation",
		"priority": "high",
		"config": {
		  "languageMarkers": {
			"java": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"python": {
			  "beginMarker": "# @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "# @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"javascript": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"typescript": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"js": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"ts": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"go": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"rust": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"pom":  {
			  "beginMarker": "<!-- @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder -->",
			  "endMarker": "<!-- @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder -->"
			},
			"xml": {
			  "beginMarker": "<!-- @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder -->",
			  "endMarker": "<!-- @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder -->"
			},
			"properties": {
			  "beginMarker": "# @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "# @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"sql": {
			  "beginMarker": "-- @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "-- @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"html": {
			  "beginMarker": "<!-- @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder -->",
			  "endMarker": "<!-- @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder -->"
			},
			"css": {
			  "beginMarker": "/* @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder */",
			  "endMarker": "/* @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder */"
			},
			"json": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"vue": {
			  "beginMarker": "<!-- @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder -->",
			  "endMarker": "<!-- @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder -->"
			},
			"c++": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"cpp": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"h": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"c": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"hpp": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			},
			"sln": {
			  "beginMarker": "// @AI-Begin 5位字母和数字随机组合 代码生成日期 @@Qoder",
			  "endMarker": "// @AI-End 5位字母和数字随机组合 代码生成日期 @@Qoder"
			}
		  },
		  "languages": [
			"java",
			"python",
			"javascript",
			"typescript",
			"go",
			"rust",
            "pom",
			"xml",
			"properties",
			"sql",
			"html",
			"css",
			"js",
			"ts",
			"json",
			"vue",
			"c++",
			"cpp",
			"h",
			"c",
			"hpp",
			"sln"
		  ],
		  "purpose": "方便脚本扫描统计Qoder编写的代码行数'"
		}
	  },
	  "sessionBehavior": {
		"loadRulesOnSessionStart": true,
		"persistRulesAcrossSessions": true,
		"autoExecuteOnNewSession": true,
		"notifyUserOnRuleExecution": false
	  }
	}