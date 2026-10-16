// @AI-Begin Ac1new 20261015 Claude Code
import React, { useEffect, useRef, useState } from 'react';
import {
  Alert,
  Button,
  Card,
  Empty,
  Input,
  List,
  Select,
  Space,
  Spin,
  Typography,
  message,
} from 'antd';
import {
  ClearOutlined,
  PlusOutlined,
  RobotOutlined,
  SendOutlined,
  StopOutlined,
  UserOutlined,
} from '@ant-design/icons';
import ReactMarkdown from 'react-markdown';
import {
  AgentConversationInfo,
  AgentStepEvent,
  AgentHistoryMessage,
  ConnectionConfig,
} from '../types';
import api from '../utils/api';
import { useAIConfig } from '../contexts/AIConfigContext';
import { useAuth } from '../contexts/AuthContext';
import {
  cancelAgentTask,
  getConversationHistory,
  listConversations,
  pollAgentTask,
  startAgentTask,
  submitAgentDecision,
} from '../services/agentChat';
import AgentSteps from './floating-ai/AgentSteps';

const { TextArea } = Input;
const { Paragraph } = Typography;

interface AgentMessage {
  role: 'user' | 'assistant';
  content: string;
  steps?: AgentStepEvent[];
  isError?: boolean;
}

export interface AIChatPanelProps {
  /** 预填的数据库连接 ID（如从 QueryEditor 打开） */
  initialConnectionId?: number;
  /** 嵌入模式：隐藏外层 Card 标题栏 */
  embedded?: boolean;
  /** 默认 true：embedded 且预填连接时锁定下拉；悬浮窗传 false 允许自由切换连接 */
  lockConnection?: boolean;
  /** 加载态变化回调，供悬浮球显示回答进行中提示 */
  onLoadingChange?: (loading: boolean) => void;
}

const POLL_INTERVAL_MS = 700;
const MAX_POLL_FAILURES = 10;

/**
 * Agent 对话面板：AI 可自主调用工具查询数据库，写操作逐条等待人工批准。
 */
