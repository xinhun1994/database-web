// @AI-Begin Co1Ev 20260625 Claude
import React, { useEffect, useState } from 'react';
import { Select, Input, Button, Space, Card, message, Spin, Typography } from 'antd';
import { ThunderboltOutlined, SafetyCertificateOutlined, BugOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { useAuth } from '../contexts/AuthContext';

const { Text } = Typography;

interface ConnectionOption { id: number; name: string; }

/**
 * AI Copilot 面板：统一调用聚合门面（优化/审计/纠错），展示结果。
 */
const CopilotPanel: React.FC = () => {
  const { user } = useAuth();
  const [connections, setConnections] = useState<ConnectionOption[]>([]);
  const [connectionId, setConnectionId] = useState<number | undefined>();
  const [sql, setSql] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [result, setResult] = useState<any>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    api.get('/connection').then((res: any) => setConnections(res.data || [])).catch(() => {});
  }, []);

  const call = async (action: 'optimize' | 'audit' | 'fix') => {
    if (!sql.trim()) { message.warning('请输入 SQL'); return; }
    setLoading(true);
    setResult(null);
    try {
      const payload: any = { connectionId, sql, userId: user?.id, userRole: user?.role };
      if (action === 'fix') payload.errorMessage = errorMsg;
      const res: any = await api.post(`/ai/copilot/${action}`, payload);
      setResult(res.data);
    } catch (e: any) {
      message.error(`Copilot ${action} 失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={{ padding: 16 }}>
      <Space direction="vertical" style={{ width: '100%' }} size="middle">
        <Select
          style={{ width: 240 }} placeholder="选择连接（可选）" value={connectionId} onChange={setConnectionId}
          allowClear showSearch optionFilterProp="label"
          options={connections.map((c) => ({ value: c.id, label: c.name }))}
        />
        <Input.TextArea rows={5} value={sql} onChange={(e) => setSql(e.target.value)} placeholder="输入 SQL，让 Copilot 优化 / 审计 / 修复" />
        <Input value={errorMsg} onChange={(e) => setErrorMsg(e.target.value)} placeholder="（可选）报错信息，用于一键修复" />
        <Space>
          <Button type="primary" icon={<ThunderboltOutlined />} loading={loading} onClick={() => call('optimize')}>优化建议</Button>
          <Button icon={<SafetyCertificateOutlined />} loading={loading} onClick={() => call('audit')}>安全审计</Button>
          <Button icon={<BugOutlined />} loading={loading} onClick={() => call('fix')}>错误修复</Button>
        </Space>
        <Card size="small" title="Copilot 结果">
          <Spin spinning={loading}>
            {result ? (
              <pre style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word', margin: 0 }}>
                {typeof result === 'string' ? result : JSON.stringify(result, null, 2)}
              </pre>
            ) : (
              <Text type="secondary">选择能力并运行后，结果在此显示。</Text>
            )}
          </Spin>
        </Card>
      </Space>
    </div>
  );
};

export default CopilotPanel;
// @AI-End Co1Ev 20260625 Claude
