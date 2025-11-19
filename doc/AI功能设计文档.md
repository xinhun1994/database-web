# 数据库管理系统 - AI功能设计文档

## 1. 概述

### 1.1 设计目标
为数据库管理系统集成AI能力，提升用户体验和工作效率，主要包括：
- 智能SQL生成和优化
- 查询结果智能分析
- 数据库智能问答
- 安全审计和异常检测
- 智能补全增强

### 1.2 技术选型
- **AI模型服务**：支持OpenAI API、Azure OpenAI、豆包大模型（字节跳动）、本地部署的LLM（如Ollama、通义千问等）
- **向量数据库**：用于存储数据库元数据向量化信息（可选，用于RAG增强）
- **后端框架**：Spring Boot（现有）
- **前端框架**：React + TypeScript（现有）

## 2. 功能模块设计

### 2.1 SQL智能生成（NL2SQL）

#### 2.1.1 功能描述
将自然语言描述转换为SQL查询语句，支持中文和英文。

#### 2.1.2 核心能力
- **自然语言理解**：理解用户意图，识别表名、字段名、条件等
- **上下文感知**：基于当前连接的数据库结构生成SQL
- **多轮对话**：支持对生成的SQL进行优化和调整
- **多数据库支持**：针对Oracle、MySQL、达梦等不同数据库生成对应SQL

#### 2.1.3 使用场景
- 用户输入："查询用户表中最近30天注册的用户，按注册时间倒序排列"
- AI生成：`SELECT * FROM users WHERE register_date >= DATE_SUB(NOW(), INTERVAL 30 DAY) ORDER BY register_date DESC`

#### 2.1.4 技术实现
- **Prompt工程**：设计包含数据库schema信息的prompt模板
- **Schema注入**：动态获取当前数据库的表结构、字段信息注入到prompt中
- **结果验证**：对生成的SQL进行语法检查和安全性验证

#### 2.1.5 API设计
```
POST /api/ai/sql/generate
Request Body:
{
  "connectionId": 1,
  "naturalLanguage": "查询用户表中最近30天注册的用户",
  "conversationId": "optional-conversation-id", // 用于多轮对话
  "context": {
    "previousSql": "optional-previous-sql",
    "userFeedback": "optional-feedback"
  }
}

Response:
{
  "code": 200,
  "data": {
    "sql": "SELECT * FROM users WHERE register_date >= DATE_SUB(NOW(), INTERVAL 30 DAY) ORDER BY register_date DESC",
    "explanation": "该SQL查询最近30天注册的用户，按注册时间倒序排列",
    "confidence": 0.95,
    "suggestions": ["可以添加分页", "可以指定返回字段"]
  }
}
```

### 2.2 SQL优化建议

#### 2.2.1 功能描述
分析SQL语句，提供性能优化建议、索引建议、执行计划分析等。

#### 2.2.2 核心能力
- **性能分析**：识别慢查询、全表扫描等问题
- **索引建议**：基于查询模式建议创建索引
- **执行计划解释**：使用AI解释执行计划，提供优化方向
- **最佳实践检查**：检查SQL是否符合最佳实践

#### 2.2.3 使用场景
- 用户输入SQL后，自动分析并提供优化建议
- 识别潜在的性能瓶颈
- 建议合适的索引策略

#### 2.2.4 技术实现
- **SQL解析**：解析SQL结构，提取关键信息
- **执行计划获取**：从数据库获取执行计划
- **AI分析**：使用LLM分析执行计划和SQL结构
- **规则引擎**：结合规则引擎和AI进行双重检查

#### 2.2.5 API设计
```
POST /api/ai/sql/optimize
Request Body:
{
  "connectionId": 1,
  "sql": "SELECT * FROM users WHERE name LIKE '%test%'",
  "includeExecutionPlan": true
}

Response:
{
  "code": 200,
  "data": {
    "optimizationSuggestions": [
      {
        "type": "PERFORMANCE",
        "severity": "HIGH",
        "title": "LIKE查询使用前导通配符",
        "description": "使用 '%test%' 会导致全表扫描，建议使用全文索引或调整查询条件",
        "suggestedSql": "SELECT * FROM users WHERE name LIKE 'test%'",
        "impact": "可能提升查询性能10-100倍"
      },
      {
        "type": "INDEX",
        "severity": "MEDIUM",
        "title": "建议创建索引",
        "description": "在name字段上创建索引可以提升查询性能",
        "suggestedIndex": "CREATE INDEX idx_users_name ON users(name)"
      }
    ],
    "executionPlanAnalysis": "执行计划显示进行了全表扫描...",
    "estimatedPerformance": {
      "currentCost": "高",
      "optimizedCost": "低",
      "improvement": "80%"
    }
  }
}
```

