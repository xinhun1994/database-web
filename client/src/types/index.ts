export interface ConnectionConfig {
  id?: number;
  name: string;
  // @AI-Begin PgFt1 20260721 Claude
  databaseType: 'oracle' | 'mysql' | 'dm' | 'gaussdb' | 'postgresql' | 'redis' | 'kafka';
  // @AI-End PgFt1 20260721 Claude
  host: string;
  port: number;
  database: string;
  username: string;
  password: string;
  schema?: string;
  autoCommit?: boolean;
  // @AI-Begin Ts8Ev 20260625 Claude
  env?: 'DEV' | 'TEST' | 'STAGING' | 'PROD';
  writeProtection?: 'NONE' | 'CONFIRM' | 'READ_ONLY';
  // @AI-End Ts8Ev 20260625 Claude
  connectType?: 'SID' | 'SERVICE_NAME'; // Oracle连接方式
  // @AI-Begin Yu2Sb 20261009 Claude Code
  oracleLoginRole?: 'DEFAULT' | 'SYSDBA' | 'SYSOPER'; // Oracle登录身份
  // @AI-End Yu2Sb 20261009 Claude Code
  dynamicParams?: Record<string, string> | string; // 可以是对象或JSON字符串
}

export interface SystemUser {
  id?: number;
  username: string;
  password?: string;
  role: 'ADMIN' | 'EXECUTE' | 'QUERY';
  enabled?: boolean;
}

export interface QueryResult {
  records: Record<string, any>[];
  total: number;
  current: number;
  size: number;
}

export interface DatabaseObject {
  tableName?: string;
  viewName?: string;
  indexName?: string;
  synonymName?: string;
  procedureName?: string;
  triggerName?: string;
  [key: string]: any;
}

export interface TableStructure {
  tableName: string;
  columns: ColumnInfo[];
  primaryKeys: string[];
  indexes?: IndexInfo[];
  checkConstraints?: CheckConstraintInfo[];
  triggers?: TriggerInfo[];
}

export interface IndexInfo {
  indexName: string;
  tableName: string;
  nonUnique: boolean;
  type: number;
  columns: string[];
}

export interface CheckConstraintInfo {
  constraintName: string;
  checkCondition: string;
}

export interface TriggerInfo {
  triggerName: string;
  triggerType?: string;
  tableName: string;
  triggeringEvent?: string;
  status?: string;
  actionTiming?: string;
  actionStatement?: string;
}

export interface ColumnInfo {
  columnName: string;
  dataType: number;
  typeName: string;
  columnSize: number;
  decimalDigits: number;
  nullable: number;
  remarks?: string;
  columnDef?: string;
  // 编辑表结构时使用的属性
  isNew?: boolean; // 是否为新添加的列
  isDeleted?: boolean; // 是否已删除的列
  originalColumnName?: string; // 原始列名（用于重命名）
}

export interface Result<T = any> {
  code: number;
  message: string;
  data: T;
}

export interface PageResult<T = any> {
  records: T[];
  total: number;
  current: number;
  size: number;
}

export interface SqlScript {
  id?: number;
  name: string;
  content: string;
  description?: string;
  createTime?: string;
  updateTime?: string;
}

export interface QueryHistory {
  id?: number;
  connectionId: number;
  connectionName?: string;
  username?: string;
  sql: string;
  sqlType?: string;
  executionStatus?: 'SUCCESS' | 'FAILED';
  errorMessage?: string;
  affectedRows?: number;
  executionTimeMs?: number;
  createTime?: string;
}

// AI功能相关类型定义
export interface SQLOptimizationRequest {
  connectionId: number;
  sql: string;
  includeExecutionPlan?: boolean;
}

export interface OptimizationSuggestion {
  type: 'PERFORMANCE' | 'INDEX' | 'SECURITY' | 'BEST_PRACTICE';
  severity: 'HIGH' | 'MEDIUM' | 'LOW';
  title: string;
  description: string;
  suggestedSql?: string;
  suggestedIndex?: string;
  impact?: string;
  location?: string;
}

export interface EstimatedPerformance {
  currentCost?: string;
  optimizedCost?: string;
  improvement?: string;
}

export interface SQLOptimizationResponse {
  optimizationSuggestions?: OptimizationSuggestion[];
  executionPlanAnalysis?: string;
  estimatedPerformance?: EstimatedPerformance;
  originalSql?: string;
  optimizedSql?: string;
}

