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
} from 'antd';
import {
  SendOutlined,
  RobotOutlined,
  UserOutlined,
  ReloadOutlined,
  ClearOutlined,
} from '@ant-design/icons';
import { ConnectionConfig, ChatRequest, StreamMessage, ChatPollResponse } from '../types';
import api from '../utils/api';
import { useAIConfig } from '../contexts/AIConfigContext';
import { Alert } from 'antd';

const { TextArea } = Input;
const { Title, Paragraph } = Typography;

interface Message {
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
  conversationId?: string;
  suggestedQuestions?: string[];
  relatedTables?: string[];
}

const AIChat: React.FC = () => {
  const { aiEnabled, features } = useAIConfig();
  const chatAvailable = aiEnabled && features.chat;
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [question, setQuestion] = useState<string>('');
  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [isThinking, setIsThinking] = useState(false);
  const [currentAnswer, setCurrentAnswer] = useState<string>('');
  const [currentConversationId, setCurrentConversationId] = useState<string | undefined>();
  const [suggestedQuestions, setSuggestedQuestions] = useState<string[]>([]);
  const [relatedTables, setRelatedTables] = useState<string[]>([]);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  const pollIntervalRef = useRef<NodeJS.Timeout | null>(null);

  // 加载连接列表
  useEffect(() => {
    const loadConnections = async () => {
      try {
        const result = await api.get('/connection');
        // 排除Redis类型的连接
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

  // 自动滚动到底部
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, currentAnswer, isLoading]);

  // 处理轮询响应
  const handleChatPoll = useCallback(async (request: ChatRequest) => {
    if (!chatAvailable) {
      message.warning('AI对话功能已禁用');
      return;
    }
    
    // 清除之前的轮询
    if (pollIntervalRef.current) {
      clearInterval(pollIntervalRef.current);
      pollIntervalRef.current = null;
    }

    setIsLoading(true);
    setIsThinking(true);
    setCurrentAnswer('');
    setSuggestedQuestions([]);
    setRelatedTables([]);

    // 添加用户消息
    const userMessage: Message = {
      role: 'user',
      content: request.question,
      timestamp: new Date(),
    };
    setMessages((prev) => [...prev, userMessage]);

    try {
      // 1. 启动任务
      const startResponse = await api.post('/ai/chat/poll/start', {
        connectionId: request.connectionId,
        question: request.question,
        conversationId: request.conversationId || currentConversationId,
      });

      const taskId = startResponse.data?.taskId;
      if (!taskId) {
        throw new Error('启动任务失败：未返回任务ID');
      }

      let lastLength = 0; // 记录上次接收的内容长度

      // 2. 开始轮询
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

          // 更新状态
          if (data.status === 'thinking') {
            setIsThinking(true);
          } else if (data.status === 'streaming') {
            setIsThinking(false);
            // 更新增量内容
            if (data.incrementalContent) {
              setCurrentAnswer((prev) => prev + data.incrementalContent);
              lastLength = data.currentContent.length;
            }
          } else if (data.status === 'complete' && data.completed) {
            // 任务完成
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
              if (data.response.relatedTables) {
                setRelatedTables(data.response.relatedTables);
              }

              setMessages((prev) => [...prev, assistantMessage]);
            }

            setCurrentAnswer('');
            
            // 清除轮询
            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
          } else if (data.status === 'error' && data.completed) {
            // 任务出错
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

            // 清除轮询
            if (pollIntervalRef.current) {
              clearInterval(pollIntervalRef.current);
              pollIntervalRef.current = null;
            }
          }
        } catch (error: any) {
          console.error('轮询失败:', error);
          // 轮询失败不中断，继续尝试
        }
      };

      // 立即执行一次轮询
      await poll();

      // 设置定时轮询，每500ms轮询一次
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

  // 发送消息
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

  // 使用建议问题
  const handleUseSuggestedQuestion = (suggestedQuestion: string) => {
    if (!chatAvailable) {
      message.warning('AI对话功能已禁用');
      return;
    }
    setQuestion(suggestedQuestion);
    const request: ChatRequest = {
      connectionId: selectedConnectionId,
      question: suggestedQuestion,
      conversationId: currentConversationId,
    };
    handleChatPoll(request);
  };

  // 清空对话
  const handleClear = () => {
    setMessages([]);
    setCurrentAnswer('');
    setCurrentConversationId(undefined);
    setSuggestedQuestions([]);
    setRelatedTables([]);
    setIsThinking(false);
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    if (pollIntervalRef.current) {
      clearInterval(pollIntervalRef.current);
      pollIntervalRef.current = null;
    }
    setIsLoading(false);
  };

  // 重新生成
  const handleRegenerate = () => {
    if (messages.length === 0) return;
    const lastUserMessage = [...messages].reverse().find((msg) => msg.role === 'user');
    if (lastUserMessage) {
      const request: ChatRequest = {
        connectionId: selectedConnectionId,
        question: lastUserMessage.content,
        conversationId: currentConversationId,
      };
      // 移除最后一条用户消息和助手消息
      setMessages((prev) => {
        const filtered = prev.filter(
          (msg, index) => !(index >= prev.length - 2 && msg.role === 'assistant')
        );
        return filtered;
      });
      handleChatPoll(request);
    }
  };

  return (
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
      <Card
        title={
          <Space>
            <RobotOutlined />
            <span>AI 智能问答</span>
          </Space>
        }
        extra={
          <Space>
            <Select
              placeholder="选择数据库连接（可选）"
              style={{ width: 200 }}
              value={selectedConnectionId}
              onChange={setSelectedConnectionId}
              allowClear
              showSearch
              filterOption={(input, option) => {
                const conn = connections.find(c => c.id === option?.value);
                if (!conn) return false;
                const searchText = input.toLowerCase();
                return (
                  conn.name?.toLowerCase().includes(searchText) ||
                  conn.databaseType?.toLowerCase().includes(searchText) ||
                  conn.host?.toLowerCase().includes(searchText) ||
                  conn.database?.toLowerCase().includes(searchText) ||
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
            <Button
              icon={<ClearOutlined />}
              onClick={handleClear}
              disabled={isLoading}
            >
              清空对话
            </Button>
            {messages.length > 0 && (
              <Button
                icon={<ReloadOutlined />}
                onClick={handleRegenerate}
                disabled={isLoading}
              >
                重新生成
              </Button>
            )}
          </Space>
        }
        style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
        bodyStyle={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}
      >
        {/* AI功能禁用提示 */}
        {!chatAvailable && (
          <Alert
            message="AI对话功能已禁用"
            description="AI功能已被管理员禁用，请联系管理员以启用此功能。"
            type="warning"
            showIcon
            style={{ marginBottom: '16px' }}
          />
        )}
        
        {/* 消息列表 */}
        <div
          style={{
            flex: 1,
            overflowY: 'auto',
            padding: '16px',
            backgroundColor: '#f5f5f5',
            borderRadius: '4px',
            marginBottom: '16px',
          }}
        >
          {messages.length === 0 && !isLoading && (
            <Empty
              description={
                !chatAvailable
                  ? 'AI对话功能已禁用，无法使用智能问答功能'
                  : '开始与 AI 对话吧！你可以询问数据库相关问题，AI 会帮助你分析和解答。'
              }
              style={{ marginTop: '100px' }}
            />
          )}

          <List
            dataSource={messages}
            renderItem={(msg, index) => (
              <div
                key={index}
                style={{
                  marginBottom: '16px',
                  display: 'flex',
                  flexDirection: msg.role === 'user' ? 'row-reverse' : 'row',
                }}
              >
                <div
                  style={{
                    display: 'flex',
                    flexDirection: msg.role === 'user' ? 'row-reverse' : 'row',
                    maxWidth: '80%',
                    gap: '12px',
                  }}
                >
                  <div
                    style={{
                      width: '40px',
                      height: '40px',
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
                      padding: '12px 16px',
                      borderRadius: '8px',
                      boxShadow: '0 2px 8px rgba(0,0,0,0.1)',
                      whiteSpace: 'pre-wrap',
                      wordBreak: 'break-word',
                    }}
                  >
                    <Paragraph
                      style={{
                        margin: 0,
                        color: msg.role === 'user' ? '#fff' : '#000',
                      }}
                    >
                      {msg.content}
                    </Paragraph>
                    {msg.relatedTables && msg.relatedTables.length > 0 && (
                      <div style={{ marginTop: '8px' }}>
                        <Space wrap>
                          {msg.relatedTables.map((table, idx) => (
                            <Tag key={idx} color="blue">
                              {table}
                            </Tag>
                          ))}
                        </Space>
                      </div>
                    )}
                    <div
                      style={{
                        fontSize: '12px',
                        opacity: 0.7,
                        marginTop: '8px',
                      }}
                    >
                      {msg.timestamp.toLocaleTimeString()}
                    </div>
                  </div>
                </div>
              </div>
            )}
          />

          {/* 当前正在生成的答案 */}
          {isLoading && currentAnswer && (
            <div
              style={{
                marginBottom: '16px',
                display: 'flex',
                flexDirection: 'row',
              }}
            >
              <div
                style={{
                  display: 'flex',
                  flexDirection: 'row',
                  maxWidth: '80%',
                  gap: '12px',
                }}
              >
                <div
                  style={{
                    width: '40px',
                    height: '40px',
                    borderRadius: '50%',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    backgroundColor: '#52c41a',
                    color: '#fff',
                    flexShrink: 0,
                  }}
                >
                  <RobotOutlined />
                </div>
                <div
                  style={{
                    backgroundColor: '#fff',
                    padding: '12px 16px',
                    borderRadius: '8px',
                    boxShadow: '0 2px 8px rgba(0,0,0,0.1)',
                    whiteSpace: 'pre-wrap',
                    wordBreak: 'break-word',
                  }}
                >
                  <Paragraph style={{ margin: 0 }}>
                    {currentAnswer}
                    <span
                      style={{
                        display: 'inline-block',
                        width: '8px',
                        height: '16px',
                        backgroundColor: '#1890ff',
                        marginLeft: '4px',
                        animation: 'blink 1s infinite',
                      }}
                    />
                  </Paragraph>
                </div>
              </div>
            </div>
          )}

          {/* 加载中指示器 - 显示思考过程 */}
          {isLoading && !currentAnswer && (
            <div
              style={{
                marginBottom: '16px',
                display: 'flex',
                flexDirection: 'row',
              }}
            >
              <div
                style={{
                  display: 'flex',
                  flexDirection: 'row',
                  maxWidth: '80%',
                  gap: '12px',
                }}
              >
                <div
                  style={{
                    width: '40px',
                    height: '40px',
                    borderRadius: '50%',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    backgroundColor: '#52c41a',
                    color: '#fff',
                    flexShrink: 0,
                  }}
                >
                  <RobotOutlined />
                </div>
                <div
                  style={{
                    backgroundColor: '#fff',
                    padding: '12px 16px',
                    borderRadius: '8px',
                    boxShadow: '0 2px 8px rgba(0,0,0,0.1)',
                    display: 'flex',
                    alignItems: 'center',
                    gap: '8px',
                  }}
                >
                  <Spin size="small" />
                  <span style={{ color: '#666' }}>AI 正在思考中...</span>
                </div>
              </div>
            </div>
          )}

          <div ref={messagesEndRef} />
        </div>

        {/* 建议问题 */}
        {suggestedQuestions && suggestedQuestions.length > 0 && (
          <div style={{ marginBottom: '16px' }}>
            <Title level={5}>建议问题：</Title>
            <Space wrap>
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
          </div>
        )}

        {/* 输入区域 */}
        <Space.Compact style={{ width: '100%' }}>
          <TextArea
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder={
              !chatAvailable
                ? 'AI对话功能已禁用，无法使用'
                : '输入你的问题，按 Enter 发送，Shift+Enter 换行...'
            }
            autoSize={{ minRows: 2, maxRows: 6 }}
            onPressEnter={(e) => {
              if (e.shiftKey) {
                return; // Shift+Enter 换行
              }
              e.preventDefault();
              if (chatAvailable) {
                handleSend();
              } else {
                message.warning('AI对话功能已禁用，无法发送消息');
              }
            }}
            disabled={!chatAvailable || isLoading}
            style={{ flex: 1 }}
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
      </Card>

      <style>{`
        @keyframes blink {
          0%, 50% { opacity: 1; }
          51%, 100% { opacity: 0; }
        }
      `}</style>
    </div>
  );
};

export default AIChat;