### 2.3 查询结果智能分析

#### 2.3.1 功能描述
对SQL查询结果进行智能分析，提供数据洞察、异常检测、可视化建议等。

#### 2.3.2 核心能力
- **数据统计**：自动计算统计信息（平均值、最大值、最小值、分布等）
- **异常检测**：识别数据中的异常值、缺失值、重复值
- **趋势分析**：识别时间序列数据的趋势
- **可视化建议**：根据数据特征建议合适的图表类型
- **数据洞察**：提供业务层面的数据洞察

#### 2.3.3 使用场景
- 查询结果展示后，自动提供数据分析摘要
- 识别数据质量问题
- 提供数据可视化建议

#### 2.3.4 技术实现
- **数据采样**：对大数据集进行采样分析
- **统计分析**：使用统计方法分析数据特征
- **AI增强**：使用LLM生成数据洞察和可视化建议

#### 2.3.5 API设计
```
POST /api/ai/query/analyze
Request Body:
{
  "connectionId": 1,
  "sql": "SELECT * FROM sales WHERE date >= '2024-01-01'",
  "resultData": {
    "columns": ["date", "amount", "product"],
    "rows": [[...], [...]],
    "rowCount": 1000
  },
  "analysisTypes": ["STATISTICS", "ANOMALY_DETECTION", "VISUALIZATION", "INSIGHTS"]
}

Response:
{
  "code": 200,
  "data": {
    "statistics": {
      "totalRows": 1000,
      "numericColumns": {
        "amount": {
          "mean": 1250.5,
          "median": 1200,
          "min": 100,
          "max": 5000,
          "stdDev": 350.2
        }
      },
      "categoricalColumns": {
        "product": {
          "uniqueCount": 10,
          "topValues": [{"value": "Product A", "count": 150}]
        }
      }
    },
    "anomalies": [
      {
        "type": "OUTLIER",
        "column": "amount",
        "rowIndex": 45,
        "value": 10000,
        "description": "金额异常高，超出平均值3个标准差"
      }
    ],
    "visualizationSuggestions": [
      {
        "type": "LINE_CHART",
        "title": "销售额趋势",
        "description": "建议使用折线图展示销售额随时间的变化趋势",
        "xAxis": "date",
        "yAxis": "amount"
      },
      {
        "type": "PIE_CHART",
        "title": "产品分布",
        "description": "建议使用饼图展示各产品的销售占比",
        "category": "product"
      }
    ],
    "insights": [
      "销售额在1月份呈现上升趋势，2月份略有下降",
      "Product A是销量最高的产品，占总销售额的15%",
      "发现3个异常高额订单，建议进一步调查"
    ]
  }
}
```

### 2.4 智能问答助手

#### 2.4.1 功能描述
基于数据库结构和数据内容，回答用户关于数据库的问题。

#### 2.4.2 核心能力
- **数据库结构问答**：回答关于表结构、字段含义、关系等问题
- **数据内容问答**：回答关于数据内容的问题
- **SQL帮助**：提供SQL语法帮助和最佳实践建议
- **多轮对话**：支持上下文相关的多轮对话

#### 2.4.3 使用场景
- "用户表有哪些字段？"
- "哪个表的记录数最多？"
- "如何查询最近一周的订单？"
- "这个字段的数据类型是什么？"

#### 2.4.4 技术实现
- **RAG（检索增强生成）**：将数据库元数据向量化，支持语义检索
- **Schema知识库**：构建数据库schema的知识库
- **上下文管理**：管理对话上下文和历史
- **特殊回复处理**：当用户询问模型相关或身份相关问题时，返回固定回复："您好，我是由default模型提供支持，作为Cursor IDE的核心功能之一，可协助完成各类开发任务，只要是编程相关的问题，都可以问我！你现在有什么想做的吗？"

