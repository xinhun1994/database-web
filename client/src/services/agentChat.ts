// @AI-Begin Ac1hT 20261015 Claude Code
import api from '../utils/api';
import {
  AgentConversationHistory,
  AgentConversationInfo,
  AgentDecisionRequest,
  AgentPollResponse,
} from '../types';

/** 启动 agent 任务，返回 taskId */
export async function startAgentTask(
  connectionId: number | undefined,
  question: string,
  conversationId?: string
): Promise<string> {
  const res = await api.post('/ai/chat/agent/poll/start', {
    connectionId,
    question,
    conversationId,
  });
  return res.data?.taskId;
}

/** 拉取 afterSeq 之后的步骤事件与当前状态 */
export async function pollAgentTask(
  taskId: string,
  afterSeq: number
): Promise<AgentPollResponse> {
  const res = await api.get(`/ai/chat/agent/poll/${taskId}`, {
    params: { afterSeq },
  });
  return res.data as AgentPollResponse;
}

/** 提交写操作审批决定 */
export async function submitAgentDecision(
  taskId: string,
  payload: AgentDecisionRequest
): Promise<void> {
  await api.post(`/ai/chat/agent/tasks/${taskId}/decision`, payload);
}

/** 取消 agent 任务 */
export async function cancelAgentTask(taskId: string): Promise<void> {
  await api.post(`/ai/chat/agent/tasks/${taskId}/cancel`, {});
}

// @AI-Begin Ac2hT 20261015 Claude Code
/** 最近会话列表（connectionId 为空则全部） */
export async function listConversations(
  connectionId?: number
): Promise<AgentConversationInfo[]> {
  const res = await api.get('/ai/chat/agent/conversations', {
    params: connectionId !== undefined ? { connectionId } : undefined,
  });
  return (res.data || []) as AgentConversationInfo[];
}

/** 读取会话历史消息 */
export async function getConversationHistory(
  conversationId: string
): Promise<AgentConversationHistory> {
  const res = await api.get(`/ai/chat/agent/conversations/${conversationId}`);
  return res.data as AgentConversationHistory;
}
// @AI-End Ac2hT 20261015 Claude Code
// @AI-End Ac1hT 20261015 Claude Code
