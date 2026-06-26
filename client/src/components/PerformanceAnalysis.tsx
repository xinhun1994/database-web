// @AI-Begin Pa1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Tabs, Select, Input, Button, Space, Table, message, Card, Spin, Typography } from 'antd';
import { ThunderboltOutlined, RobotOutlined } from '@ant-design/icons';
import api from '../utils/api';
import ExplainPlanView, { ExplainTree } from './ExplainPlanView';

const { Paragraph } = Typography;

interface ConnectionOption {
  id: number;
  name: string;
}

const ExplainTab: React.FC<{ connections: ConnectionOption[] }> = ({ connections }) => {
  const [connectionId, setConnectionId] = useState<number | undefined>();
  const [sql, setSql] = useState('');
  const [tree, setTree] = useState<ExplainTree | undefined>();
  const [loading, setLoading] = useState(false);
  // @AI-Begin Pa2Ev 20260626 Claude
  const [analysis, setAnalysis] = useState<string>('');
  const [analyzing, setAnalyzing] = useState(false);
  // @AI-End Pa2Ev 20260626 Claude

  const runExplain = async () => {
    if (!connectionId || !sql.trim()) {
      message.warning('请选择连接并输入 SQL');
      return;
    }
    setLoading(true);
    // @AI-Begin Pa3Ev 20260626 Claude
    setAnalysis('');
    // @AI-End Pa3Ev 20260626 Claude
    try {
      const res: any = await api.post('/explain', { connectionId, sql });
      setTree(res.data);
    } catch (e: any) {
      message.error(`获取执行计划失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  };

  // @AI-Begin Pa4Ev 20260626 Claude
  const runAnalyze = async () => {
    if (!connectionId || !sql.trim()) {
      message.warning('请选择连接并输入 SQL');
      return;
    }
    setAnalyzing(true);
    try {
      const res: any = await api.post('/explain/analyze', { connectionId, sql });
      setAnalysis(res.data || '（AI 未返回内容）');
    } catch (e: any) {
      message.error(`AI 解读失败: ${e.message || e}`);
    } finally {
      setAnalyzing(false);
    }
  };
  // @AI-End Pa4Ev 20260626 Claude

  return (
    <Space direction="vertical" style={{ width: '100%' }}>
      <Space wrap>
        <Select
          style={{ width: 240 }}
          placeholder="选择连接"
          value={connectionId}
          onChange={setConnectionId}
          options={connections.map((c) => ({ value: c.id, label: c.name }))}
          showSearch
          optionFilterProp="label"
        />
        <Button type="primary" icon={<ThunderboltOutlined />} loading={loading} onClick={runExplain}>
          分析执行计划
        </Button>
        {/* @AI-Begin Pa5Ev 20260626 Claude */}
        <Button icon={<RobotOutlined />} loading={analyzing} disabled={!tree || !tree.root} onClick={runAnalyze}>
          AI 解读
        </Button>
        {/* @AI-End Pa5Ev 20260626 Claude */}
      </Space>
      <Input.TextArea rows={4} value={sql} onChange={(e) => setSql(e.target.value)} placeholder="输入要分析的 SQL" />
      <Card size="small"><ExplainPlanView tree={tree} /></Card>
      {/* @AI-Begin Pa6Ev 20260626 Claude */}
      {(analyzing || analysis) && (
        <Card size="small" title={<span><RobotOutlined /> AI 解读与优化建议</span>}>
          <Spin spinning={analyzing}>
            <Paragraph style={{ whiteSpace: 'pre-wrap', marginBottom: 0 }}>
              {analysis || '正在分析…'}
            </Paragraph>
          </Spin>
        </Card>
      )}
      {/* @AI-End Pa6Ev 20260626 Claude */}
    </Space>
  );
};

const SlowQueryTab: React.FC = () => {
  const [data, setData] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [current, setCurrent] = useState(1);
  const [loading, setLoading] = useState(false);

  const load = useCallback(async (page: number) => {
    setLoading(true);
    try {
      const res: any = await api.get('/slow-queries', { params: { current: page, size: 20 } });
      setData(res.data?.records || []);
      setTotal(res.data?.total || 0);
      setCurrent(page);
    } catch (e: any) {
      message.error(`加载慢查询失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(1); }, [load]);

  const columns = [
    { title: '连接', dataIndex: 'connectionName', key: 'connectionName', width: 140 },
    { title: '类型', dataIndex: 'sqlType', key: 'sqlType', width: 90 },
    { title: 'SQL', dataIndex: 'sql', key: 'sql', ellipsis: true },
    { title: '耗时(ms)', dataIndex: 'executionTimeMs', key: 'executionTimeMs', width: 110,
      sorter: (a: any, b: any) => (a.executionTimeMs || 0) - (b.executionTimeMs || 0) },
    { title: '用户', dataIndex: 'username', key: 'username', width: 110 },
    { title: '时间', dataIndex: 'createTime', key: 'createTime', width: 180 },
  ];

  return (
    <Table
      rowKey="id"
      size="small"
      loading={loading}
      columns={columns}
      dataSource={data}
      pagination={{ current, total, pageSize: 20, onChange: load, showTotal: (t) => `共 ${t} 条` }}
    />
  );
};

const PerformanceAnalysis: React.FC = () => {
  const [connections, setConnections] = useState<ConnectionOption[]>([]);
  useEffect(() => {
    api.get('/connection').then((res: any) => setConnections(res.data || [])).catch(() => {});
  }, []);

  return (
    <div style={{ padding: 16 }}>
      <Tabs
        items={[
          { key: 'explain', label: '执行计划', children: <ExplainTab connections={connections} /> },
          { key: 'slow', label: '慢查询', children: <SlowQueryTab /> },
        ]}
      />
    </div>
  );
};

export default PerformanceAnalysis;
// @AI-End Pa1Ev 20260625 Claude