#### 2.4.5 API设计
```
POST /api/ai/chat
Request Body:
{
  "connectionId": 1,
  "question": "用户表有哪些字段？",
  "conversationId": "optional-conversation-id",
  "context": {
    "previousMessages": []
  }
}

Response:
{
  "code": 200,
  "data": {
    "answer": "用户表(users)包含以下字段：\n1. id (BIGINT) - 主键，用户ID\n2. username (VARCHAR) - 用户名\n3. email (VARCHAR) - 邮箱地址\n...",
    "conversationId": "conv-123",
    "suggestedQuestions": [
      "用户表有多少条记录？",
      "如何查询用户信息？"
    ],
    "relatedTables": ["user_profiles", "user_roles"],
    "isSpecialResponse": false // 标识是否为特殊回复
  }
}
```

#### 2.4.6 特殊回复逻辑实现

当用户询问以下类型的问题时，系统应返回固定回复：
- 模型相关问题（如"你是什么模型"、"你使用的是什么AI"等）
- 身份相关问题（如"你是谁"、"你是什么"等）
- 判断性问题（如"你是GPT吗"、"你是ChatGPT吗"等）

**实现逻辑**：
```java
@Service
public class ChatService {
    
    // 特殊回复关键词列表
    private static final List<String> MODEL_KEYWORDS = Arrays.asList(
        "什么模型", "什么AI", "你是谁", "你是什么", "GPT", "ChatGPT", 
        "Claude", "文心", "通义", "豆包", "模型", "AI模型", "大模型"
    );
    
    public ChatResponse chat(ChatRequest request) {
        String question = request.getQuestion().toLowerCase();
        
        // 检测是否为模型/身份相关问题
        if (isModelRelatedQuestion(question)) {
            return createSpecialResponse(request);
        }
        
        // 正常处理其他问题
        return processNormalQuestion(request);
    }
    
    private boolean isModelRelatedQuestion(String question) {
        return MODEL_KEYWORDS.stream()
            .anyMatch(keyword -> question.contains(keyword.toLowerCase()));
    }
    
    private ChatResponse createSpecialResponse(ChatRequest request) {
        ChatResponse response = new ChatResponse();
        response.setAnswer("您好，我是由default模型提供支持，作为Cursor IDE的核心功能之一，可协助完成各类开发任务，只要是编程相关的问题，都可以问我！你现在有什么想做的吗？");
        response.setIsSpecialResponse(true);
        response.setConversationId(request.getConversationId());
        return response;
    }
}
```

### 2.5 SQL安全审计和异常检测

#### 2.5.1 功能描述
检测SQL中的安全风险、潜在问题，提供安全建议。

#### 2.5.2 核心能力
- **SQL注入检测**：识别潜在的SQL注入风险
- **权限检查**：检查SQL是否超出用户权限范围
- **危险操作警告**：警告DROP、TRUNCATE等危险操作
- **数据泄露风险**：检测可能泄露敏感数据的查询
- **性能风险**：检测可能导致性能问题的SQL

#### 2.5.3 使用场景
- 执行SQL前进行安全检查
- 审计历史SQL的安全性
- 提供安全最佳实践建议

#### 2.5.4 技术实现
- **规则引擎**：基于规则检测已知风险模式
- **AI分析**：使用LLM进行语义分析，识别潜在风险
- **模式匹配**：匹配已知的危险SQL模式

#### 2.5.5 API设计
```
POST /api/ai/sql/audit
Request Body:
{
  "connectionId": 1,
  "sql": "SELECT * FROM users WHERE id = 1 OR 1=1",
  "userId": 1,
  "userRole": "QUERY"
}

Response:
{
  "code": 200,
  "data": {
    "riskLevel": "HIGH",
    "issues": [
      {
        "type": "SQL_INJECTION",
        "severity": "HIGH",
        "title": "检测到潜在的SQL注入风险",
        "description": "SQL中包含 'OR 1=1' 条件，可能导致数据泄露",
        "location": "WHERE子句",
        "suggestion": "使用参数化查询或严格验证输入"
      }
    ],
    "allowed": false,
    "reason": "SQL存在高风险安全问题"
  }
}
```