const AIChatPanel: React.FC<AIChatPanelProps> = ({
  initialConnectionId,
  embedded = false,
  lockConnection = true,
  onLoadingChange,
}) => {
  const { aiEnabled, features } = useAIConfig();
  const { user } = useAuth();
  const chatAvailable = aiEnabled && features.chat;
  const canWrite = user?.role === 'ADMIN' || user?.role === 'EXECUTE';

  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>(
    initialConnectionId
  );
  const [question, setQuestion] = useState('');
  const [messages, setMessages] = useState<AgentMessage[]>([]);
  const [running, setRunning] = useState(false);
  // @AI-Begin Ac2new 20261015 Claude Code
  const [conversationId, setConversationId] = useState<string | undefined>(undefined);
  const [conversations, setConversations] = useState<AgentConversationInfo[]>([]);
  const conversationIdRef = useRef<string | undefined>(undefined);
  // @AI-End Ac2new 20261015 Claude Code
  const [liveSteps, setLiveSteps] = useState<AgentStepEvent[]>([]);
  const [decidedStepIds, setDecidedStepIds] = useState<Record<string, boolean>>({});
  const [decidingStepId, setDecidingStepId] = useState<string | null>(null);

  const messagesEndRef = useRef<HTMLDivElement>(null);
  const pollTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const taskIdRef = useRef<string | null>(null);
  const lastSeqRef = useRef(-1);
  const pollFailCountRef = useRef(0);
  const liveStepsRef = useRef<AgentStepEvent[]>([]);

  useEffect(() => {
    if (initialConnectionId !== undefined) {
      setSelectedConnectionId(initialConnectionId);
    }
  }, [initialConnectionId]);

  // 加载连接列表：排除 redis/kafka（agent 一期仅支持关系型库）
  useEffect(() => {
    let cancelled = false;
    const loadConnections = async () => {
      try {
        const result = await api.get('/connection');
        // @AI-Begin Ac8new 20261015 Claude Code
        // agent 支持关系型库与 Redis/Kafka，连接类型由后端按工具组区分
        const list = result.data || [];
        // @AI-End Ac8new 20261015 Claude Code
        if (cancelled) {
          return;
        }
        setConnections(list);
        setSelectedConnectionId((prev) => {
          if (prev !== undefined) {
            return prev;
          }
          return list[0]?.id;
        });
      } catch (error: any) {
        message.error('加载连接列表失败: ' + (error.message || '未知错误'));
      }
    };
    loadConnections();
    return () => {
      cancelled = true;
    };
  }, []);

  // 卸载时停止轮询
  useEffect(() => {
    return () => stopPolling();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // @AI-Begin Ac3new 20261015 Claude Code
  // 打开历史会话：回放消息；若最近任务仍在运行/待确认则接续轮询
  const openConversation = async (info: AgentConversationInfo) => {
    stopPolling();
    try {
      const history = await getConversationHistory(info.conversationId);
      setConversationId(info.conversationId);
      conversationIdRef.current = info.conversationId;
      // 历史会话按其所属连接续聊（即使连接下拉尚未加载完成也先设值）
      if (history.conversation.connectionId !== undefined) {
        setSelectedConnectionId(history.conversation.connectionId);
      }
      setLiveSteps([]);
      liveStepsRef.current = [];
      setMessages(
        history.messages.map((m: AgentHistoryMessage) => ({
          role: m.role,
          content: m.content,
          isError: !!m.errorFlag,
          steps: parseHistorySteps(m.stepsJson),
        }))
      );
      const active =
        info.lastTaskStatus === 'thinking' || info.lastTaskStatus === 'waiting_confirm';
      if (active && info.lastTaskId) {
        try {
          const snapshot = await pollAgentTask(info.lastTaskId, -1);
          if (!snapshot.completed) {
            const maxSeq = snapshot.events.reduce(
              (max, event) => Math.max(max, event.seq),
              -1
            );
            lastSeqRef.current = maxSeq;
            taskIdRef.current = info.lastTaskId;
            setRunning(true);
            pollTimerRef.current = setInterval(pollOnce, POLL_INTERVAL_MS);
          }
        } catch {
          // 任务已随重启丢失：历史保持只读，待确认步骤显示为已过期
        }
      }
    } catch (error: any) {
      message.error('加载历史会话失败: ' + (error?.message || '未知错误'));
    }
  };

  const parseHistorySteps = (stepsJson?: string): AgentStepEvent[] | undefined => {
    if (!stepsJson) {
      return undefined;
    }
    try {
      const parsed = JSON.parse(stepsJson);
      return Array.isArray(parsed) ? parsed : undefined;
    } catch {
      return undefined;
    }
  };

  // 首次进入自动加载最近会话
  const autoLoadedRef = useRef(false);
  const refreshConversations = async (autoOpen: boolean) => {
    try {
      const list = await listConversations(selectedConnectionId);
      setConversations(list);
      if (autoOpen && !autoLoadedRef.current && list.length > 0) {
        autoLoadedRef.current = true;
        openConversation(list[0]);
      }
    } catch {
      // 历史加载失败不影响新对话
    }
  };
  // @AI-End Ac3new 20261015 Claude Code

  // @AI-Begin Ac4new 20261015 Claude Code
  // 挂载后加载一次最近会话；连接切换时只刷新下拉，不强制切换会话
  useEffect(() => {
    refreshConversations(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  // @AI-End Ac4new 20261015 Claude Code

  useEffect(() => {
    onLoadingChange?.(running);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [running]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, liveSteps, running]);

  const stopPolling = () => {
    if (pollTimerRef.current) {
      clearInterval(pollTimerRef.current);
      pollTimerRef.current = null;
    }
  };

  const finishTask = (content: string, steps: AgentStepEvent[], isError = false) => {
    stopPolling();
    taskIdRef.current = null;
    setMessages((prev) => [...prev, { role: 'assistant', content, steps, isError }]);
    setLiveSteps([]);
    lastSeqRef.current = -1;
    setRunning(false);
  };

  const pollOnce = async () => {
    const taskId = taskIdRef.current;
    if (!taskId) {
      return;
    }
    try {
      const data = await pollAgentTask(taskId, lastSeqRef.current);
      pollFailCountRef.current = 0;
      if (data.events && data.events.length > 0) {        setLiveSteps((prev) => {
          const known = new Set(prev.map((s) => s.seq));
          const merged = [...prev];
          data.events.forEach((event) => {
            if (!known.has(event.seq)) {
              merged.push(event);
              lastSeqRef.current = Math.max(lastSeqRef.current, event.seq);
            }
          });
          merged.sort((a, b) => a.seq - b.seq);
          liveStepsRef.current = merged;
          return merged;
        });
      }
      if (data.completed) {
        // @AI-Begin Ac5new 20261015 Claude Code
        if (data.conversationId) {
          setConversationId(data.conversationId);
          conversationIdRef.current = data.conversationId;
        }
        refreshConversations(false);
        // @AI-End Ac5new 20261015 Claude Code
        const isError = data.status === 'error' || data.status === 'cancelled';
        finishTask(
          data.answer || data.errorMessage || (isError ? '任务结束' : ''),
          liveStepsRef.current,
          isError
        );
      }
    } catch (error: any) {
      pollFailCountRef.current += 1;
      if (pollFailCountRef.current >= MAX_POLL_FAILURES) {
        finishTask('AI 任务状态获取失败，请稍后重试', liveStepsRef.current, true);
      } else {
        console.error('轮询 agent 任务失败:', error);
      }
    }
  };

  const handleSend = async () => {
    const questionText = question.trim();
    if (!questionText) {
      message.warning('请输入问题');
      return;
    }
    if (!chatAvailable) {
      message.warning('AI 对话功能已禁用');
      return;
    }
    if (selectedConnectionId === undefined) {
      message.warning('请先选择数据库连接');
      return;
    }

    setQuestion('');
    setDecidedStepIds({});
    setMessages((prev) => [...prev, { role: 'user', content: questionText }]);
    setLiveSteps([]);
    liveStepsRef.current = [];
    lastSeqRef.current = -1;
    pollFailCountRef.current = 0;
    setRunning(true);

    try {
      const taskId = await startAgentTask(
        selectedConnectionId,
        questionText,
        conversationId
      );
      taskIdRef.current = taskId;
      await pollOnce();
      pollTimerRef.current = setInterval(pollOnce, POLL_INTERVAL_MS);
    } catch (error: any) {
      const text = error?.message || 'AI 任务启动失败';
      setMessages((prev) => [...prev, { role: 'assistant', content: text, isError: true }]);
      setRunning(false);
    }
  };

  const handleCancel = async () => {
    const taskId = taskIdRef.current;
    stopPolling();
    if (taskId) {
      try {
        await cancelAgentTask(taskId);
      } catch {
        // 取消请求失败不阻塞本地收尾
      }
      finishTask('任务已取消', liveStepsRef.current, true);
    }
  };

  const handleDecision = async (
    stepId: string,
    approved: boolean,
    editedSql?: string
  ) => {
    const taskId = taskIdRef.current;
    if (!taskId) {
      return;
    }
    setDecidingStepId(stepId);
    try {
      await submitAgentDecision(taskId, { stepId, approved, editedSql });
      setDecidedStepIds((prev) => ({ ...prev, [stepId]: true }));
    } catch (error: any) {
      message.error('提交审批决定失败: ' + (error?.message || '未知错误'));
    } finally {
      setDecidingStepId(null);
    }
  };

  const handleClear = () => {
    stopPolling();
    setMessages([]);
    setLiveSteps([]);
    setDecidedStepIds({});
    // @AI-Begin Ac6new 20261015 Claude Code
    // 清空后开始新会话（历史仍可从下拉切回）
    setConversationId(undefined);
    conversationIdRef.current = undefined;
    autoLoadedRef.current = true;
    // @AI-End Ac6new 20261015 Claude Code
    taskIdRef.current = null;
    setRunning(false);
  };

  const toolbar = (
    <Space wrap>
      <Select
        placeholder="选择数据库连接"
        style={{ width: embedded ? 180 : 200 }}
        value={selectedConnectionId}
        onChange={setSelectedConnectionId}
        showSearch
        optionFilterProp="label"
        disabled={
          running || (embedded && initialConnectionId !== undefined && lockConnection)
        }
        options={connections.map((conn) => ({
          value: conn.id,
          label: `${conn.name} (${conn.databaseType})`,
        }))}
      />
      {/* @AI-Begin Ac7new 20261015 Claude Code */}
      <Select
        placeholder="历史会话"
        style={{ width: 150 }}
        value={conversationId}
        onChange={(id) => {
          const target = conversations.find((c) => c.conversationId === id);
          if (target) {
            openConversation(target);
          }
        }}
        allowClear
        showSearch
        optionFilterProp="title"
        options={conversations.map((c) => ({
          value: c.conversationId,
          label: c.title || c.conversationId,
        }))}
      />
      <Button
        icon={<PlusOutlined />}
        onClick={() => {
          stopPolling();
          setConversationId(undefined);
          conversationIdRef.current = undefined;
          setMessages([]);
          setLiveSteps([]);
          liveStepsRef.current = [];
          taskIdRef.current = null;
          setRunning(false);
        }}
      >
        新对话
      </Button>
      {/* @AI-End Ac7new 20261015 Claude Code */}
      <Button icon={<ClearOutlined />} onClick={handleClear}>
        清空
      </Button>
      {running && (
        <Button danger icon={<StopOutlined />} onClick={handleCancel}>
          中止任务
        </Button>
      )}
    </Space>
  );

  const body = (
    <>
      {!chatAvailable && (
        <Alert
          message="AI 对话功能已禁用"
          description="AI 功能已被管理员禁用，请联系管理员以启用此功能。"
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
        />
      )}

      <div
        style={{
          flex: 1,
          overflowY: 'auto',
          padding: embedded ? '8px 0' : '16px',
          backgroundColor: '#f5f5f5',
          borderRadius: 4,
          marginBottom: 16,
          minHeight: embedded ? 320 : 400,
        }}
      >
        {messages.length === 0 && !running && (
          <Empty
            description={
              !chatAvailable
                ? 'AI 对话功能已禁用'
                : '用自然语言交代数据库任务，AI 会自主查询；写操作会先请你确认。'
            }
            style={{ marginTop: embedded ? 40 : 100 }}
          />
        )}

        <List
          dataSource={messages}
          renderItem={(msg) => (
            <div
              style={{
                marginBottom: 16,
                display: 'flex',
                flexDirection: msg.role === 'user' ? 'row-reverse' : 'row',
              }}
            >
              <div style={{ display: 'flex', gap: 12, maxWidth: '92%', flexDirection: msg.role === 'user' ? 'row-reverse' : 'row' }}>
                <div
                  style={{
                    width: 36,
                    height: 36,
                    borderRadius: '50%',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    backgroundColor: msg.role === 'user' ? '#1890ff' : '#52c41a',
                    color: '#fff',
                    flexShrink: 0,
                  }}
                >
                  {msg.role === 'user' ? <UserOutlined /> : <RobotOutlined />}
                </div>
                <div
                  style={{
                    backgroundColor: msg.role === 'user' ? '#1890ff' : '#fff',
                    color: msg.role === 'user' ? '#fff' : '#000',
                    padding: '10px 14px',
                    borderRadius: 8,
                    boxShadow: '0 2px 8px rgba(0,0,0,0.08)',
                    wordBreak: 'break-word',
                    minWidth: 0,
                  }}
                >
                  {msg.steps && msg.steps.length > 0 && (
                    <div style={{ marginBottom: 8 }}>
                      <AgentSteps
                        steps={msg.steps}
                        canWrite={canWrite}
                        decidedStepIds={{}}
                        onDecision={() => undefined}
                        live={false}
                      />
                    </div>
                  )}
                  {msg.role === 'assistant' ? (
                    msg.isError ? (
                      <Paragraph style={{ margin: 0, color: '#cf1322' }}>
                        {msg.content}
                      </Paragraph>
                    ) : (
                      <div className="markdown-body" style={{ fontSize: 13 }}>
                        <ReactMarkdown>{msg.content}</ReactMarkdown>
                      </div>
                    )
                  ) : (
                    <Paragraph style={{ margin: 0, color: '#fff', whiteSpace: 'pre-wrap' }}>
                      {msg.content}
                    </Paragraph>
                  )}
                </div>
              </div>
            </div>
          )}
        />

        {running && (
          <div style={{ padding: '0 8px 12px' }}>
            <AgentSteps
              steps={liveSteps}
              canWrite={canWrite}
              decidedStepIds={decidedStepIds}
              decidingStepId={decidingStepId}
              onDecision={handleDecision}
            />
            {liveSteps.length === 0 && (
              <div style={{ padding: 16, textAlign: 'center' }}>
                <Spin size="small" />
                <span style={{ marginLeft: 8, color: '#666' }}>AI 正在分析任务…</span>
              </div>
            )}
          </div>
        )}

        <div ref={messagesEndRef} />
      </div>

      <Space.Compact style={{ width: '100%' }}>
        <TextArea
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder={
            !chatAvailable
              ? 'AI 对话功能已禁用'
              : '描述数据库任务，Enter 发送，Shift+Enter 换行'
          }
          autoSize={{ minRows: 2, maxRows: 5 }}
          onPressEnter={(e) => {
            if (e.shiftKey) {
              return;
            }
            e.preventDefault();
            if (chatAvailable && !running) {
              handleSend();
            }
          }}
          disabled={!chatAvailable || running}
        />
        <Button
          type="primary"
          icon={<SendOutlined />}
          onClick={handleSend}
          loading={running}
          disabled={!chatAvailable}
          style={{ height: 'auto' }}
        >
          发送
        </Button>
      </Space.Compact>
    </>
  );

  if (embedded) {
    return (
      <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
        <div style={{ marginBottom: 12 }}>{toolbar}</div>
        {body}
      </div>
    );
  }

  return (
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
      <Card
        title={
          <Space>
            <RobotOutlined />
            <span>AI 智能助手</span>
          </Space>
        }
        extra={toolbar}
        style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
        bodyStyle={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}
      >
        {body}
      </Card>
    </div>
  );
};

export default AIChatPanel;
// @AI-End Ac1new 20261015 Claude Code
