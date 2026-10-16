// @AI-Begin As1qW 20261015 Claude Code
import api from '../utils/api';
import {
  SQLOptimizationRequest,
  SQLOptimizationResponse,
  SQLErrorFixRequest,
  SQLErrorFixResponse,
  SQLGenerationRequestPayload,
  SQLGenerationResponseData,
} from '../types';
// @AI-End As1qW 20261015 Claude Code

// @AI-Begin As2eR 20261015 Claude Code
/**
 * 构造 SQL 优化请求体：QueryEditor 与悬浮小助手共用，避免两处手写 payload 漂移。
 */
export const buildOptimizeRequest = (
  connectionId: number,
  sql: string,
  includeExecutionPlan = true
): SQLOptimizationRequest => ({
  connectionId,
  sql,
  includeExecutionPlan,
});
// @AI-End As2eR 20261015 Claude Code

// @AI-Begin As3tY 20261015 Claude Code
/** 调用 SQL 优化端点，返回业务数据体 */
export const requestSqlOptimization = async (
  connectionId: number,
  sql: string
): Promise<SQLOptimizationResponse> => {
  const result = await api.post('/ai/sql/optimize', buildOptimizeRequest(connectionId, sql));
  return result.data as SQLOptimizationResponse;
};
// @AI-End As3tY 20261015 Claude Code

// @AI-Begin As4yU 20261015 Claude Code
/** 构造 SQL 纠错请求体 */
export const buildErrorFixRequest = (
  connectionId: number,
  sql: string,
  errorMessage: string
): SQLErrorFixRequest => ({
  connectionId,
  sql,
  errorMessage,
});
// @AI-End As4yU 20261015 Claude Code

// @AI-Begin As5iO 20261015 Claude Code
/** 调用 SQL 错误修复端点，返回业务数据体 */
export const requestSqlErrorFix = async (
  connectionId: number,
  sql: string,
  errorMessage: string
): Promise<SQLErrorFixResponse> => {
  const result = await api.post(
    '/ai/sql/error-fix',
    buildErrorFixRequest(connectionId, sql, errorMessage)
  );
  return result.data as SQLErrorFixResponse;
};
// @AI-End As5iO 20261015 Claude Code

// @AI-Begin As6pA 20261015 Claude Code
/** NL2SQL 入参（悬浮小助手只暴露自然语言需求，其余走默认值） */
export interface SqlGenerationInput {
  connectionId: number;
  requirement: string;
  resultType?: string;
  preferredTables?: string[];
  limit?: number;
  includeExplanation?: boolean;
  businessContext?: string;
}

/**
 * 构造 NL2SQL 请求体：QueryEditor 生成弹窗与悬浮小助手共用同一处字段拼装。
 */
export const buildGenerationRequest = (input: SqlGenerationInput): SQLGenerationRequestPayload => ({
  connectionId: input.connectionId,
  requirement: input.requirement,
  resultType: input.resultType ?? 'SELECT',
  preferredTables: input.preferredTables,
  limit: input.limit ?? 100,
  includeExplanation: input.includeExplanation ?? true,
  businessContext: input.businessContext,
});
// @AI-End As6pA 20261015 Claude Code

// @AI-Begin As7sD 20261015 Claude Code
/** 调用 NL2SQL 生成端点，返回业务数据体 */
export const requestSqlGeneration = async (
  payload: SQLGenerationRequestPayload
): Promise<SQLGenerationResponseData> => {
  const result = await api.post('/ai/sql/generate', payload);
  return result.data as SQLGenerationResponseData;
};
// @AI-End As7sD 20261015 Claude Code