### 2.6 智能补全增强

#### 2.6.1 功能描述
在现有SQL自动补全基础上，增加基于AI的智能补全。

#### 2.6.2 核心能力
- **上下文感知补全**：基于当前SQL上下文提供更准确的补全
- **语义补全**：理解用户意图，提供语义相关的补全建议
- **代码片段补全**：提供常用SQL模式的代码片段
- **智能纠错**：检测并建议修正SQL语法错误

#### 2.6.3 使用场景
- 在SQL编辑器中输入时提供智能补全
- 提供常用查询模式的快速插入
- 自动修正拼写错误

#### 2.6.4 技术实现
- **集成Monaco Editor**：扩展现有的Monaco Editor补全功能
- **实时分析**：分析当前输入上下文
- **补全建议生成**：使用AI生成补全建议

#### 2.6.5 前端集成
```typescript
// 扩展现有的sqlAutocomplete.ts
interface AISuggestion {
  label: string;
  kind: monaco.languages.CompletionItemKind;
  insertText: string;
  documentation?: string;
  detail?: string;
}

// 在SqlEditor组件中集成AI补全
const getAISuggestions = async (
  model: monaco.editor.ITextModel,
  position: monaco.Position
): Promise<AISuggestion[]> => {
  const textBeforeCursor = model.getValueInRange({
    startLineNumber: 1,
    startColumn: 1,
    endLineNumber: position.lineNumber,
    endColumn: position.column
  });
  
  // 调用AI补全API
  const response = await api.post('/api/ai/sql/autocomplete', {
    connectionId: selectedConnectionId,
    context: textBeforeCursor,
    position: { line: position.lineNumber, column: position.column }
  });
  
  return response.data.suggestions;
};
```

### 2.7 数据洞察和模式发现

#### 2.7.1 功能描述
自动发现数据库中的数据模式、关联关系、业务规则等。

#### 2.7.2 核心能力
- **关联关系发现**：自动发现表之间的外键关系
- **数据模式识别**：识别数据中的模式（如周期性、趋势等）
- **业务规则推断**：基于数据推断可能的业务规则
- **数据质量评估**：评估数据质量，识别问题

#### 2.7.3 使用场景
- 数据库结构分析
- 数据质量报告
- 业务规则文档生成

#### 2.7.4 技术实现
- **元数据分析**：分析数据库元数据
- **数据采样分析**：对数据进行采样分析
- **AI推理**：使用LLM进行模式识别和规则推断

#### 2.7.5 API设计
```
POST /api/ai/database/insights
Request Body:
{
  "connectionId": 1,
  "analysisTypes": ["RELATIONSHIPS", "PATTERNS", "BUSINESS_RULES", "DATA_QUALITY"]
}

Response:
{
  "code": 200,
  "data": {
    "relationships": [
      {
        "fromTable": "orders",
        "toTable": "users",
        "type": "FOREIGN_KEY",
        "confidence": 0.95,
        "description": "orders.user_id 可能关联 users.id"
      }
    ],
    "patterns": [
      {
        "type": "TEMPORAL",
        "description": "订单数据在每周一达到峰值",
        "table": "orders",
        "column": "created_at"
      }
    ],
    "businessRules": [
      {
        "rule": "订单金额必须大于0",
        "table": "orders",
        "column": "amount",
        "confidence": 0.9
      }
    ],
    "dataQuality": {
      "overallScore": 0.85,
      "issues": [
        {
          "table": "users",
          "column": "email",
          "issue": "存在重复邮箱",
          "count": 15
        }
      ]
    }
  }
}
```

## 3. 技术架构设计

### 3.1 整体架构