export interface QueryAnalysisRequest {
  connectionId: number;
  sql: string;
  resultData?: ResultData;
  analysisTypes?: string[];
}

export interface ResultData {
  columns: string[];
  rows: any[][];
  rowCount: number;
}

export interface NumericColumnStats {
  mean?: number;
  median?: number;
  min?: number;
  max?: number;
  stdDev?: number;
}

export interface TopValue {
  value: any;
  count: number;
}

export interface CategoricalColumnStats {
  uniqueCount?: number;
  topValues?: TopValue[];
}

export interface Statistics {
  totalRows?: number;
  numericColumns?: Record<string, NumericColumnStats>;
  categoricalColumns?: Record<string, CategoricalColumnStats>;
}

export interface Anomaly {
  type: 'OUTLIER' | 'MISSING' | 'DUPLICATE';
  column: string;
  rowIndex?: number;
  value?: any;
  description: string;
}

export interface VisualizationSuggestion {
  type: 'LINE_CHART' | 'BAR_CHART' | 'PIE_CHART' | 'SCATTER_PLOT';
  title: string;
  description: string;
  xAxis?: string;
  yAxis?: string;
  category?: string;
}

export interface QueryAnalysisResponse {
  statistics?: Statistics;
  anomalies?: Anomaly[];
  visualizationSuggestions?: VisualizationSuggestion[];
  insights?: string[];
}

export type RiskLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export interface SQLAuditRequest {
  connectionId: number;
  sql: string;
  userId?: number;
  userRole?: string;
  context?: string;
}

export interface SQLAuditIssue {
  type: 'SQL_INJECTION' | 'PRIVILEGE' | 'DANGEROUS_OPERATION' | 'DATA_LEAKAGE' | 'BEST_PRACTICE' | string;
  severity: RiskLevel;
  title: string;
  description: string;
  location?: string;
  suggestion?: string;
  reference?: string;
}

export interface SQLAuditResponse {
  riskLevel?: RiskLevel;
  allowed?: boolean;
  reason?: string;
  summary?: string;
  issues?: SQLAuditIssue[];
  recommendations?: string[];
}

export interface SQLGenerationRequestPayload {
  connectionId: number;
  requirement: string;
  resultType?: string;
  preferredTables?: string[];
  limit?: number;
  includeExplanation?: boolean;
  businessContext?: string;
}

export interface SQLGenerationResponseData {
  generatedSql?: string;
  explanation?: string;
  reasoningSteps?: string[];
  tables?: string[];
  parameters?: string[];
  validationTips?: string[];
  confidence?: number;
}

export interface AISuggestion {
  label: string;
  insertText: string;
  kind?: string;
  detail?: string;
  documentation?: string;
}

export interface SQLAutocompleteResponse {
  suggestions?: AISuggestion[];
}

export interface DatabaseInsightsRequest {
  connectionId: number;
  analysisTypes?: string[];
  targetTables?: string[];
}

export interface RelationshipInsight {
  fromTable: string;
  toTable: string;
  type: string;
  confidence?: number;
  description?: string;
}

export interface PatternInsight {
  type: string;
  table?: string;
  column?: string;
  description: string;
}

export interface BusinessRuleInsight {
  rule: string;
  table?: string;
  column?: string;
  confidence?: number;
  reason?: string;
}

export interface DataQualityIssue {
  table?: string;
  column?: string;
  issue: string;
  severity?: RiskLevel;
  count?: number;
}

export interface DataQualityReport {
  overallScore?: number;
  issues?: DataQualityIssue[];
  recommendations?: string[];
}

export interface DatabaseInsightsResponse {
  relationships?: RelationshipInsight[];
  patterns?: PatternInsight[];
  businessRules?: BusinessRuleInsight[];
  dataQuality?: DataQualityReport;
  aiInsights?: string[];
}

// SQL错误分析与修复相关类型定义
export interface SQLErrorFixRequest {
  connectionId: number;
  sql: string;
  errorMessage: string;
}

// @AI-Begin Vv2Wq 20260721 Claude
/** 大模型多轮自动对话中每一轮的思考摘要 */
export interface RoundThought {
  /** 轮次（从1开始） */
  round: number;
  /** 本轮动作标签，如"初步分析"、"深入验证"、"最终结论" */
  action?: string;
  /** 本轮思考摘要 */
  thought?: string;
}
// @AI-End Vv2Wq 20260721 Claude

