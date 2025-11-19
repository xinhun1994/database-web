export interface ConnectionConfig {
  id?: number;
  name: string;
  databaseType: 'oracle' | 'mysql' | 'dm' | 'redis';
  host: string;
  port: number;
  database: string;
  username: string;
  password: string;
  schema?: string;
  autoCommit?: boolean;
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
}

export interface Result<T = any> {
  code: number;
  message: string;
  data: T;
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
  type: 'chunk' | 'complete' | 'error';
  content?: string;
  conversationId?: string;
  answer?: string;
  isSpecialResponse?: boolean;
  suggestedQuestions?: string[];
  relatedTables?: string[];
  message?: string;
}