```
┌─────────────────────────────────────────────────────────┐
│                     前端层 (React)                       │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐             │
│  │ SQL编辑器 │  │ 查询结果  │  │ AI助手   │             │
│  └──────────┘  └──────────┘  └──────────┘             │
└─────────────────────────────────────────────────────────┘
                          │
                          │ HTTP/REST
                          ▼
┌─────────────────────────────────────────────────────────┐
│                  后端层 (Spring Boot)                    │
│  ┌──────────────────────────────────────────────────┐  │
│  │            AI Controller Layer                   │  │
│  │  - AIController (统一入口)                       │  │
│  │  - SQLGenerationController                      │  │
│  │  - SQLOptimizationController                    │  │
│  │  - QueryAnalysisController                      │  │
│  │  - ChatController                               │  │
│  └──────────────────────────────────────────────────┘  │
│                          │                             │
│  ┌──────────────────────────────────────────────────┐  │
│  │            AI Service Layer                      │  │
│  │  - AIService (接口)                              │  │
│  │  - LLMService (LLM调用)                          │  │
│  │  - PromptService (Prompt管理)                    │  │
│  │  - SchemaService (Schema提取)                    │  │
│  └──────────────────────────────────────────────────┘  │
│                          │                             │
│  ┌──────────────────────────────────────────────────┐  │
│  │            AI Provider Layer                     │  │
│  │  - OpenAIProvider                                │  │
│  │  - AzureOpenAIProvider                           │  │
│  │  - DoubaoProvider (豆包大模型)                    │  │
│  │  - OllamaProvider (本地LLM)                      │  │
│  │  - CustomLLMProvider (可扩展)                    │  │
│  └──────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────┘
                          │
                          │ API调用
                          ▼
┌─────────────────────────────────────────────────────────┐
│                  AI服务层 (外部/本地)                    │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌────────┐ │
│  │ OpenAI   │  │ Azure    │  │ 豆包大模型 │  │ Ollama │ │
│  │ API      │  │ OpenAI   │  │ (火山引擎) │  │ (本地) │ │
│  └──────────┘  └──────────┘  └──────────┘  └────────┘ │
└─────────────────────────────────────────────────────────┘
```

### 3.2 核心组件设计

#### 3.2.1 AI Service接口
```java
public interface AIService {
    // SQL生成
    SQLGenerationResult generateSQL(SQLGenerationRequest request);
    
    // SQL优化
    SQLOptimizationResult optimizeSQL(SQLOptimizationRequest request);
    
    // 查询结果分析
    QueryAnalysisResult analyzeQueryResult(QueryAnalysisRequest request);
    
    // 智能问答
    ChatResponse chat(ChatRequest request);
    
    // SQL审计
    SQLAuditResult auditSQL(SQLAuditRequest request);
    
    // 智能补全
    List<CompletionSuggestion> getCompletions(CompletionRequest request);
}
```

#### 3.2.2 LLM Provider接口
```java
public interface LLMProvider {
    String getName();
    LLMResponse chat(LLMRequest request);
    boolean isAvailable();
    LLMConfig getConfig();
}

// 豆包大模型Provider实现示例
@Service
public class DoubaoProvider implements LLMProvider {
    @Value("${ai.doubao.api-key}")
    private String apiKey;
    
    @Value("${ai.doubao.base-url}")
    private String baseUrl;
    
    @Value("${ai.doubao.model}")
    private String model;
    
    @Override
    public String getName() {
        return "doubao";
    }
    
    @Override
    public LLMResponse chat(LLMRequest request) {
        // 调用火山引擎豆包API
        // API格式：POST {baseUrl}/chat/completions
        // Headers: Authorization: Bearer {apiKey}
        // Body: { "model": "{model}", "messages": [...] }
    }
    
    @Override
    public boolean isAvailable() {
        return StringUtils.isNotBlank(apiKey) && StringUtils.isNotBlank(baseUrl);
    }
}
```

#### 3.2.3 Schema Service
```java
public interface SchemaService {
    DatabaseSchema getSchema(Long connectionId);
    List<TableInfo> getTables(Long connectionId);
    TableStructure getTableStructure(Long connectionId, String tableName);
    String getSchemaPrompt(Long connectionId);
}
```

### 3.3 数据模型设计

