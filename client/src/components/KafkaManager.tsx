// @AI-Begin k9M2n 20260512 @@Qoder
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Button,
  Card,
  Col,
  DatePicker,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Table,
  Tabs,
  Typography,
  message,
} from 'antd';
import { PlusOutlined, ReloadOutlined, ThunderboltOutlined, DeleteOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import api from '../utils/api';
import type { ConnectionConfig } from '../types';
// @AI-Begin a2F7x 20260909 Claude
import DeleteMessagesModal, { type KafkaDeletePartitionSpec } from './kafka/DeleteMessagesModal';
import KafkaMessageAuditTab from './kafka/KafkaMessageAuditTab';
// @AI-End a2F7x 20260909 Claude

const { Title, Text } = Typography;
const { RangePicker } = DatePicker;

interface KafkaTopicRow {
  name: string;
  partitions: number;
  replicationFactor: number;
  configCount?: number;
}

interface KafkaMessageRow {
  partition: number;
  offset: number;
  timestamp: number;
  key?: string;
  value?: string;
}

interface ConsumerGroupRow {
  groupId: string;
  state: string;
  members: number;
  topics: string[];
}

const KafkaManager: React.FC = () => {
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [connectionId, setConnectionId] = useState<number | undefined>();
  const [activeTab, setActiveTab] = useState('topics');
  const [topics, setTopics] = useState<KafkaTopicRow[]>([]);
  const [topicsLoading, setTopicsLoading] = useState(false);
  const [selectedTopic, setSelectedTopic] = useState<string | undefined>();
  const [msgForm] = Form.useForm();
  const [messages, setMessages] = useState<KafkaMessageRow[]>([]);
  const [msgLoading, setMsgLoading] = useState(false);
  const [msgTotal, setMsgTotal] = useState(0);
  const [msgPage, setMsgPage] = useState(1);
  const [consumerGroups, setConsumerGroups] = useState<ConsumerGroupRow[]>([]);
  const [cgLoading, setCgLoading] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [detailTopic, setDetailTopic] = useState<KafkaTopicRow | null>(null);
  const [historyRows, setHistoryRows] = useState<any[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  // @AI-Begin r8N4k 20260512 @@Qoder
  const [historyRange, setHistoryRange] = useState<[dayjs.Dayjs, dayjs.Dayjs]>([
    dayjs().subtract(7, 'day'),
    dayjs(),
  ]);
  const [historyTotal, setHistoryTotal] = useState(0);
  const [produceModalOpen, setProduceModalOpen] = useState(false);
  const [produceSubmitting, setProduceSubmitting] = useState(false);
  const [produceForm] = Form.useForm();
  const [selectedMsgKeys, setSelectedMsgKeys] = useState<React.Key[]>([]);
  const [lagDrawerOpen, setLagDrawerOpen] = useState(false);
  const [lagGroupId, setLagGroupId] = useState('');
  const [lagRows, setLagRows] = useState<any[]>([]);
  const [lagLoading, setLagLoading] = useState(false);
  // @AI-End r8N4k 20260512 @@Qoder
  // @AI-Begin p4W8n 20260512 @@Qoder
  const [createModalOpen, setCreateModalOpen] = useState(false);
  const [createSubmitting, setCreateSubmitting] = useState(false);
  const [createForm] = Form.useForm();
  // @AI-End p4W8n 20260512 @@Qoder
  // @AI-Begin h7K3m 20260512 @@Qoder
  const searchSeqRef = useRef(0);
  // @AI-End h7K3m 20260512 @@Qoder
  // @AI-Begin z8C3v 20260909 Claude
  const [deleteModalOpen, setDeleteModalOpen] = useState(false);
  const [deleteInitialSpecs, setDeleteInitialSpecs] = useState<KafkaDeletePartitionSpec[]>([]);

  // 将勾选消息按分区聚合，beforeOffset 取该分区所选最大 offset + 1
  const buildDeleteSpecs = (rows: KafkaMessageRow[]): KafkaDeletePartitionSpec[] => {
    const maxOffsetByPartition = new Map<number, number>();
    rows.forEach((r) => {
      const cur = maxOffsetByPartition.get(r.partition);
      if (cur === undefined || r.offset > cur) {
        maxOffsetByPartition.set(r.partition, r.offset);
      }
    });
    return Array.from(maxOffsetByPartition.entries()).map(([partition, maxOffset]) => ({
      partition,
      beforeOffset: maxOffset + 1,
    }));
  };

  const openDeleteModal = (specs: KafkaDeletePartitionSpec[]) => {
    setDeleteInitialSpecs(specs);
    setDeleteModalOpen(true);
  };
  // @AI-End z8C3v 20260909 Claude

  const kafkaConnections = useMemo(
    () => connections.filter((c) => c.databaseType === 'kafka' && c.id != null),
    [connections],
  );

  const loadConnections = useCallback(async () => {
    try {
      const res: any = await api.get('/connection');
      setConnections(res.data || []);
    } catch (e: any) {
      message.error(e.message || '加载连接失败');
    }
  }, []);

  useEffect(() => {
    loadConnections();
  }, [loadConnections]);

  const loadTopics = useCallback(async () => {
    if (!connectionId) return;
    setTopicsLoading(true);
    try {
      const res: any = await api.get(`/kafka/${connectionId}/topics`);
      setTopics(res.data || []);
    } catch (e: any) {
      message.error(e.response?.data?.message || e.message || '加载 Topic 失败');
    } finally {
      setTopicsLoading(false);
    }
  }, [connectionId]);

  useEffect(() => {
    if (activeTab === 'topics' && connectionId) {
      loadTopics();
    }
  }, [activeTab, connectionId, loadTopics]);

  // @AI-Begin q7N2k 20260512 @@Qoder
  const submitCreateTopic = async () => {
    if (!connectionId) {
      return Promise.reject();
    }
    let v: { topicName: string; partitions?: number; replicationFactor?: number };
    try {
      v = await createForm.validateFields();
    } catch {
      return Promise.reject();
    }
    setCreateSubmitting(true);
    try {
      const res: any = await api.post(`/kafka/${connectionId}/topics`, {
        topicName: String(v.topicName).trim(),
        partitions: v.partitions ?? 6,
        replicationFactor: v.replicationFactor ?? 1,
      });
      if (res?.code !== 200) {
        message.error(res?.message || '创建失败');
        return Promise.reject();
      }
      message.success('Topic 已创建');
      setCreateModalOpen(false);
      createForm.resetFields();
      await loadTopics();
    } catch (e: any) {
      message.error(e.message || '创建失败');
      return Promise.reject(e);
    } finally {
      setCreateSubmitting(false);
    }
  };

  const deleteTopicByName = async (name: string) => {
    if (!connectionId) return;
    try {
      const res: any = await api.delete(`/kafka/${connectionId}/topics/${encodeURIComponent(name)}`);
      if (res?.code !== 200) {
        message.error(res?.message || '删除失败');
        return;
      }
      message.success('已删除');
      if (selectedTopic === name) setSelectedTopic(undefined);
      await loadTopics();
    } catch (e: any) {
      message.error(e.message || '删除失败');
    }
  };
  // @AI-End q7N2k 20260512 @@Qoder

  // @AI-Begin t2K9m 20260512 @@Qoder
  const formatLocalDateTime = (d: dayjs.Dayjs) => d.format('YYYY-MM-DDTHH:mm:ss');

  const loadConsumerLag = async (groupId: string) => {
    if (!connectionId) return;
    setLagGroupId(groupId);
    setLagDrawerOpen(true);
    setLagRows([]);
    setLagLoading(true);
    try {
      const res: any = await api.get(
        `/kafka/${connectionId}/consumer-groups/${encodeURIComponent(groupId)}/offsets`,
        { params: { recordHistory: true } },
      );
      if (res?.code !== 200) {
        message.error(res?.message || '加载消费进度失败');
        return;
      }
      setLagRows(res.data || []);
      message.success('已刷新消费进度（并写入历史采样）');
    } catch (e: any) {
      message.error(e.message || '加载消费进度失败');
    } finally {
      setLagLoading(false);
    }
  };

  const submitProduceMessage = async () => {
    if (!connectionId || !selectedTopic) {
      message.warning('请选择连接与 Topic');
      return Promise.reject();
    }
    let v: { partition?: number; key?: string; value: string };
    try {
      v = await produceForm.validateFields();
    } catch {
      return Promise.reject();
    }
    setProduceSubmitting(true);
    try {
      const res: any = await api.post(`/kafka/${connectionId}/topics/${encodeURIComponent(selectedTopic)}/messages`, {
        messages: [
          {
            partition: v.partition != null ? v.partition : undefined,
            key: v.key || undefined,
            value: v.value,
          },
        ],
        saslUserIndex: 0,
      });
      if (res?.code !== 200) {
        message.error(res?.message || '发送失败');
        return Promise.reject();
      }
      const sent = res.data?.sent ?? 0;
      message.success(`已发送 ${sent} 条消息`);
      setProduceModalOpen(false);
      produceForm.resetFields();
    } catch (e: any) {
      message.error(e.message || '发送失败');
      return Promise.reject(e);
    } finally {
      setProduceSubmitting(false);
    }
  };

  const resendMessages = async (rows: KafkaMessageRow[]) => {
    if (!connectionId || !selectedTopic) {
      message.warning('请选择连接与 Topic');
      return;
    }
    if (!rows.length) {
      message.warning('请选择要重发的消息');
      return;
    }
    try {
      const res: any = await api.post(`/kafka/${connectionId}/messages/resend`, {
        messages: rows.map((r) => ({
          topic: selectedTopic,
          partition: r.partition,
          offset: r.offset,
        })),
        saslUserIndex: 0,
      });
      if (res?.code !== 200) {
        message.error(res?.message || '重发失败');
        return;
      }
      message.success(`已重发 ${rows.length} 条消息`);
      setSelectedMsgKeys([]);
    } catch (e: any) {
      message.error(e.message || '重发失败');
    }
  };
  // @AI-End t2K9m 20260512 @@Qoder

  const loadConsumerGroups = useCallback(async () => {
    if (!connectionId) return;
    setCgLoading(true);
    try {
      const res: any = await api.get(`/kafka/${connectionId}/consumer-groups`);
      setConsumerGroups(res.data || []);
    } catch (e: any) {
      message.error(e.response?.data?.message || e.message || '加载消费组失败');
    } finally {
      setCgLoading(false);
    }
  }, [connectionId]);

  useEffect(() => {
    if (activeTab === 'consumers' && connectionId) {
      loadConsumerGroups();
    }
  }, [activeTab, connectionId, loadConsumerGroups]);

  // @AI-Begin j5L2n 20260512 @@Qoder
  const loadHistory = useCallback(async () => {
    if (!connectionId) return;
    setHistoryLoading(true);
    try {
      const from = formatLocalDateTime(historyRange[0]);
      const to = formatLocalDateTime(historyRange[1]);
      const res: any = await api.get(`/kafka/${connectionId}/history`, {
        params: { from, to, page: 1, size: 50 },
      });
      if (res?.code !== 200) {
        message.error(res?.message || '加载历史失败');
        return;
      }
      const page = res.data;
      const rows = page?.content ?? page?.records ?? [];
      setHistoryRows(rows);
      const te = page?.totalElements;
      setHistoryTotal(typeof te === 'number' ? te : rows.length);
    } catch (e: any) {
      message.error(e.response?.data?.message || e.message || '加载历史失败');
    } finally {
      setHistoryLoading(false);
    }
  }, [connectionId, historyRange]);

  useEffect(() => {
    if (activeTab === 'history' && connectionId) {
      loadHistory();
    }
  }, [activeTab, connectionId, loadHistory]);
  // @AI-End j5L2n 20260512 @@Qoder

  // @AI-Begin n4Q8p 20260512 @@Qoder
  const pollAsyncSearchTask = useCallback(
    async (taskId: string, savedPage: number, isStale: () => boolean) => {
      const intervalMs = 1000;
      const maxMs = 10 * 60 * 1000;
      const deadline = Date.now() + maxMs;
      while (Date.now() < deadline) {
        if (isStale()) return;
        await new Promise<void>((r) => {
          setTimeout(r, intervalMs);
        });
        if (isStale()) return;
        try {
          const st: any = await api.get(`/kafka/search/${encodeURIComponent(taskId)}/status`);
          if (st?.code !== 200 || !st.data) continue;
          const { status, result, errorMessage } = st.data;
          if (status === 'COMPLETED' && result) {
            setMessages(result.records || []);
            setMsgTotal(result.total || 0);
            setMsgPage(result.current || savedPage);
            setSelectedMsgKeys([]);
            message.success('异步搜索完成');
            return;
          }
          if (status === 'FAILED') {
            message.error(errorMessage || '异步搜索失败');
            return;
          }
        } catch {
          /* 单次轮询失败则继续 */
        }
      }
      message.warning('异步搜索等待超时，请缩小范围后重试');
    },
    [],
  );
  // @AI-End n4Q8p 20260512 @@Qoder

  const searchMessages = async (page = 1) => {
    if (!connectionId || !selectedTopic) {
      message.warning('请选择连接与 Topic');
      return;
    }
    const v = await msgForm.validateFields().catch(() => null);
    if (!v) return;
    setMsgLoading(true);
    try {
      const params: Record<string, string | number | undefined> = {
        page,
        size: v.size || 20,
      };
      if (v.partition != null) params.partition = v.partition;
      if (v.offsetFrom != null) params.offsetFrom = v.offsetFrom;
      if (v.offsetTo != null) params.offsetTo = v.offsetTo;
      if (v.timeRange && v.timeRange.length === 2) {
        params.startTime = v.timeRange[0].valueOf();
        params.endTime = v.timeRange[1].valueOf();
      }
      if (v.key) params.key = v.key;
      if (v.value) params.value = v.value;

      const res: any = await api.get(`/kafka/${connectionId}/topics/${encodeURIComponent(selectedTopic)}/messages`, {
        params,
      });
      // @AI-Begin b2L9x 20260512 @@Qoder
      if (res.code === 202) {
        const taskId = res.data?.taskId as string | undefined;
        if (!taskId) {
          message.error('未返回任务 ID');
          return;
        }
        searchSeqRef.current += 1;
        const seq = searchSeqRef.current;
        const closeLoading = message.loading('异步搜索进行中…', 0);
        try {
          await pollAsyncSearchTask(taskId, page, () => seq !== searchSeqRef.current);
        } finally {
          closeLoading();
        }
        return;
      }
      // @AI-End b2L9x 20260512 @@Qoder
      const data = res.data;
      setMessages(data?.records || []);
      setMsgTotal(data?.total || 0);
      setMsgPage(data?.current || page);
      setSelectedMsgKeys([]);
    } catch (e: any) {
      message.error(e.response?.data?.message || e.message || '搜索失败');
    } finally {
      setMsgLoading(false);
    }
  };

  const topicColumns: ColumnsType<KafkaTopicRow> = [
    { title: '名称', dataIndex: 'name', key: 'name' },
    { title: '分区', dataIndex: 'partitions', width: 90 },
    { title: '副本', dataIndex: 'replicationFactor', width: 90 },
    {
      title: '操作',
      key: 'op',
      width: 200,
      render: (_, row) => (
        <Space size="small">
          <Button type="link" size="small" onClick={() => { setDetailTopic(row); setDetailOpen(true); }}>
            详情
          </Button>
          <Popconfirm
            title={`确定删除 Topic「${row.name}」？`}
            description="删除后不可恢复，请确认无消费者依赖。"
            onConfirm={() => deleteTopicByName(row.name)}
            okText="删除"
            cancelText="取消"
            okButtonProps={{ danger: true }}
          >
            <Button type="link" size="small" danger disabled={!connectionId}>
              删除
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  const msgColumns: ColumnsType<KafkaMessageRow> = [
    { title: '分区', dataIndex: 'partition', width: 70 },
    { title: 'Offset', dataIndex: 'offset', width: 120 },
    { title: '时间', dataIndex: 'timestamp', width: 160, render: (t) => (t ? dayjs(t).format('YYYY-MM-DD HH:mm:ss') : '') },
    { title: 'Key', dataIndex: 'key', ellipsis: true },
    { title: 'Value', dataIndex: 'value', ellipsis: true },
    {
      title: '操作',
      key: 'msgOp',
      // @AI-Begin m6K2p 20260909 Claude
      width: 150,
      render: (_, row) => (
        <Space size="small">
          <Button
            type="link"
            size="small"
            icon={<ThunderboltOutlined />}
            disabled={!connectionId || !selectedTopic}
            onClick={() => resendMessages([row])}
          >
            重发
          </Button>
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            disabled={!connectionId || !selectedTopic}
            onClick={() => openDeleteModal([{ partition: row.partition, beforeOffset: row.offset + 1 }])}
          >
            删除
          </Button>
        </Space>
      ),
      // @AI-End m6K2p 20260909 Claude
    },
  ];

  const cgColumns: ColumnsType<ConsumerGroupRow> = [
    { title: 'Group ID', dataIndex: 'groupId', ellipsis: true },
    { title: '状态', dataIndex: 'state', width: 120 },
    { title: '成员数', dataIndex: 'members', width: 90 },
    { title: 'Topics', dataIndex: 'topics', render: (t: string[]) => (t || []).join(', ') },
    {
      title: '操作',
      key: 'cgOp',
      width: 120,
      render: (_, row) => (
        <Button type="link" size="small" disabled={!connectionId} onClick={() => loadConsumerLag(row.groupId)}>
          消费进度
        </Button>
      ),
    },
  ];

  return (
    <div style={{ padding: 24 }}>
      <Title level={3}>Kafka 管理</Title>
      <Card size="small" style={{ marginBottom: 16 }}>
        <Space wrap>
          <span>连接</span>
          <Select
            style={{ minWidth: 260 }}
            placeholder="选择 Kafka 连接"
            value={connectionId}
            onChange={(v) => setConnectionId(v)}
            options={kafkaConnections.map((c) => ({ label: `${c.name} (#${c.id})`, value: c.id as number }))}
            allowClear
          />
          <Button icon={<ReloadOutlined />} onClick={loadConnections}>
            刷新连接
          </Button>
        </Space>
      </Card>

      <Tabs
        activeKey={activeTab}
        onChange={setActiveTab}
        items={[
          {
            key: 'topics',
            label: 'Topic 管理',
            children: (
              <Card>
                <Space style={{ marginBottom: 12 }} wrap>
                  <Button type="primary" onClick={loadTopics} loading={topicsLoading} disabled={!connectionId}>
                    刷新列表
                  </Button>
                  <Button
                    type="primary"
                    ghost
                    icon={<PlusOutlined />}
                    disabled={!connectionId}
                    onClick={() => {
                      createForm.setFieldsValue({ topicName: '', partitions: 6, replicationFactor: 1 });
                      setCreateModalOpen(true);
                    }}
                  >
                    新建 Topic
                  </Button>
                </Space>
                <Table<KafkaTopicRow>
                  rowKey="name"
                  loading={topicsLoading}
                  dataSource={topics}
                  columns={topicColumns}
                  pagination={false}
                />
              </Card>
            ),
          },
          {
            key: 'messages',
            label: '消息管理',
            children: (
              <Card>
                <Form form={msgForm} layout="vertical">
                  <Row gutter={16}>
                    <Col xs={24} md={8}>
                      <Form.Item label="Topic" required>
                        <Select
                          showSearch
                          placeholder="选择 Topic"
                          value={selectedTopic}
                          onChange={setSelectedTopic}
                          options={topics.map((t) => ({ label: t.name, value: t.name }))}
                        />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={4}>
                      <Form.Item name="partition" label="分区">
                        <InputNumber style={{ width: '100%' }} />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={6}>
                      <Form.Item name="offsetFrom" label="Offset 起">
                        <InputNumber style={{ width: '100%' }} />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={6}>
                      <Form.Item name="offsetTo" label="Offset 止">
                        <InputNumber style={{ width: '100%' }} />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={12}>
                      <Form.Item name="timeRange" label="时间范围">
                        <RangePicker showTime style={{ width: '100%' }} />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={6}>
                      <Form.Item name="key" label="Key">
                        <Input allowClear />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={6}>
                      <Form.Item name="value" label="Value 包含">
                        <Input allowClear />
                      </Form.Item>
                    </Col>
                    <Col xs={24} md={4}>
                      <Form.Item name="size" label="每页" initialValue={20}>
                        <InputNumber min={1} max={200} style={{ width: '100%' }} />
                      </Form.Item>
                    </Col>
                  </Row>
                  <Button type="primary" onClick={() => searchMessages(1)} disabled={!connectionId} loading={msgLoading}>
                    搜索
                  </Button>
                  <Button
                    type="primary"
                    ghost
                    disabled={!connectionId || !selectedTopic}
                    onClick={() => {
                      produceForm.resetFields();
                      setProduceModalOpen(true);
                    }}
                  >
                    创建消息
                  </Button>
                  <Popconfirm
                    title="重发选中的消息？"
                    description="将向相同 Topic 再次写入（含原 Key/Value/Headers）。"
                    disabled={!selectedMsgKeys.length}
                    onConfirm={() => {
                      const keySet = new Set(selectedMsgKeys.map(String));
                      const rows = messages.filter((m) => keySet.has(`${m.partition}-${m.offset}`));
                      resendMessages(rows);
                    }}
                  >
                    <Button icon={<ThunderboltOutlined />} disabled={!connectionId || !selectedTopic || !selectedMsgKeys.length}>
                      批量重发
                    </Button>
                  </Popconfirm>
                  {/* @AI-Begin q4W9d 20260909 Claude */}
                  <Popconfirm
                    title="按所选消息聚合分区位点前缀删除？"
                    description="每分区取所选最大 offset+1 作为 beforeOffset，将删除该位点之前的全部消息，不可恢复。"
                    disabled={!selectedMsgKeys.length}
                    onConfirm={() => {
                      const keySet = new Set(selectedMsgKeys.map(String));
                      const rows = messages.filter((m) => keySet.has(`${m.partition}-${m.offset}`));
                      openDeleteModal(buildDeleteSpecs(rows));
                    }}
                  >
                    <Button danger icon={<DeleteOutlined />} disabled={!connectionId || !selectedTopic || !selectedMsgKeys.length}>
                      批量删除
                    </Button>
                  </Popconfirm>
                  <Button
                    danger
                    ghost
                    type="primary"
                    icon={<DeleteOutlined />}
                    disabled={!connectionId || !selectedTopic}
                    onClick={() => openDeleteModal([])}
                  >
                    按位点删除
                  </Button>
                  {/* @AI-End q4W9d 20260909 Claude */}
                </Form>
                <Table<KafkaMessageRow>
                  style={{ marginTop: 16 }}
                  rowKey={(r) => `${r.partition}-${r.offset}`}
                  loading={msgLoading}
                  dataSource={messages}
                  columns={msgColumns}
                  rowSelection={{
                    selectedRowKeys: selectedMsgKeys,
                    onChange: setSelectedMsgKeys,
                  }}
                  pagination={{
                    current: msgPage,
                    total: msgTotal,
                    pageSize: msgForm.getFieldValue('size') || 20,
                    onChange: (p) => searchMessages(p),
                  }}
                />
              </Card>
            ),
          },
          {
            key: 'consumers',
            label: '消费者管理',
            children: (
              <Card>
                <Button onClick={loadConsumerGroups} loading={cgLoading} disabled={!connectionId} style={{ marginBottom: 12 }}>
                  刷新消费组
                </Button>
                <Table<ConsumerGroupRow>
                  rowKey="groupId"
                  loading={cgLoading}
                  dataSource={consumerGroups}
                  columns={cgColumns}
                />
              </Card>
            ),
          },
          {
            key: 'history',
            label: '历史记录',
            children: (
              <Card>
                <Space style={{ marginBottom: 12 }} wrap align="start">
                  <RangePicker
                    showTime
                    value={historyRange}
                    onChange={(v) => {
                      if (v && v[0] && v[1]) {
                        const next = v as [dayjs.Dayjs, dayjs.Dayjs];
                        setHistoryRange(next);
                      }
                    }}
                  />
                  <Button type="primary" onClick={() => loadHistory()} disabled={!connectionId} loading={historyLoading}>
                    查询
                  </Button>
                  <Text type="secondary">
                    数据来自「消费进度」查询时的采样；无数据时请先在消费者管理中打开消费进度。
                  </Text>
                </Space>
                <Table
                  rowKey="id"
                  loading={historyLoading}
                  dataSource={historyRows}
                  pagination={{ pageSize: 50, total: historyTotal, showTotal: (t) => `共 ${t} 条` }}
                  columns={[
                    { title: '时间', dataIndex: 'recordedAt', render: (t: string) => t && dayjs(t).format('YYYY-MM-DD HH:mm:ss') },
                    { title: '消费组', dataIndex: 'consumerGroupId' },
                    { title: 'Topic', dataIndex: 'topic' },
                    { title: '分区', dataIndex: 'partitionNum', width: 80 },
                    { title: 'Lag', dataIndex: 'lag', width: 100 },
                  ]}
                />
              </Card>
            ),
          },
          // @AI-Begin n5R8v 20260909 Claude
          {
            key: 'message-audits',
            label: '删除记录',
            children: (
              <KafkaMessageAuditTab connectionId={connectionId ?? 0} active={activeTab === 'message-audits'} />
            ),
          },
          // @AI-End n5R8v 20260909 Claude
        ]}
      />

      <Drawer title={detailTopic?.name} open={detailOpen} onClose={() => setDetailOpen(false)} width={480}>
        {detailTopic && (
          <div>
            <p>分区数：{detailTopic.partitions}</p>
            <p>副本因子：{detailTopic.replicationFactor}</p>
          </div>
        )}
      </Drawer>

      {/* @AI-Begin m3R9t 20260512 @@Qoder */}
      <Modal
        title="新建 Topic"
        open={createModalOpen}
        onCancel={() => setCreateModalOpen(false)}
        onOk={submitCreateTopic}
        confirmLoading={createSubmitting}
        destroyOnClose
        afterClose={() => createForm.resetFields()}
      >
        <Form form={createForm} layout="vertical" initialValues={{ partitions: 6, replicationFactor: 1 }}>
          <Form.Item name="topicName" label="Topic 名称" rules={[{ required: true, message: '请输入 Topic 名称' }]}>
            <Input placeholder="例如 order-events" allowClear />
          </Form.Item>
          <Form.Item name="partitions" label="分区数" rules={[{ required: true, message: '请输入分区数' }]}>
            <InputNumber min={1} max={256} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="replicationFactor" label="副本因子" rules={[{ required: true, message: '请输入副本因子' }]}>
            <InputNumber min={1} max={10} style={{ width: '100%' }} />
          </Form.Item>
        </Form>
      </Modal>
      {/* @AI-End m3R9t 20260512 @@Qoder */}

      {/* @AI-Begin s6P2q 20260512 @@Qoder */}
      <Modal
        title={`创建消息 · ${selectedTopic || ''}`}
        open={produceModalOpen}
        onCancel={() => setProduceModalOpen(false)}
        onOk={submitProduceMessage}
        confirmLoading={produceSubmitting}
        destroyOnClose
        afterClose={() => produceForm.resetFields()}
      >
        <Form form={produceForm} layout="vertical">
          <Form.Item name="partition" label="分区（可选）">
            <InputNumber min={0} style={{ width: '100%' }} placeholder="留空则由 Kafka 选择分区" />
          </Form.Item>
          <Form.Item name="key" label="Key（可选）">
            <Input allowClear />
          </Form.Item>
          <Form.Item name="value" label="Value" rules={[{ required: true, message: '请输入消息内容' }]}>
            <Input.TextArea rows={6} allowClear placeholder="消息体（字符串）" />
          </Form.Item>
        </Form>
      </Modal>

      {/* @AI-Begin e7T3s 20260909 Claude */}
      {connectionId && selectedTopic && (
        <DeleteMessagesModal
          open={deleteModalOpen}
          connectionId={connectionId}
          topic={selectedTopic}
          initialSpecs={deleteInitialSpecs}
          onClose={() => setDeleteModalOpen(false)}
          onDeleted={() => {
            setDeleteModalOpen(false);
            setSelectedMsgKeys([]);
            searchMessages(msgPage);
          }}
        />
      )}
      {/* @AI-End e7T3s 20260909 Claude */}

      <Drawer title={`消费进度 · ${lagGroupId}`} open={lagDrawerOpen} onClose={() => setLagDrawerOpen(false)} width={780}>
        <Table
          rowKey={(r) => `${r.topic}-${r.partition}`}
          loading={lagLoading}
          dataSource={lagRows}
          pagination={false}
          size="small"
          columns={[
            { title: 'Topic', dataIndex: 'topic', ellipsis: true },
            { title: '分区', dataIndex: 'partition', width: 72 },
            { title: '当前 offset', dataIndex: 'currentOffset', width: 120 },
            { title: '末端 offset', dataIndex: 'endOffset', width: 120 },
            { title: 'Lag', dataIndex: 'lag', width: 90 },
            { title: '状态', dataIndex: 'lagStatus', width: 100 },
          ]}
        />
      </Drawer>
      {/* @AI-End s6P2q 20260512 @@Qoder */}
    </div>
  );
};

export default KafkaManager;
// @AI-End k9M2n 20260512 @@Qoder
