// @AI-Begin AC001 20260626 Claude
import React, { useState, useEffect, useCallback } from 'react';
import {
  Card,
  Table,
  Space,
  Select,
  DatePicker,
  Button,
  Input,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd';
import { SearchOutlined, ReloadOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import dayjs, { Dayjs } from 'dayjs';
import api from '../utils/api';
import type { ConnectionConfig } from '../types';

const { RangePicker } = DatePicker;
const { Text } = Typography;

interface AuditLog {
  id: number;
  username: string;
  action: string;
  connectionId: number | null;
  target: string | null;
  detail: string | null;
  rowsAffected: number | null;
  success: boolean;
  ip: string | null;
  createTime: string;
}

interface PageResult<T> {
  records: T[];
  total: number;
  current: number;
  size: number;
}

// @AI-Begin Ra1Xx 20260626 Claude
const ACTION_OPTIONS = [
  { value: 'LOGIN', label: '登录' },
  { value: 'CONN_CHANGE', label: '连接变更' },
  { value: 'READ_SQL', label: '查询 SQL' },
  { value: 'WRITE_SQL', label: '写操作 SQL' },
  { value: 'BATCH_SQL', label: '批量执行' },
  { value: 'EXPORT', label: '导出' },
  { value: 'REDIS_WRITE', label: 'Redis 写操作' },
  { value: 'AI_CALL', label: 'AI 调用' },
];

const ACTION_COLOR: Record<string, string> = {
  LOGIN: 'blue',
  CONN_CHANGE: 'orange',
  READ_SQL: 'geekblue',
  WRITE_SQL: 'red',
  BATCH_SQL: 'volcano',
  EXPORT: 'purple',
  REDIS_WRITE: 'magenta',
  AI_CALL: 'cyan',
};
// @AI-End Ra1Xx 20260626 Claude

const AuditCenter: React.FC = () => {
  const [logs, setLogs] = useState<AuditLog[]>([]);
  const [total, setTotal] = useState(0);
  const [current, setCurrent] = useState(1);
  const [pageSize] = useState(20);
  const [loading, setLoading] = useState(false);
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);

  // 筛选条件
  const [filterUsername, setFilterUsername] = useState('');
  const [filterAction, setFilterAction] = useState<string | undefined>(undefined);
  const [filterConnectionId, setFilterConnectionId] = useState<number | undefined>(undefined);
  const [filterTimeRange, setFilterTimeRange] = useState<[Dayjs, Dayjs] | null>(null);

  const fetchConnections = useCallback(async () => {
    try {
      const res = await api.get('/connection/list');
      setConnections(res.data || []);
    } catch {
      // 连接列表加载失败不阻断审计查询
    }
  }, []);

  const fetchLogs = useCallback(async (page = current) => {
    setLoading(true);
    try {
      const params: Record<string, any> = { current: page, size: pageSize };
      if (filterUsername.trim()) params.username = filterUsername.trim();
      if (filterAction) params.action = filterAction;
      if (filterConnectionId != null) params.connectionId = filterConnectionId;
      if (filterTimeRange) {
        params.start = filterTimeRange[0].toISOString();
        params.end = filterTimeRange[1].toISOString();
      }
      const res = await api.get('/audit', { params });
      const data: PageResult<AuditLog> = res.data;
      setLogs(data.records || []);
      setTotal(data.total || 0);
      setCurrent(data.current || page);
    } catch (err: any) {
      message.error('加载审计日志失败：' + (err.response?.data?.message || err.message));
    } finally {
      setLoading(false);
    }
  }, [current, pageSize, filterUsername, filterAction, filterConnectionId, filterTimeRange]);

  useEffect(() => {
    fetchConnections();
  }, [fetchConnections]);

  useEffect(() => {
    fetchLogs(1);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleSearch = () => {
    setCurrent(1);
    fetchLogs(1);
  };

  const handleReset = () => {
    setFilterUsername('');
    setFilterAction(undefined);
    setFilterConnectionId(undefined);
    setFilterTimeRange(null);
    setCurrent(1);
    // 重置后立即查询——在 state 刷新前手动传参
    setLoading(true);
    api.get('/audit', { params: { current: 1, size: pageSize } })
      .then(res => {
        const data: PageResult<AuditLog> = res.data;
        setLogs(data.records || []);
        setTotal(data.total || 0);
        setCurrent(data.current || 1);
      })
      .catch(err => message.error('加载审计日志失败：' + (err.response?.data?.message || err.message)))
      .finally(() => setLoading(false));
  };

  const connName = (id: number | null) => {
    if (id == null) return '-';
    const c = connections.find(x => x.id === id);
    return c ? c.name : String(id);
  };

  const columns: ColumnsType<AuditLog> = [
    {
      title: '时间',
      dataIndex: 'createTime',
      key: 'createTime',
      width: 180,
      render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-',
    },
    {
      title: '操作人',
      dataIndex: 'username',
      key: 'username',
      width: 120,
    },
    {
      title: '操作类型',
      dataIndex: 'action',
      key: 'action',
      width: 120,
      render: (v: string) => (
        <Tag color={ACTION_COLOR[v] || 'default'}>
          {ACTION_OPTIONS.find(o => o.value === v)?.label || v}
        </Tag>
      ),
    },
    {
      title: '连接',
      dataIndex: 'connectionId',
      key: 'connectionId',
      width: 140,
      render: (v: number | null) => connName(v),
    },
    {
      title: '目标',
      dataIndex: 'target',
      key: 'target',
      width: 160,
      ellipsis: true,
      render: (v: string | null) => v || '-',
    },
    {
      title: '明细',
      dataIndex: 'detail',
      key: 'detail',
      ellipsis: true,
      render: (v: string | null) =>
        v ? (
          <Tooltip title={<pre style={{ maxWidth: 500, whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>{v}</pre>} overlayStyle={{ maxWidth: 540 }}>
            <Text style={{ maxWidth: 300, display: 'inline-block' }} ellipsis>{v}</Text>
          </Tooltip>
        ) : '-',
    },
    {
      title: '影响行数',
      dataIndex: 'rowsAffected',
      key: 'rowsAffected',
      width: 90,
      align: 'right',
      render: (v: number | null) => v != null ? v : '-',
    },
    {
      title: '结果',
      dataIndex: 'success',
      key: 'success',
      width: 70,
      align: 'center',
      render: (v: boolean) => <Tag color={v ? 'success' : 'error'}>{v ? '成功' : '失败'}</Tag>,
    },
    {
      title: 'IP',
      dataIndex: 'ip',
      key: 'ip',
      width: 130,
      render: (v: string | null) => v || '-',
    },
  ];

  return (
    <Card title="审计中心" style={{ margin: 16 }}>
      {/* 筛选栏 */}
      <Space wrap style={{ marginBottom: 16 }}>
        <Input
          placeholder="操作人用户名"
          value={filterUsername}
          onChange={e => setFilterUsername(e.target.value)}
          allowClear
          style={{ width: 160 }}
          onPressEnter={handleSearch}
        />
        <Select
          placeholder="操作类型"
          value={filterAction}
          onChange={setFilterAction}
          allowClear
          style={{ width: 150 }}
          options={ACTION_OPTIONS}
        />
        <Select
          placeholder="连接"
          value={filterConnectionId}
          onChange={setFilterConnectionId}
          allowClear
          showSearch
          style={{ width: 180 }}
          filterOption={(input, option) =>
            String(option?.label ?? '').toLowerCase().includes(input.toLowerCase())
          }
          options={connections.map(c => ({ value: c.id as number, label: c.name }))}
        />
        <RangePicker
          showTime
          format="YYYY-MM-DD HH:mm:ss"
          value={filterTimeRange}
          onChange={v => setFilterTimeRange(v as [Dayjs, Dayjs] | null)}
        />
        <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>
          查询
        </Button>
        <Button icon={<ReloadOutlined />} onClick={handleReset}>
          重置
        </Button>
      </Space>

      {/* 日志表格 */}
      <Table<AuditLog>
        rowKey="id"
        dataSource={logs}
        columns={columns}
        loading={loading}
        scroll={{ x: 1300 }}
        pagination={{
          current,
          pageSize,
          total,
          showTotal: t => `共 ${t} 条`,
          onChange: page => {
            setCurrent(page);
            fetchLogs(page);
          },
        }}
      />
    </Card>
  );
};

export default AuditCenter;
// @AI-End AC001 20260626 Claude