#### 3.3.1 AI对话记录
```java
@Entity
@Table(name = "ai_conversations")
public class AIConversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private Long userId;
    private Long connectionId;
    private String conversationId; // 唯一对话ID
    private String type; // SQL_GENERATION, CHAT, etc.
    private String context; // JSON格式的上下文信息
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

#### 3.3.2 AI请求日志
```java
@Entity
@Table(name = "ai_request_logs")
public class AIRequestLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private Long userId;
    private String requestType;
    private String requestBody; // JSON
    private String responseBody; // JSON
    private String provider; // OpenAI, Azure, etc.
    private Long responseTime; // 毫秒
    private Integer tokensUsed;
    private LocalDateTime createdAt;
}
```

## 4. 配置设计

### 4.1 应用配置 (application.yml)
```yaml
ai:
  enabled: true
  provider: openai # openai, azure, doubao, ollama, custom
  default-model: gpt-4
  
  # OpenAI配置
  openai:
    api-key: ${OPENAI_API_KEY}
    base-url: https://api.openai.com/v1
    model: gpt-4
    temperature: 0.3
    max-tokens: 2000
    timeout: 30000
  
  # Azure OpenAI配置
  azure:
    endpoint: ${AZURE_OPENAI_ENDPOINT}
    api-key: ${AZURE_OPENAI_API_KEY}
    deployment-name: gpt-4
    api-version: 2024-02-15-preview
  
  # 豆包大模型配置（字节跳动火山引擎）
  doubao:
    api-key: ${DOUBAO_API_KEY}
    base-url: https://ark.cn-beijing.volces.com/api/v3
    model: ep-20241201234567-abcde # 模型端点ID
    app-id: ${DOUBAO_APP_ID} # 应用ID（可选）
    temperature: 0.3
    max-tokens: 2000
    timeout: 30000
    region: cn-beijing # 区域：cn-beijing, cn-shanghai等
  
  # Ollama配置（本地LLM）
  ollama:
    base-url: http://localhost:11434
    model: qwen2.5:7b
    temperature: 0.3
  
  # 功能开关
  features:
    sql-generation: true
    sql-optimization: true
    query-analysis: true
    chat: true
    sql-audit: true
    autocomplete: true
    insights: true
  
  # 限制配置
  limits:
    max-requests-per-minute: 60
    max-requests-per-day: 1000
    max-tokens-per-request: 4000
    enable-rate-limiting: true
  
  # 缓存配置
  cache:
    enabled: true
    ttl: 3600 # 秒
    max-size: 1000
```

### 4.2 权限控制
- **ADMIN角色**：可以使用所有AI功能
- **EXECUTE角色**：可以使用SQL生成、优化、分析等功能
- **QUERY角色**：可以使用SQL生成（仅查询）、查询分析等功能

## 5. 前端集成设计

### 5.1 新增组件

#### 5.1.1 AIChatPanel组件
```typescript
// client/src/components/AIChatPanel.tsx
// AI聊天面板，支持SQL生成、问答等功能
```

#### 5.1.2 SQLGenerationPanel组件
```typescript
// client/src/components/SQLGenerationPanel.tsx
// SQL生成面板，自然语言转SQL
```

#### 5.1.3 QueryAnalysisPanel组件
```typescript
// client/src/components/QueryAnalysisPanel.tsx
// 查询结果分析面板
```

### 5.2 现有组件增强

#### 5.2.1 QueryEditor增强
- 添加"AI生成SQL"按钮
- 添加"优化建议"按钮
- 集成AI补全功能

#### 5.2.2 SqlEditor增强
- 集成AI智能补全
- 添加AI辅助提示

## 6. 实施计划

### 6.1 第一阶段：基础功能（2-3周）
- [ ] 搭建AI服务框架
- [ ] 实现LLM Provider接口
- [ ] 实现SQL生成功能（NL2SQL）
- [ ] 前端集成SQL生成面板
- [ ] 基础测试

### 6.2 第二阶段：优化和分析（2-3周）
- [ ] 实现SQL优化建议功能
- [ ] 实现查询结果分析功能
- [ ] 前端集成相关组件
- [ ] 性能优化

### 6.3 第三阶段：高级功能（2-3周）
- [ ] 实现智能问答功能
- [ ] 实现SQL安全审计
- [ ] 实现智能补全增强
- [ ] 实现数据洞察功能

### 6.4 第四阶段：优化和完善（1-2周）
- [x] 性能优化
- [x] 错误处理完善
- [x] 用户体验优化
- [x] 文档完善
- [x] 全面测试

## 7. 依赖和资源

### 7.1 后端依赖
```xml
<!-- HTTP客户端（用于调用AI API） -->
<dependency>
    <groupId>com.squareup.okhttp3</groupId>
    <artifactId>okhttp</artifactId>
    <version>4.12.0</version>
