// @AI-Begin Au1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Card, Col, Row, Statistic, Table, message, Spin } from 'antd';
import api from '../utils/api';
import ResultChart from './ResultChart';

interface UsageSummary {
  totalRequests: number;
  todayRequests: number;
  avgResponseTimeMs?: number;
  totalTokens: number;
  byRequestType: Record<string, number>;
  byProvider: Record<string, number>;
}

const AIUsagePanel: React.FC = () => {
  const [summary, setSummary] = useState<UsageSummary | null>(null);
  const [logs, setLogs] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [current, setCurrent] = useState(1);
  const [loading, setLoading] = useState(false);

  const loadLogs = useCallback(async (page: number) => {
    const res: any = await api.get('/ai/observability/logs', { params: { current: page, size: 20 } });
    setLogs(res.data?.records || []);
    setTotal(res.data?.total || 0);
    setCurrent(page);
  }, []);

  useEffect(() => {
    setLoading(true);
    api.get('/ai/observability/summary')
      .then((res: any) => setSummary(res.data))
      .catch((e: any) => message.error(`加载用量汇总失败: ${e.message || e}`))
      .finally(() => setLoading(false));
    loadLogs(1).catch(() => {});
  }, [loadLogs]);

  const typeRows = summary
    ? Object.entries(summary.byRequestType).map(([type, count]) => ({ type, count }))
    : [];

  const columns = [
    { title: '用户', dataIndex: 'username', key: 'username', width: 120 },
    { title: '类型', dataIndex: 'requestType', key: 'requestType', width: 160 },
    { title: '提供商', dataIndex: 'provider', key: 'provider', width: 120 },
    { title: '耗时(ms)', dataIndex: 'responseTime', key: 'responseTime', width: 100 },
    { title: 'Token', dataIndex: 'tokensUsed', key: 'tokensUsed', width: 90 },
    { title: '时间', dataIndex: 'createdAt', key: 'createdAt', width: 180 },
  ];

  return (
    <div style={{ padding: 16 }}>
      <Spin spinning={loading}>
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={6}><Card><Statistic title="总请求数" value={summary?.totalRequests ?? 0} /></Card></Col>
          <Col span={6}><Card><Statistic title="今日请求" value={summary?.todayRequests ?? 0} /></Card></Col>
          <Col span={6}><Card><Statistic title="平均耗时(ms)" value={summary?.avgResponseTimeMs ?? 0} precision={0} /></Card></Col>
          <Col span={6}><Card><Statistic title="Token 合计" value={summary?.totalTokens ?? 0} /></Card></Col>
        </Row>
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={12}>
            <Card size="small" title="按请求类型分布">
              {typeRows.length > 0 ? (
                <ResultChart data={typeRows} chartType="pie" xField="type" yFields={['count']} height={260} />
              ) : <span>暂无数据</span>}
            </Card>
          </Col>
          <Col span={12}>
            <Card size="small" title="按请求类型（柱状）">
              {typeRows.length > 0 ? (
                <ResultChart data={typeRows} chartType="bar" xField="type" yFields={['count']} height={260} />
              ) : <span>暂无数据</span>}
            </Card>
          </Col>
        </Row>
        <Card size="small" title="请求日志">
          <Table
            rowKey="id" size="small" columns={columns} dataSource={logs}
            pagination={{ current, total, pageSize: 20, onChange: loadLogs, showTotal: (t) => `共 ${t} 条` }}
          />
        </Card>
      </Spin>
    </div>
  );
};

export default AIUsagePanel;
// @AI-End Au1Ev 20260625 Claude
