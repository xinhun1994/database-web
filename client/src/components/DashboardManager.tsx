// @AI-Begin Dm1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import {
  Button, Card, Col, Empty, Form, Input, InputNumber, Modal, Row, Select, Space, Spin, message, Popconfirm,
} from 'antd';
// @AI-Begin eK3mN 20260626 Claude
import { PlusOutlined, DeleteOutlined, ReloadOutlined, EditOutlined } from '@ant-design/icons';
// @AI-End eK3mN 20260626 Claude
import api from '../utils/api';
import ResultChart, { ChartType } from './ResultChart';

interface Dashboard {
  id: number;
  name: string;
  description?: string;
}

interface DashboardCard {
  id: number;
  dashboardId: number;
  title: string;
  connectionId: number;
  sql: string;
  chartType: string;
  fieldMapping?: string;
  refreshIntervalSec?: number;
}

interface ConnectionOption {
  id: number;
  name: string;
}

/**
 * 单个看板卡片：自取数 + 按间隔轮询 + 渲染图表。
 */
// @AI-Begin tR8pW 20260626 Claude
const CardView: React.FC<{ card: DashboardCard; onDelete: (id: number) => void; onEdit: (card: DashboardCard) => void }> = ({ card, onDelete, onEdit }) => {
// @AI-End tR8pW 20260626 Claude
  const [rows, setRows] = useState<Array<Record<string, any>>>([]);
  const [loading, setLoading] = useState(false);

  const fetchData = useCallback(async () => {
    setLoading(true);
    try {
      const res: any = await api.get(`/dashboards/cards/${card.id}/data`);
      setRows(res.data?.records || []);
    } catch (e: any) {
      message.error(`卡片「${card.title}」取数失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  }, [card.id, card.title]);

  useEffect(() => {
    fetchData();
    const interval = card.refreshIntervalSec && card.refreshIntervalSec > 0 ? card.refreshIntervalSec : 0;
    if (interval > 0) {
      const timer = setInterval(fetchData, interval * 1000);
      return () => clearInterval(timer);
    }
  }, [fetchData, card.refreshIntervalSec]);

  let xField: string | undefined;
  let yFields: string[] | undefined;
  try {
    if (card.fieldMapping) {
      const fm = JSON.parse(card.fieldMapping);
      xField = fm.x;
      yFields = Array.isArray(fm.y) ? fm.y : fm.y ? [fm.y] : undefined;
    }
  } catch {
    // 忽略非法 fieldMapping，回退为自动推断
  }

  return (
    <Card
      size="small"
      title={card.title}
      extra={
        <Space>
          <Button size="small" type="text" icon={<ReloadOutlined />} onClick={fetchData} />
          {/* @AI-Begin qJ5xH 20260626 Claude */}
          <Button size="small" type="text" icon={<EditOutlined />} onClick={() => onEdit(card)} />
          {/* @AI-End qJ5xH 20260626 Claude */}
          <Popconfirm title="删除该卡片？" onConfirm={() => onDelete(card.id)}>
            <Button size="small" type="text" danger icon={<DeleteOutlined />} />
          </Popconfirm>
        </Space>
      }
    >
      <Spin spinning={loading}>
        {rows.length > 0 ? (
          <ResultChart data={rows} chartType={(card.chartType as ChartType) || 'bar'} xField={xField} yFields={yFields} />
        ) : (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无数据" />
        )}
      </Spin>
    </Card>
  );
};

const DashboardManager: React.FC = () => {
  const [dashboards, setDashboards] = useState<Dashboard[]>([]);
  const [activeId, setActiveId] = useState<number | undefined>();
  const [cards, setCards] = useState<DashboardCard[]>([]);
  const [connections, setConnections] = useState<ConnectionOption[]>([]);
  const [dashModalOpen, setDashModalOpen] = useState(false);
  const [cardModalOpen, setCardModalOpen] = useState(false);
  const [dashForm] = Form.useForm();
  const [cardForm] = Form.useForm();
  // @AI-Begin hM2vB 20260626 Claude
  const [editingCard, setEditingCard] = useState<DashboardCard | null>(null);
  const [editCardModalOpen, setEditCardModalOpen] = useState(false);
  const [editCardForm] = Form.useForm();
  // @AI-End hM2vB 20260626 Claude

  const loadDashboards = useCallback(async () => {
    const res: any = await api.get('/dashboards');
    const list: Dashboard[] = res.data || [];
    setDashboards(list);
    setActiveId((prev) => prev ?? (list.length > 0 ? list[0].id : undefined));
  }, []);

  const loadCards = useCallback(async (dashboardId: number) => {
    const res: any = await api.get(`/dashboards/${dashboardId}/cards`);
    setCards(res.data || []);
  }, []);

  useEffect(() => {
    loadDashboards();
    api.get('/connection').then((res: any) => setConnections(res.data || [])).catch(() => {});
  }, [loadDashboards]);

  useEffect(() => {
    if (activeId) {
      loadCards(activeId);
    } else {
      setCards([]);
    }
  }, [activeId, loadCards]);

  const handleCreateDashboard = async () => {
    const values = await dashForm.validateFields();
    const res: any = await api.post('/dashboards', values);
    message.success('看板已创建');
    setDashModalOpen(false);
    dashForm.resetFields();
    await loadDashboards();
    setActiveId(res.data?.id);
  };

  const handleDeleteDashboard = async () => {
    if (!activeId) return;
    await api.delete(`/dashboards/${activeId}`);
    message.success('看板已删除');
    setActiveId(undefined);
    await loadDashboards();
  };

  const handleCreateCard = async () => {
    const values = await cardForm.validateFields();
    const yFields = (values.yFields || '').split(',').map((s: string) => s.trim()).filter(Boolean);
    const payload = {
      dashboardId: activeId,
      title: values.title,
      connectionId: values.connectionId,
      sql: values.sql,
      chartType: values.chartType,
      refreshIntervalSec: values.refreshIntervalSec,
      fieldMapping: JSON.stringify({ x: values.xField, y: yFields }),
    };
    await api.post('/dashboards/cards', payload);
    message.success('卡片已添加');
    setCardModalOpen(false);
    cardForm.resetFields();
    if (activeId) loadCards(activeId);
  };

  const handleDeleteCard = async (id: number) => {
    await api.delete(`/dashboards/cards/${id}`);
    if (activeId) loadCards(activeId);
  };

  // @AI-Begin nP6yL 20260626 Claude
  const handleOpenEditCard = (card: DashboardCard) => {
    setEditingCard(card);
    let xField = '';
    let yFields = '';
    try {
      if (card.fieldMapping) {
        const fm = JSON.parse(card.fieldMapping);
        xField = fm.x || '';
        yFields = Array.isArray(fm.y) ? fm.y.join(', ') : (fm.y || '');
      }
    } catch {
      // 忽略
    }
    editCardForm.setFieldsValue({
      title: card.title,
      connectionId: card.connectionId,
      sql: card.sql,
      chartType: card.chartType || 'bar',
      refreshIntervalSec: card.refreshIntervalSec ?? 0,
      xField,
      yFields,
    });
    setEditCardModalOpen(true);
  };

  const handleUpdateCard = async () => {
    if (!editingCard) return;
    const values = await editCardForm.validateFields();
    const yFields = (values.yFields || '').split(',').map((s: string) => s.trim()).filter(Boolean);
    const payload = {
      dashboardId: editingCard.dashboardId,
      title: values.title,
      connectionId: values.connectionId,
      sql: values.sql,
      chartType: values.chartType,
      refreshIntervalSec: values.refreshIntervalSec,
      fieldMapping: JSON.stringify({ x: values.xField, y: yFields }),
    };
    await api.put(`/dashboards/cards/${editingCard.id}`, payload);
    message.success('卡片已更新');
    setEditCardModalOpen(false);
    setEditingCard(null);
    editCardForm.resetFields();
    if (activeId) loadCards(activeId);
  };
  // @AI-End nP6yL 20260626 Claude

  return (
    <div style={{ padding: 16 }}>
      <Space style={{ marginBottom: 16 }} wrap>
        <Select
          style={{ width: 240 }}
          placeholder="选择看板"
          value={activeId}
          onChange={setActiveId}
          options={dashboards.map((d) => ({ value: d.id, label: d.name }))}
        />
        <Button icon={<PlusOutlined />} onClick={() => setDashModalOpen(true)}>新建看板</Button>
        {activeId && (
          <>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => setCardModalOpen(true)}>添加卡片</Button>
            <Popconfirm title="删除当前看板及其卡片？" onConfirm={handleDeleteDashboard}>
              <Button danger icon={<DeleteOutlined />}>删除看板</Button>
            </Popconfirm>
          </>
        )}
      </Space>

      {!activeId ? (
        <Empty description="还没有看板，点击「新建看板」开始" />
      ) : (
        <Row gutter={[16, 16]}>
          {cards.map((card) => (
            <Col key={card.id} xs={24} lg={12} xxl={8}>
              {/* @AI-Begin wC4zR 20260626 Claude */}
              <CardView card={card} onDelete={handleDeleteCard} onEdit={handleOpenEditCard} />
              {/* @AI-End wC4zR 20260626 Claude */}
            </Col>
          ))}
          {cards.length === 0 && <Col span={24}><Empty description="该看板暂无卡片" /></Col>}
        </Row>
      )}

      <Modal title="新建看板" open={dashModalOpen} onOk={handleCreateDashboard} onCancel={() => setDashModalOpen(false)}>
        <Form form={dashForm} layout="vertical">
          <Form.Item name="name" label="看板名称" rules={[{ required: true, message: '请输入看板名称' }]}>
            <Input placeholder="如：销售概览" />
          </Form.Item>
          <Form.Item name="description" label="描述">
            <Input.TextArea rows={2} />
          </Form.Item>
        </Form>
      </Modal>

      {/* @AI-Begin sG7nT 20260626 Claude */}
      <Modal
        title="修改卡片"
        open={editCardModalOpen}
        onOk={handleUpdateCard}
        onCancel={() => { setEditCardModalOpen(false); setEditingCard(null); editCardForm.resetFields(); }}
        width={640}
        okText="保存"
        cancelText="取消"
      >
        <Form form={editCardForm} layout="vertical" initialValues={{ chartType: 'bar', refreshIntervalSec: 0 }}>
          <Form.Item name="title" label="标题" rules={[{ required: true, message: '请输入标题' }]}>
            <Input />
          </Form.Item>
          <Form.Item name="connectionId" label="连接" rules={[{ required: true, message: '请选择连接' }]}>
            <Select options={connections.map((c) => ({ value: c.id, label: c.name }))} showSearch optionFilterProp="label" />
          </Form.Item>
          <Form.Item name="sql" label="SQL（SELECT）" rules={[{ required: true, message: '请输入查询 SQL' }]}>
            <Input.TextArea rows={3} />
          </Form.Item>
          <Form.Item name="chartType" label="图表类型">
            <Select
              options={[
                { value: 'bar', label: '柱状图' },
                { value: 'line', label: '折线图' },
                { value: 'area', label: '面积图' },
                { value: 'pie', label: '饼图' },
              ]}
            />
          </Form.Item>
          <Form.Item name="xField" label="维度字段（X / 类目）" tooltip="留空则取第一列">
            <Input placeholder="如：month" />
          </Form.Item>
          <Form.Item name="yFields" label="度量字段（逗号分隔）" tooltip="留空则取其余列">
            <Input placeholder="如：amount,count" />
          </Form.Item>
          <Form.Item name="refreshIntervalSec" label="自动刷新间隔（秒，0=不刷新）">
            <InputNumber min={0} style={{ width: '100%' }} />
          </Form.Item>
        </Form>
      </Modal>
      {/* @AI-End sG7nT 20260626 Claude */}

      <Modal title="添加卡片" open={cardModalOpen} onOk={handleCreateCard} onCancel={() => setCardModalOpen(false)} width={640}>
        <Form form={cardForm} layout="vertical" initialValues={{ chartType: 'bar', refreshIntervalSec: 0 }}>
          <Form.Item name="title" label="标题" rules={[{ required: true, message: '请输入标题' }]}>
            <Input />
          </Form.Item>
          <Form.Item name="connectionId" label="连接" rules={[{ required: true, message: '请选择连接' }]}>
            <Select options={connections.map((c) => ({ value: c.id, label: c.name }))} showSearch optionFilterProp="label" />
          </Form.Item>
          <Form.Item name="sql" label="SQL（SELECT）" rules={[{ required: true, message: '请输入查询 SQL' }]}>
            <Input.TextArea rows={3} placeholder="SELECT month, amount FROM sales ORDER BY month" />
          </Form.Item>
          <Form.Item name="chartType" label="图表类型">
            <Select
              options={[
                { value: 'bar', label: '柱状图' },
                { value: 'line', label: '折线图' },
                { value: 'area', label: '面积图' },
                { value: 'pie', label: '饼图' },
              ]}
            />
          </Form.Item>
          <Form.Item name="xField" label="维度字段（X / 类目）" tooltip="留空则取第一列">
            <Input placeholder="如：month" />
          </Form.Item>
          <Form.Item name="yFields" label="度量字段（逗号分隔）" tooltip="留空则取其余列">
            <Input placeholder="如：amount,count" />
          </Form.Item>
          <Form.Item name="refreshIntervalSec" label="自动刷新间隔（秒，0=不刷新）">
            <InputNumber min={0} style={{ width: '100%' }} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

export default DashboardManager;
// @AI-End Dm1Ev 20260625 Claude