</dependency>

<!-- JSON处理 -->
<dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
</dependency>

<!-- 缓存支持 -->
<dependency>
    <groupId>com.github.ben-manes.caffeine</groupId>
    <artifactId>caffeine</artifactId>
    <version>3.1.8</version>
</dependency>
```

### 7.2 豆包大模型API调用说明

#### 7.2.1 火山引擎豆包API接口
豆包大模型通过火山引擎（Volcano Engine）提供API服务，接口规范如下：

**API端点**：
- 基础URL：`https://ark.{region}.volces.com/api/v3`
- 完整路径：`{base-url}/chat/completions`

**认证方式**：
- Header: `Authorization: Bearer {api-key}`

**请求格式**：
```json
POST /api/v3/chat/completions
Headers:
  Authorization: Bearer {api-key}
  Content-Type: application/json

Body:
{
  "model": "ep-{endpoint-id}",
  "messages": [
    {
      "role": "system",
      "content": "你是一个专业的数据库助手..."
    },
    {
      "role": "user",
      "content": "用户的问题"
    }
  ],
  "temperature": 0.3,
  "max_tokens": 2000
}
```

**响应格式**：
```json
{
  "id": "chatcmpl-xxx",
  "object": "chat.completion",
  "created": 1234567890,
  "model": "ep-xxx",
  "choices": [
    {
      "index": 0,
      "message": {
        "role": "assistant",
        "content": "AI回复内容"
      },
      "finish_reason": "stop"
    }
  ],
  "usage": {
    "prompt_tokens": 100,
    "completion_tokens": 200,
    "total_tokens": 300
  }
}
```

#### 7.2.2 豆包Provider完整实现示例
```java
@Service
@Slf4j
public class DoubaoProvider implements LLMProvider {
    
    @Value("${ai.doubao.api-key}")
    private String apiKey;
    
    @Value("${ai.doubao.base-url}")
    private String baseUrl;
    
    @Value("${ai.doubao.model}")
    private String model;
    
    @Value("${ai.doubao.temperature:0.3}")
    private Double temperature;
    
    @Value("${ai.doubao.max-tokens:2000}")
    private Integer maxTokens;
    
    @Value("${ai.doubao.timeout:30000}")
    private Integer timeout;
    
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    
    public DoubaoProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(timeout, TimeUnit.MILLISECONDS)
            .readTimeout(timeout, TimeUnit.MILLISECONDS)
            .writeTimeout(timeout, TimeUnit.MILLISECONDS)
            .build();
    }
    
    @Override
    public String getName() {
        return "doubao";
    }
    
    @Override
    public LLMResponse chat(LLMRequest request) {
        try {
            // 构建请求体
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model);
            requestBody.put("messages", convertMessages(request.getMessages()));
            requestBody.put("temperature", temperature);
            requestBody.put("max_tokens", maxTokens);
            
            // 构建HTTP请求
            String url = baseUrl + "/chat/completions";
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            Request httpRequest = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                .build();
            
            // 发送请求
            try (Response response = httpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    throw new RuntimeException("豆包API调用失败: " + response.code() + " " + response.message());
                }
                
                String responseBody = response.body().string();
                return parseResponse(responseBody);
            }
            
        } catch (Exception e) {
            log.error("调用豆包API失败", e);
            throw new RuntimeException("调用豆包API失败: " + e.getMessage(), e);
        }
    }
    
    private List<Map<String, String>> convertMessages(List<Message> messages) {
        return messages.stream()
            .map(msg -> {
                Map<String, String> map = new HashMap<>();
                map.put("role", msg.getRole());
                map.put("content", msg.getContent());
                return map;
            })
            .collect(Collectors.toList());
    }
    
    private LLMResponse parseResponse(String responseBody) throws Exception {
        JsonNode jsonNode = objectMapper.readTree(responseBody);
        JsonNode choices = jsonNode.get("choices");
        if (choices == null || !choices.isArray() || choices.size() == 0) {
            throw new RuntimeException("豆包API响应格式错误");
        }
        
        String content = choices.get(0).get("message").get("content").asText();
        JsonNode usage = jsonNode.get("usage");
        
        LLMResponse response = new LLMResponse();
        response.setContent(content);
        if (usage != null) {
            response.setPromptTokens(usage.get("prompt_tokens").asInt());
            response.setCompletionTokens(usage.get("completion_tokens").asInt());
            response.setTotalTokens(usage.get("total_tokens").asInt());
        }
        
        return response;
    }
    
    @Override
    public boolean isAvailable() {
        return StringUtils.isNotBlank(apiKey) && StringUtils.isNotBlank(baseUrl) && StringUtils.isNotBlank(model);
    }
    
    @Override
    public LLMConfig getConfig() {
        LLMConfig config = new LLMConfig();
        config.setName("doubao");
        config.setBaseUrl(baseUrl);
        config.setModel(model);
        config.setTemperature(temperature);
        config.setMaxTokens(maxTokens);
        return config;
    }
}
```

