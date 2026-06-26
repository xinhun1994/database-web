// @AI-Begin ET001 20260626 Claude
import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  Card,
  Table,
  Tag,
  Button,
  Space,
  Tooltip,
  Typography,
  message,
  Popconfirm,
  Badge,
} from 'antd';
import {
  ReloadOutlined,
  DownloadOutlined,
  CheckCircleOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import api from '../utils/api';
import { useAuth } from '../contexts/AuthContext';

const { Text } = Typography;

interface ExportTask {
  id: number;
  username: string;
  connectionId: number | null;
  sql: string | null;
  format: string | null;
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'NEED_APPROVAL';
  rowLimit: number | null;
  rowCount: number | null;
  errorMsg: string | null;
  approved: boolean;
  createTime: string;
  finishTime: string | null;
}

const STATUS_TAG: Record<ExportTask['status'], { color: string; text: string; icon?: React.ReactNode }> = {
  PENDING:       { color: 'default',   text: '排队中',   icon: <SyncOutlined spin /> },
  RUNNING:       { color: 'processing', text: '执行中',  icon: <SyncOutlined spin /> },
  SUCCESS:       { color: 'success',   text: '已完成' },
  FAILED:        { color: 'error',     text: '失败' },
  NEED_APPROVAL: { color: 'warning',   text: '待审批' },
};

/** 需要持续轮询的状态 */
const POLLING_STATUSES: ExportTask['status'][] = ['PENDING', 'RUNNING'];

const POLL_INTERVAL = 3000;

const ExportTaskManager: React.FC = () => {
  const { hasRole } = useAuth();
  const isAdmin = hasRole('ADMIN');

  const [tasks, setTasks] = useState<ExportTask[]>([]);
  const [loading, setLoading] = useState(false);
  const [approving, setApproving] = useState<number | null>(null);
  const [downloading, setDownloading] = useState<number | null>(null);

  // 轮询定时器 ref，避免重复创建
  const pollTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const tasksRef = useRef<ExportTask[]>([]);
  tasksRef.current = tasks;

  const fetchTasks = useCallback(async (silent = false) => {
    if (!silent) setLoading(true);
    try {
      const res = await api.get('/export-tasks');
      const data: ExportTask[] = res.data || [];
      setTasks(data);
    } catch (err: any) {
      if (!silent) message.error('加载导出任务失败：' + (err.response?.data?.message || err.message));
    } finally {
      if (!silent) setLoading(false);
    }
  }, []);

  // 轮询：有任务处于 PENDING/RUNNING 时每 3s 静默刷新
  const schedulePoll = useCallback(() => {
    if (pollTimer.current) clearTimeout(pollTimer.current);
    const hasPending = tasksRef.current.some(t => POLLING_STATUSES.includes(t.status));
    if (!hasPending) return;
    pollTimer.current = setTimeout(async () => {
      await fetchTasks(true);
      schedulePoll();
    }, POLL_INTERVAL);
  }, [fetchTasks]);

  useEffect(() => {
    fetchTasks();
  }, [fetchTasks]);

  // 每次 tasks 变化后重新决定是否需要轮询
  useEffect(() => {
    schedulePoll();
    return () => { if (pollTimer.current) clearTimeout(pollTimer.current); };
  }, [tasks, schedulePoll]);

  const handleApprove = async (id: number) => {
    setApproving(id);
    try {
      await api.post(`/export-tasks/${id}/approve`);
      message.success('已审批，任务将继续执行');
      await fetchTasks(true);
    } catch (err: any) {
      message.error('审批失败：' + (err.response?.data?.message || err.message));
    } finally {
      setApproving(null);
    }
  };

  const handleDownload = async (task: ExportTask) => {
    setDownloading(task.id);
    try {
      // @AI-Begin ET014 20260626 Claude
      // api 拦截器返回 response.data（Blob 本身），res 直接就是 Blob，不能再 .data
      const blob = await api.get(`/export-tasks/${task.id}/download`, { responseType: 'blob' }) as unknown as Blob;
      const fmt = (task.format || 'JSON').toUpperCase();
      const extMap: Record<string, string> = { EXCEL: '.xlsx', INSERT: '.sql', UPDATE: '.sql', JSON: '.json' };
      const defaultName = `export_task_${task.id}${extMap[fmt] ?? '.json'}`;
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.download = defaultName;
      a.href = url;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
      // @AI-End ET014 20260626 Claude
    } catch (err: any) {
      message.error('下载失败：' + (err.message));
    } finally {
      setDownloading(null);
    }
  };

  const columns: ColumnsType<ExportTask> = [
    {
      title: 'ID',
      dataIndex: 'id',
      key: 'id',
      width: 70,
    },
    ...(isAdmin ? [{
      title: '提交人',
      dataIndex: 'username',
      key: 'username',
      width: 110,
    }] : []),
    // @AI-Begin ET019 20260627 Claude
    {
      title: '文件类型',
      dataIndex: 'format',
      key: 'format',
      width: 100,
      render: (v: string | null) => {
        const map: Record<string, { label: string; color: string }> = {
          EXCEL:  { label: 'Excel',      color: 'green'  },
          JSON:   { label: 'JSON',       color: 'blue'   },
          INSERT: { label: 'INSERT SQL', color: 'orange' },
          UPDATE: { label: 'UPDATE SQL', color: 'volcano' },
        };
        const fmt = (v || 'JSON').toUpperCase();
        const info = map[fmt] || { label: fmt, color: 'default' };
        return <Tag color={info.color}>{info.label}</Tag>;
      },
    },
    // @AI-End ET019 20260627 Claude
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 110,
      render: (v: ExportTask['status']) => {
        const s = STATUS_TAG[v] || { color: 'default', text: v };
        return (
          <Tag color={s.color} icon={s.icon}>
            {s.text}
          </Tag>
        );
      },
    },
    {
      title: '行数',
      key: 'rowCount',
      width: 110,
      render: (_: any, row: ExportTask) => {
        const count = row.rowCount != null ? row.rowCount.toLocaleString() : '-';
        const limit = row.rowLimit != null ? row.rowLimit.toLocaleString() : null;
        return limit ? `${count} / ${limit}` : count;
      },
    },
    {
      title: 'SQL',
      dataIndex: 'sql',
      key: 'sql',
      ellipsis: true,
      render: (v: string | null) =>
        v ? (
          <Tooltip
            title={<pre style={{ maxWidth: 500, whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>{v}</pre>}
            overlayStyle={{ maxWidth: 540 }}
          >
            <Text style={{ maxWidth: 260, display: 'inline-block' }} ellipsis>{v}</Text>
          </Tooltip>
        ) : '-',
    },
    {
      title: '错误信息',
      dataIndex: 'errorMsg',
      key: 'errorMsg',
      ellipsis: true,
      render: (v: string | null) =>
        v ? (
          <Tooltip title={v}>
            <Text type="danger" ellipsis style={{ maxWidth: 200 }}>{v}</Text>
          </Tooltip>
        ) : '-',
    },
    {
      title: '提交时间',
      dataIndex: 'createTime',
      key: 'createTime',
      width: 170,
      render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-',
    },
    {
      title: '完成时间',
      dataIndex: 'finishTime',
      key: 'finishTime',
      width: 170,
      render: (v: string | null) => v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-',
    },
    {
      title: '操作',
      key: 'actions',
      width: 160,
      fixed: 'right' as const,
      render: (_: any, row: ExportTask) => (
        <Space>
          {row.status === 'SUCCESS' && (
            <Button
              size="small"
              type="primary"
              icon={<DownloadOutlined />}
              loading={downloading === row.id}
              onClick={() => handleDownload(row)}
            >
              下载
            </Button>
          )}
          {row.status === 'NEED_APPROVAL' && isAdmin && (
            <Popconfirm
              title="确认审批通过该导出任务？"
              onConfirm={() => handleApprove(row.id)}
              okText="确认"
              cancelText="取消"
            >
              <Button
                size="small"
                icon={<CheckCircleOutlined />}
                loading={approving === row.id}
              >
                审批
              </Button>
            </Popconfirm>
          )}
          {row.status === 'NEED_APPROVAL' && !isAdmin && (
            <Text type="warning" style={{ fontSize: 12 }}>待管理员审批</Text>
          )}
        </Space>
      ),
    },
  ];

  // 统计待审批数量，用于标题角标
  const needApprovalCount = tasks.filter(t => t.status === 'NEED_APPROVAL').length;

  const titleNode = (
    <Space>
      导出任务
      {needApprovalCount > 0 && isAdmin && (
        <Badge count={needApprovalCount} title={`${needApprovalCount} 条待审批`} />
      )}
    </Space>
  );

  return (
    <Card
      title={titleNode}
      style={{ margin: 16 }}
      extra={
        <Button icon={<ReloadOutlined />} onClick={() => fetchTasks()} loading={loading}>
          刷新
        </Button>
      }
    >
      <Table<ExportTask>
        rowKey="id"
        dataSource={tasks}
        columns={columns}
        loading={loading}
        scroll={{ x: 1100 }}
        pagination={{ pageSize: 20, showTotal: t => `共 ${t} 条` }}
      />
    </Card>
  );
};

export default ExportTaskManager;
// @AI-End ET001 20260626 Claude
