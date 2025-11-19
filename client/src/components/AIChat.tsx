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
import { ConnectionConfig, ChatRequest, StreamMessage } from '../types';
import api from '../utils/api';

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
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [question, setQuestion] = useState<string>('');
  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [currentAnswer, setCurrentAnswer] = useState<string>('');
  const [currentConversationId, setCurrentConversationId] = useState<string | undefined>();
  const [suggestedQuestions, setSuggestedQuestions] = useState<string[]>([]);
  const [relatedTables, setRelatedTables] = useState<string[]>([]);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const abortControllerRef = useRef<AbortController | null>(null);

  // 加载连接列表
  useEffect(() => {
    const loadConnections = async () => {
      try {
        const result = await api.get('/connection');
        setConnections(result.data || []);
      } catch (error: any) {
        message.error('加载连接列表失败: ' + (error.message || '未知错误'));
      }
    };
    loadConnections();
  }, []);

  // 自动滚动到底部
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, currentAnswer]);

  // 处理流式响应
  const handleChatStream = useCallback(async (request: ChatRequest) => {
    // 取消之前的请求
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    abortControllerRef.current = new AbortController();

    setIsLoading(true);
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
      const response = await fetch('/api/ai/chat/stream', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${localStorage.getItem('token')}`,
        },
        body: JSON.stringify({
          connectionId: request.connectionId,
          question: request.question,
          conversationId: request.conversationId || currentConversationId,
        }),
        signal: abortControllerRef.current.signal,
      });

      if (!response.ok) {
        throw new Error(`HTTP error! status: ${response.status}`);
      }

      const reader = response.body?.getReader();
      const decoder = new TextDecoder();

      if (!reader) {
        throw new Error('无法读取响应流');
      }

      let buffer = '';
      let currentEventType = 'message';

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;

        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split('\n');
        buffer = lines.pop() || '';

        for (const line of lines) {
          const trimmedLine = line.trim();
          if (!trimmedLine) continue;

          // 兼容后端可能返回的 "event:message" / "data:{...}"（冒号后无空格）格式
          if (trimmedLine.startsWith('event:')) {
            // 记录事件类型（目前前端暂未使用，仅保留以便后续扩展）
            currentEventType = trimmedLine.substring('event:'.length).trim();
          } else if (trimmedLine.startsWith('data:')) {
            try {
              const jsonStr = trimmedLine.substring('data:'.length).trim();
              const data: StreamMessage = JSON.parse(jsonStr);

              if (data.type === 'chunk' && data.content) {
                // 实时更新当前答案
                setCurrentAnswer((prev) => prev + data.content);
              } else if (data.type === 'complete') {
                // 完成事件，保存完整消息
                const fullAnswer = data.answer || '';
                const assistantMessage: Message = {
                  role: 'assistant',
                  content: fullAnswer,
                  timestamp: new Date(),
                  conversationId: data.conversationId,
                  suggestedQuestions: data.suggestedQuestions,
                  relatedTables: data.relatedTables,
                };

                if (data.conversationId) {
                  setCurrentConversationId(data.conversationId);
                }
                if (data.suggestedQuestions) {
                  setSuggestedQuestions(data.suggestedQuestions);
                }
                if (data.relatedTables) {
                  setRelatedTables(data.relatedTables);
                }

                // 添加到消息列表（使用函数式更新确保获取最新的 currentAnswer）
                setMessages((prev) => {
                  // 移除可能存在的临时助手消息，添加完整消息
                  return [...prev, assistantMessage];
                });

                setCurrentAnswer('');
                setIsLoading(false);
              } else if (data.type === 'error') {
                throw new Error(data.message || 'AI响应错误');
              }
            } catch (e) {
              console.error('解析流式数据失败:', e, '原始数据:', trimmedLine);
            }
          }
        }
      }
    } catch (error: any) {
      if (error.name === 'AbortError') {
        message.info('请求已取消');
      } else {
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
      }
      setIsLoading(false);
      setCurrentAnswer('');
    } finally {
      abortControllerRef.current = null;
    }
  }, [currentConversationId]);

  // 发送消息
  const handleSend = () => {
    if (!question.trim()) {
      message.warning('请输入问题');
      return;
    }

    const request: ChatRequest = {
      connectionId: selectedConnectionId,
      question: question.trim(),
      conversationId: currentConversationId,
    };

    setQuestion('');
    handleChatStream(request);
  };

  // 使用建议问题
  const handleUseSuggestedQuestion = (suggestedQuestion: string) => {
    setQuestion(suggestedQuestion);
    const request: ChatRequest = {
      connectionId: selectedConnectionId,
      question: suggestedQuestion,
      conversationId: currentConversationId,
    };
    handleChatStream(request);
  };

  // 清空对话
  const handleClear = () => {
    setMessages([]);
    setCurrentAnswer('');
    setCurrentConversationId(undefined);
    setSuggestedQuestions([]);
    setRelatedTables([]);
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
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
      handleChatStream(request);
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
              description="开始与 AI 对话吧！你可以询问数据库相关问题，AI 会帮助你分析和解答。"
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

          {/* 加载中指示器 */}
          {isLoading && !currentAnswer && (
            <div style={{ textAlign: 'center', padding: '20px' }}>
              <Spin size="large" />
              <div style={{ marginTop: '12px', color: '#999' }}>AI 正在思考...</div>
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
            placeholder="输入你的问题，按 Enter 发送，Shift+Enter 换行..."
            autoSize={{ minRows: 2, maxRows: 6 }}
            onPressEnter={(e) => {
              if (e.shiftKey) {
                return; // Shift+Enter 换行
              }
              e.preventDefault();
              handleSend();
            }}
            disabled={isLoading}
            style={{ flex: 1 }}
          />
          <Button
            type="primary"
            icon={<SendOutlined />}
            onClick={handleSend}
            loading={isLoading}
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