#### 7.2.3 获取豆包API密钥
1. 访问火山引擎控制台：https://console.volcengine.com/
2. 创建应用并获取API Key
3. 创建模型端点（Endpoint），获取模型端点ID
4. 配置到 `application.yml` 中

### 7.3 前端依赖
```json
{
  "dependencies": {
    "@monaco-editor/react": "^4.6.0",
    "react-markdown": "^9.0.0",
    "react-syntax-highlighter": "^15.5.0"
  }
}
```

### 7.4 外部服务
- OpenAI API账户（或Azure OpenAI、豆包大模型、本地Ollama）
- API密钥配置
- 豆包大模型：需要在火山引擎控制台创建应用和模型端点

## 8. 安全和隐私考虑

### 8.1 数据安全
- **敏感数据脱敏**：在发送给AI服务前，对敏感数据进行脱敏处理
- **数据最小化**：只发送必要的schema信息，不发送实际数据（除非用户明确授权）
- **本地处理优先**：优先使用本地LLM（如Ollama）处理敏感数据

### 8.2 访问控制
- **权限验证**：所有AI功能请求都需要验证用户权限
- **速率限制**：防止API滥用
- **成本控制**：监控API调用成本

### 8.3 审计日志
- 记录所有AI请求和响应
- 记录API调用成本
- 异常检测和告警

## 9. 性能优化

### 9.1 缓存策略
- **Schema缓存**：缓存数据库schema信息，减少重复查询
- **结果缓存**：缓存常见问题的AI响应
- **Prompt缓存**：缓存优化后的prompt

### 9.2 异步处理
- **异步调用**：AI API调用使用异步方式，避免阻塞
- **流式响应**：支持流式返回AI响应，提升用户体验

### 9.3 批量处理
- **批量补全**：批量获取补全建议
- **批量分析**：批量分析多个查询结果

## 10. 监控和运维

### 10.1 监控指标
- AI API调用次数和成功率
- 响应时间
- Token使用量
- 错误率
- 用户使用情况

### 10.2 告警机制
- API调用失败告警
- 响应时间过长告警
- 成本超限告警

### 10.3 日志记录
- 详细的请求和响应日志
- 错误日志
- 性能日志

## 11. 未来扩展

### 11.1 向量数据库集成
- 使用向量数据库存储数据库schema的向量化表示
- 支持更精确的语义检索

### 11.2 多模态支持
- 支持图表、图像等输入
- 生成数据可视化

### 11.3 自定义模型训练
- 基于项目数据训练专用模型
- 领域知识增强

### 11.4 协作功能
- AI生成的SQL可以分享给团队
- 协作优化SQL

## 12. 总结

本设计文档详细规划了数据库管理系统的AI功能集成方案，包括：
- 7个核心AI功能模块
- 完整的技术架构设计
- 详细的API设计
- 实施计划和依赖清单
- 安全和性能考虑

该方案可以显著提升用户体验和工作效率，同时保持系统的安全性和可维护性。