export interface SQLErrorFixResponse {
  errorAnalysis?: string;
  fixSuggestion?: string;
  fixedSql?: string;
  fixSteps?: string[];
  relatedObjects?: string[];
  preventionAdvice?: string;
  // @AI-Begin Ww5Tp 20260721 Claude
  /** 多轮自动对话实际轮数 */
  analysisRounds?: number;
  /** 每轮思考摘要（大模型连续对话直至最终结论的思考链路） */
  thoughtProcess?: RoundThought[];
  // @AI-End Ww5Tp 20260721 Claude
}

// AI Chat 相关类型定义
export interface ChatRequest {
  connectionId?: number;
  question: string;
  conversationId?: string;
}

export interface ChatResponse {
  answer: string;
  conversationId: string;
  isSpecialResponse?: boolean;
  suggestedQuestions?: string[];
  relatedTables?: string[];
}

export interface StreamMessage {
  type: 'thinking' | 'chunk' | 'complete' | 'error';
  content?: string;
  conversationId?: string;
  answer?: string;
  isSpecialResponse?: boolean;
  suggestedQuestions?: string[];
  relatedTables?: string[];
  message?: string;
}

export interface ChatPollResponse {
  taskId: string;
  status: 'thinking' | 'streaming' | 'complete' | 'error';
  currentContent: string;
  completed: boolean;
  response?: ChatResponse;
  errorMessage?: string;
  incrementalContent?: string;
}

// @AI-Begin Ta1bB 20261015 Claude Code
// Agent 对话（可操作数据库）相关类型
export interface AgentResultPreview {
  columns?: string[];
  rows?: Record<string, unknown>[];
  total?: number | null;
  truncated?: boolean;
}

export interface AgentStepEvent {
  seq: number;
  stepId: string;
  type: 'tool_start' | 'approval_required' | 'tool_result';
  tool?: string;
  title?: string;
  sql?: string;
  write?: boolean;
  statusDetail?: 'running' | 'waiting_confirm' | 'success' | 'failed' | 'rejected';
  hitRules?: string[];
  estimatedRows?: number | null;
  affectedRows?: number;
  errorMessage?: string;
  preview?: AgentResultPreview;
  text?: string;
}

export interface AgentPollResponse {
  taskId: string;
  // @AI-Begin Ta2cC 20261015 Claude Code
  conversationId?: string;
  // @AI-End Ta2cC 20261015 Claude Code
  status: 'thinking' | 'waiting_confirm' | 'complete' | 'error' | 'cancelled';
  completed: boolean;
  answer: string;
  errorMessage?: string;
  events: AgentStepEvent[];
}

// @AI-Begin Ta3dD 20261015 Claude Code
export interface AgentConversationInfo {
  conversationId: string;
  connectionId?: number;
  title?: string;
  lastTaskId?: string;
  lastTaskStatus?: string;
  updateTime?: string;
}

export interface AgentHistoryMessage {
  role: 'user' | 'assistant';
  content: string;
  stepsJson?: string;
  errorFlag?: boolean;
  createTime?: string;
}

export interface AgentConversationHistory {
  conversation: AgentConversationInfo;
  messages: AgentHistoryMessage[];
}
// @AI-End Ta3dD 20261015 Claude Code

export interface AgentDecisionRequest {
  stepId: string;
  approved: boolean;
  editedSql?: string;
}
// @AI-End Ta1bB 20261015 Claude Code

// 连接分组相关类型定义
export interface ConnectionGroup {
  id?: number;
  name: string;
  description?: string;
  connectionIds?: number[];
}

export interface ConnectionGroupDetail {
  id?: number;
  name: string;
  description?: string;
  connections?: ConnectionInfo[];
}

export interface ConnectionInfo {
  id: number;
  name: string;
  databaseType: string;
  host: string;
  port: number;
  database: string;
}

export interface StatisticsQueryRecord {
  id: number;
  sql: string;
  connectionIds: number[];
  connectionNames: string[];
  executionStatus: 'SUCCESS' | 'FAILED';
  errorMessage?: string;
  totalRecords?: number;
  executionTimeMs?: number;
  pageSize?: number;
  maxRows?: number;
  resultSummary?: {
    totalConnections: number;
    totalRecords: number;
    connections: Record<string, {
      connectionId: number;
      connectionName: string;
      status: string;
      total: number;
      recordsCount: number;
    }>;
  };
  username?: string;
  createTime?: string;
}

