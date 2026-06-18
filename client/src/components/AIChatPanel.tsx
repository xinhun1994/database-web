import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  Card,
  Input,
  Button,
  Space,
  message,
  Select,
  Typography,
  List,
  Spin,
  Empty,
  Tag,
  Alert,
} from 'antd';
import {
  SendOutlined,
  RobotOutlined,
  UserOutlined,
  ReloadOutlined,
  ClearOutlined,
} from '@ant-design/icons';
import { ConnectionConfig, ChatRequest, ChatPollResponse } from '../types';
import api from '../utils/api';
import { useAIConfig } from '../contexts/AIConfigContext';

const { TextArea } = Input;
const { Paragraph } = Typography;

interface Message {
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
  conversationId?: string;
  suggestedQuestions?: string[];
  relatedTables?: string[];
}

export interface AIChatPanelProps {
  /** 预填的数据库连接 ID（如从 QueryEditor 打开） */
  initialConnectionId?: number;
  /** 嵌入模式：隐藏外层 Card 标题栏，适合 Drawer */
  embedded?: boolean;
}

const AIChatPanel: React.FC<AIChatPanelProps> = ({
  initialConnectionId,
  embedded = false,
}) => {
  const { aiEnabled, features } = useAIConfig();
  const chatAvailable = aiEnabled && features.chat;
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>(
    initialConnectionId
  );
  const [question, setQuestion] = useState<string>('');
  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [isThinking, setIsThinking] = useState(false);
  const [currentAnswer, setCurrentAnswer] = useState<string>('');
  const [currentConversationId, setCurrentConversationId] = useState<string | undefined>();
  const [suggestedQuestions, setSuggestedQuestions] = useState<string[]>([]);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const pollIntervalRef = useRef<NodeJS.Timeout | null>(null);

  useEffect(() => {
    if (initialConnectionId !== undefined) {
      setSelectedConnectionId(initialConnectionId);
    }
  }, [initialConnectionId]);

  useEffect(() => {
    const loadConnections = async () => {
      try {
        const result = await api.get('/connection');
        const filteredConnections = (result.data || []).filter(
          (conn: ConnectionConfig) => conn.databaseType !== 'redis'
        );
        setConnections(filteredConnections);
      } catch (error: any) {
        message.error('加载连接列表失败: ' + (error.message || '未知错误'));
      }
    };
    loadConnections();
  }, []);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, currentAnswer, isLoading]);

  const handleChatPoll = useCallback(async (request: ChatRequest) => {
    if (!chatAvailable) {
      message.warning('AI对话功能已禁用');
      return;
    }

    if (pollIntervalRef.current) {
      clearInterval(pollIntervalRef.current);
      pollIntervalRef.current = null;
    }

    setIsLoading(true);
    setIsThinking(true);
    setCurrentAnswer('');
    setSuggestedQuestions([]);

    const userMessage: Message = {
      role: 'user',
      content: request.question,
      timestamp: new Date(),
    };
    setMessages((prev) => [...prev, userMessage]);

    try {
      const startResponse = await api.post('/ai/chat/poll/start', {
        connectionId: request.connectionId,
        question: request.question,
        conversationId: request.conversationId || currentConversationId,
      });

      const taskId = startResponse.data?.taskId;
      if (!taskId) {
        throw new Error('启动任务失败：未返回任务ID');
      }

      let lastLength = 0;

      const poll = async () => {
        try {
          const pollResponse = await api.get<ChatPollResponse>(
            `/ai/chat/poll/${taskId}/incremental`,
            { params: { lastLength } }
          );

          const data = pollResponse.data;
          if (!data) {
            return;
          }

          if (data.status === 'thinking') {
            setIsThinking(true);
          } else if (data.status === 'streaming') {
            setIsThinking(false);
            if (data.incrementalContent) {
              setCurrentAnswer((prev) => prev + data.incrementalContent);
              lastLength = data.currentContent.length;
            }
          } else if (data.status === 'complete' && data.completed) {
            setIsThinking(false);
            setIsLoading(false);

            if (data.response) {
              const assistantMessage: Message = {
                role: 'assistant',
                content: data.response.answer || data.currentContent,
                timestamp: new Date(),
                conversationId: data.response.conversationId,
                suggestedQuestions: data.response.suggestedQuestions,
                relatedTables: data.response.relatedTables,
              };

              if (data.response.conversationId) {
                setCurrentConversationId(data.response.conversationId);
              }
              if (data.response.suggestedQuestions) {
                setSuggestedQuestions(data.response.suggestedQuestions);
              }

              setMessages((prev) => [...prev, assistantMessage]);
            }

            setCurrentAnswer('');

            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
          } else if (data.status === 'error' && data.completed) {
            setIsLoading(false);
            setIsThinking(false);
            setCurrentAnswer('');

            const errorMsg = data.errorMessage || 'AI响应失败';
            message.error(errorMsg);
            setMessages((prev) => [
              ...prev,
              {
                role: 'assistant',
                content: `错误: ${errorMsg}`,
                timestamp: new Date(),
              },
            ]);

            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
          }
        } catch (error: any) {
          console.error('轮询失败:', error);
        }
      };

      await poll();
      pollIntervalRef.current = setInterval(poll, 500);
    } catch (error: any) {
      const errorMsg = error.message || 'AI响应失败';
      message.error(errorMsg);
      setMessages((prev) => [
        ...prev,
        {
          role: 'assistant',
          content: `错误: ${errorMsg}`,
          timestamp: new Date(),
        },
      ]);
      setIsLoading(false);
      setIsThinking(false);
      setCurrentAnswer('');
    }
  }, [chatAvailable, currentConversationId]);

  const handleSend = () => {
    if (!question.trim()) {
      message.warning('请输入问题');
      return;
    }
    if (!chatAvailable) {
      message.warning('AI对话功能已禁用');
      return;
    }

    const request: ChatRequest = {
      connectionId: selectedConnectionId,
      question: question.trim(),
      conversationId: currentConversationId,
    };

    setQuestion('');
    handleChatPoll(request);
  };

  const handleUseSuggestedQuestion = (suggestedQuestion: string) => {
    if (!chatAvailable) {
      message.warning('AI对话功能已禁用');
      return;
    }
    setQuestion(suggestedQuestion);
    handleChatPoll({
      connectionId: selectedConnectionId,
      question: suggestedQuestion,
      conversationId: currentConversationId,
    });
  };

  const handleClear = () => {
    setMessages([]);
    setCurrentAnswer('');
    setCurrentConversationId(undefined);
    setSuggestedQuestions([]);
    setIsThinking(false);
    if (pollIntervalRef.current) {
      clearInterval(pollIntervalRef.current);
      pollIntervalRef.current = null;
    }
    setIsLoading(false);
  };

  const handleRegenerate = () => {
    if (messages.length === 0) return;
    const lastUserMessage = [...messages].reverse().find((msg) => msg.role === 'user');
    if (lastUserMessage) {
      setMessages((prev) =>
        prev.filter((msg, index) => !(index >= prev.length - 2 && msg.role === 'assistant'))
      );
      handleChatPoll({
        connectionId: selectedConnectionId,
        question: lastUserMessage.content,
        conversationId: currentConversationId,
      });
    }
  };

  const toolbar = (
    <Space wrap>
      <Select
        placeholder="选择数据库连接（可选）"
        style={{ width: embedded ? 180 : 200 }}
        value={selectedConnectionId}
        onChange={setSelectedConnectionId}
        allowClear
        showSearch
        disabled={embedded && initialConnectionId !== undefined}
        filterOption={(input, option) => {
          const conn = connections.find((c) => c.id === option?.value);
          if (!conn) return false;
          const searchText = input.toLowerCase();
          return (
            conn.name?.toLowerCase().includes(searchText) ||
            conn.databaseType?.toLowerCase().includes(searchText) ||
            false
          );
        }}
      >
        {connections.map((conn) => (
          <Select.Option key={conn.id} value={conn.id}>
            {conn.name} ({conn.databaseType})
          </Select.Option>
        ))}
      </Select>
      <Button icon={<ClearOutlined />} onClick={handleClear} disabled={isLoading}>
        清空
      </Button>
      {messages.length > 0 && (
        <Button icon={<ReloadOutlined />} onClick={handleRegenerate} disabled={isLoading}>
          重新生成
        </Button>
      )}
    </Space>
  );

  const body = (
    <>
      {!chatAvailable && (
        <Alert
          message="AI对话功能已禁用"
          description="AI功能已被管理员禁用，请联系管理员以启用此功能。"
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
        {messages.length === 0 && !isLoading && (
          <Empty
            description={
              !chatAvailable
                ? 'AI对话功能已禁用'
                : '询问数据库结构、SQL 写法或业务问题，AI 将结合当前连接 Schema 回答。'
            }
            style={{ marginTop: embedded ? 40 : 100 }}
          />
        )}

        <List
          dataSource={messages}
          renderItem={(msg, index) => (
            <div
              key={index}
              style={{
                marginBottom: 16,
                display: 'flex',
                flexDirection: msg.role === 'user' ? 'row-reverse' : 'row',
              }}
            >
              <div
                style={{
                  display: 'flex',
                  flexDirection: msg.role === 'user' ? 'row-reverse' : 'row',
                  maxWidth: '85%',
                  gap: 12,
                }}
              >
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
                    whiteSpace: 'pre-wrap',
                    wordBreak: 'break-word',
                  }}
                >
                  <Paragraph style={{ margin: 0, color: msg.role === 'user' ? '#fff' : '#000' }}>
                    {msg.content}
                  </Paragraph>
                  {msg.relatedTables && msg.relatedTables.length > 0 && (
                    <div style={{ marginTop: 8 }}>
                      <Space wrap>
                        {msg.relatedTables.map((table, idx) => (
                          <Tag key={idx} color="blue">
                            {table}
                          </Tag>
                        ))}
                      </Space>
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}
        />

        {isLoading && currentAnswer && (
          <Paragraph style={{ padding: '0 8px' }}>{currentAnswer}</Paragraph>
        )}

        {isLoading && !currentAnswer && (
          <div style={{ padding: 16, textAlign: 'center' }}>
            <Spin size="small" />
            <span style={{ marginLeft: 8, color: '#666' }}>AI 正在思考中...</span>
          </div>
        )}

        <div ref={messagesEndRef} />
      </div>

      {suggestedQuestions.length > 0 && (
        <Space wrap style={{ marginBottom: 12 }}>
          {suggestedQuestions.map((sq, idx) => (
            <Button
              key={idx}
              type="dashed"
              size="small"
              onClick={() => handleUseSuggestedQuestion(sq)}
              disabled={isLoading}
            >
              {sq}
            </Button>
          ))}
        </Space>
      )}

      <Space.Compact style={{ width: '100%' }}>
        <TextArea
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder={
            !chatAvailable ? 'AI对话功能已禁用' : '输入问题，Enter 发送，Shift+Enter 换行'
          }
          autoSize={{ minRows: 2, maxRows: 5 }}
          onPressEnter={(e) => {
            if (e.shiftKey) return;
            e.preventDefault();
            if (chatAvailable) handleSend();
          }}
          disabled={!chatAvailable || isLoading}
        />
        <Button
          type="primary"
          icon={<SendOutlined />}
          onClick={handleSend}
          loading={isLoading}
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
            <span>AI 智能问答</span>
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
