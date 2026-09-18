// @AI-Begin k5Tw8 20260909 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Button, Card, DatePicker, Input, Space, Table, Typography, message } from 'antd';
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import api from '../../utils/api';

const { RangePicker } = DatePicker;
const { Text } = Typography;

/** 后端 KafkaMessageAuditDto 的前端镜像 */
interface KafkaMessageAuditRow {
  id: number;
  topic: string;
  partitionNum: number;
  /** 最后被删除消息的 offset */
  offset: number;
  /** 删除到位点之前 */
  beforeOffset: number;
  deletedBy: string;
  reason: string;
  deletedAt: string;
}

interface KafkaMessageAuditTabProps {
  connectionId: number;
  /** 该 Tab 是否处于激活态，激活时自动加载 */
  active: boolean;
}

const PAGE_SIZE = 20;

const formatLocalDateTime = (d: dayjs.Dayjs) => d.format('YYYY-MM-DDTHH:mm:ss');

const KafkaMessageAuditTab: React.FC<KafkaMessageAuditTabProps> = ({ connectionId, active }) => {
  const [range, setRange] = useState<[dayjs.Dayjs, dayjs.Dayjs]>([
    dayjs().subtract(7, 'day'),
    dayjs(),
  ]);
  const [topic, setTopic] = useState('');
  const [rows, setRows] = useState<KafkaMessageAuditRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);

  const loadAudits = useCallback(
    async (targetPage = 1) => {
      if (!connectionId) return;
      setLoading(true);
      try {
        const res: any = await api.get(`/kafka/${connectionId}/message-audits`, {
          params: {
            topic: topic.trim() || undefined,
            from: formatLocalDateTime(range[0]),
            to: formatLocalDateTime(range[1]),
            page: targetPage,
            size: PAGE_SIZE,
          },
        });
        if (res?.code !== 200) {
          message.error(res?.message || '加载删除记录失败');
          return;
        }
        setRows(res.data?.content || []);
        setTotal(res.data?.totalElements || 0);
        setPage(targetPage);
      } catch (e: any) {
        message.error(e.response?.data?.message || e.message || '加载删除记录失败');
      } finally {
        setLoading(false);
      }
    },
    [connectionId, topic, range],
  );

  useEffect(() => {
    if (active && connectionId) {
      loadAudits(1);
    }
  }, [active, connectionId, loadAudits]);

  const columns: ColumnsType<KafkaMessageAuditRow> = [
    {
      title: '删除时间',
      dataIndex: 'deletedAt',
      width: 170,
      render: (t: string) => (t ? dayjs(t).format('YYYY-MM-DD HH:mm:ss') : ''),
    },
    { title: 'Topic', dataIndex: 'topic', ellipsis: true },
    { title: '分区', dataIndex: 'partitionNum', width: 70 },
    { title: '删除到位点之前', dataIndex: 'beforeOffset', width: 120 },
    { title: '最后删除位点', dataIndex: 'offset', width: 110 },
    { title: '操作人', dataIndex: 'deletedBy', width: 120 },
    { title: '删除原因', dataIndex: 'reason', ellipsis: true },
  ];

  return (
    <Card>
      <Space style={{ marginBottom: 12 }} wrap align="start">
        <Input
          allowClear
          placeholder="Topic（可选）"
          style={{ width: 220 }}
          value={topic}
          onChange={(e) => setTopic(e.target.value)}
        />
        <RangePicker
          showTime
          value={range}
          onChange={(v) => {
            if (v && v[0] && v[1]) {
              setRange([v[0], v[1]]);
            }
          }}
        />
        <Button
          type="primary"
          icon={<SearchOutlined />}
          disabled={!connectionId}
          loading={loading}
          onClick={() => loadAudits(1)}
        >
          查询
        </Button>
        <Button icon={<ReloadOutlined />} disabled={!connectionId} onClick={() => loadAudits(page)}>
          刷新
        </Button>
        <Text type="secondary">仅展示消息前缀删除的审计记录，按删除时间倒序。</Text>
      </Space>
      <Table<KafkaMessageAuditRow>
        rowKey="id"
        size="small"
        loading={loading}
        dataSource={rows}
        columns={columns}
        pagination={{
          current: page,
          pageSize: PAGE_SIZE,
          total,
          showTotal: (t) => `共 ${t} 条`,
          onChange: (p) => loadAudits(p),
        }}
      />
    </Card>
  );
};

export default KafkaMessageAuditTab;
// @AI-End k5Tw8 20260909 Claude