// 系统设置相关类型定义
export interface SystemSettingsDTO {
  sqlExecutionConnectionTimeout: number;
  sqlQueryConnectionTimeout: number;
  kafkaLagWarningThreshold?: number;
  kafkaLagCriticalThreshold?: number;
}

export interface AIModelOptionDTO {
  id: string;
  name?: string;
}

export interface AIModelListModelsRequestDTO {
  provider: string;
  apiKey?: string;
  baseUrl?: string;
}

export interface AIModelProviderConfigDTO {
  apiKey?: string;
  apiKeyConfigured?: boolean;
  baseUrl?: string;
  model?: string;
  temperature?: number;
  maxTokens?: number;
  connectTimeout?: number;
  readTimeout?: number;
  writeTimeout?: number;
  retryCount?: number;
  enableThinking?: boolean;
}

export interface AIFeatureFlagsDTO {
  sqlGeneration: boolean;
  sqlOptimization: boolean;
  queryAnalysis: boolean;
  chat: boolean;
  // @AI-Begin Ta4eE 20261015 Claude Code
  agent?: boolean;
  // @AI-End Ta4eE 20261015 Claude Code
  sqlAudit: boolean;
  errorFix: boolean;
  autocomplete: boolean;
  insights: boolean;
  auditEnforceOnExecute: boolean;
}

// @AI-Begin k8Vn3 20260929 Claude Code
/** Provider 协议方言：generic 覆盖任意 OpenAI 兼容端点 */
export type AIModelProviderType = 'generic' | 'deepseek' | 'doubao';

export interface AIModelProviderEntryDTO extends AIModelProviderConfigDTO {
  id: string;
  name?: string;
  type?: AIModelProviderType;
}

export interface AIModelSettingsDTO {
  enabled: boolean;
  defaultProvider: string;
  providers: AIModelProviderEntryDTO[];
  features: AIFeatureFlagsDTO;
}
// @AI-End k8Vn3 20260929 Claude Code

// 统计查询相关类型定义
export interface StatisticsQueryRequest {
  connectionIds: number[];
  sql: string;
  pageSize?: number;
  maxRows?: number;
}

export interface StatisticsQueryResult {
  connectionId: number;
  connectionName: string;
  status: 'SUCCESS' | 'FAILED' | 'IN_PROGRESS';
  errorMessage?: string;
  records?: Record<string, any>[];
  total?: number;
  currentPage?: number;
  pageSize?: number;
  hasMore?: boolean;
  executionTimeMs?: number;
}

export interface StatisticsQueryStreamMessage {
  type: 'start' | 'result' | 'complete' | 'error';
  message?: string;
  connectionCount?: number;
  result?: StatisticsQueryResult;
}

// 表导出相关类型定义
export interface TableExportRequest {
  tables: TableExportInfo[];
}

export interface TableExportInfo {
  schema?: string;
  tableName: string;
}

export interface TableExportProgressMessage {
  type: 'progress' | 'complete' | 'error';
  current?: number;
  total?: number;
  tableName?: string;
  percentage?: number;
  fileId?: string;
  downloadUrl?: string;
  message?: string;
}

// Redis管理相关类型定义
export interface RedisKey {
  key: string;
  type: 'string' | 'list' | 'set' | 'hash' | 'zset';
  ttl: number; // 过期时间（秒，-1表示永不过期）
  size: number; // 值的大小
}

export interface RedisValue {
  key: string;
  type: 'string' | 'list' | 'set' | 'hash' | 'zset';
  value: any; // 根据类型不同结构不同
  ttl: number;
  size: number;
}

export interface RedisKeyListRequest {
  connectionId: number;
  database: number; // 0-15
  pattern?: string; // 过滤模式（可选，支持通配符）
  page?: number;
  size?: number;
}

export interface RedisKeyListResponse {
  keys: RedisKey[];
  total: number;
  database: number;
  keyCount: number; // 当前database的key总数
}

export interface RedisValueRequest {
  connectionId: number;
  database: number;
  key: string;
}

export interface RedisValueUpdateRequest {
  connectionId: number;
  database: number;
  key: string;
  type: 'string' | 'list' | 'set' | 'hash' | 'zset';
  value: any; // 新值
  ttl?: number; // 过期时间（可选，秒）
}

export interface RedisDeleteRequest {
  connectionId: number;
  database: number;
  keys: string[];
}

export interface RedisFlushRequest {
  connectionId: number;
  database?: number; // 可选，如果为空则清空所有database
}

export interface RedisZSetItem {
  member: string;
  score: number;
}

