// @AI-Begin As1tP 20261015 Claude Code
import React, { useMemo, useState } from 'react';
import { Alert, Button, Input, Space, Table, Tag, Tooltip, Typography } from 'antd';
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  DatabaseOutlined,
  EditOutlined,
  FieldTimeOutlined,
  LoadingOutlined,
  LockOutlined,
  ProfileOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { AgentStepEvent } from '../../types';

const { Text } = Typography;

interface AgentStepsProps {
  steps: AgentStepEvent[];
  /** 是否可批准写操作（ADMIN/EXECUTE） */
  canWrite: boolean;
  /** 已在前端处理过决定的 stepId，避免重复点击 */
  decidedStepIds: Record<string, boolean>;
  onDecision: (stepId: string, approved: boolean, editedSql?: string) => void;
  decidingStepId?: string | null;
  /** 是否为进行中的任务；历史回放传 false，待确认步骤显示为已过期 */
  live?: boolean;
}

interface MergedStep {
  stepId: string;
  tool?: string;
  title?: string;
  sql?: string;
  write?: boolean;
  waiting?: boolean;
  status?: string;
  hitRules?: string[];
  estimatedRows?: number | null;
  affectedRows?: number;
  errorMessage?: string;
  preview?: AgentStepEvent['preview'];
  text?: string;
}

const TOOL_TITLES: Record<string, string> = {
  list_tables: '查看表清单',
  describe_table: '查看表结构',
  run_select_sql: '执行查询',
  write_sql: '执行写操作',
};

/** 把 start/approval/result 三类事件按 stepId 合并为一行 */
const mergeSteps = (events: AgentStepEvent[]): MergedStep[] => {
  const map = new Map<string, MergedStep>();
  const order: string[] = [];
  for (const event of events) {
    if (!map.has(event.stepId)) {
      map.set(event.stepId, { stepId: event.stepId });
      order.push(event.stepId);
    }
    const row = map.get(event.stepId)!;
    if (event.tool) {
      row.tool = event.tool;
    }
    if (event.title) {
      row.title = event.title;
    }
    if (event.sql) {
      row.sql = event.sql;
    }
    if (typeof event.write === 'boolean') {
      row.write = event.write;
    }
    if (event.type === 'approval_required') {
      row.waiting = true;
    }
    if (event.type === 'tool_result') {
      row.waiting = false;
      row.status = event.statusDetail;
      row.affectedRows = event.affectedRows;
      row.errorMessage = event.errorMessage;
      row.preview = event.preview;
      row.text = event.text;
    } else if (event.hitRules) {
      row.hitRules = event.hitRules;
      row.estimatedRows = event.estimatedRows;
    }
  }
  return order.map((id) => map.get(id)!);
};

const StatusIcon: React.FC<{ row: MergedStep }> = ({ row }) => {
  if (row.waiting) {
    return <WarningOutlined style={{ color: '#faad14' }} />;
  }
  if (row.status === 'success') {
    return <CheckCircleOutlined style={{ color: '#52c41a' }} />;
  }
  if (row.status === 'failed') {
    return <CloseCircleOutlined style={{ color: '#ff4d4f' }} />;
  }
  if (row.status === 'rejected') {
    return <LockOutlined style={{ color: '#8c8c8c' }} />;
  }
  return <LoadingOutlined style={{ color: '#1890ff' }} />;
};

const MiniPreviewTable: React.FC<{ preview: NonNullable<MergedStep['preview']> }> = ({ preview }) => {
  const columns = (preview.columns || []).map((name) => ({
    title: name,
    dataIndex: name,
    ellipsis: true,
    render: (value: unknown) =>
      value === null || value === undefined ? <Text type="secondary">NULL</Text> : String(value),
  }));
  const rows = (preview.rows || []).slice(0, 8).map((record, index) => ({ __key: index, ...record }));
  return (
    <div style={{ marginTop: 6 }}>
      <Table
        size="small"
        columns={columns}
        dataSource={rows}
        rowKey="__key"
        pagination={false}
        scroll={{ x: 'max-content' }}
      />
      <Text type="secondary" style={{ fontSize: 12 }}>
        共 {preview.total ?? (preview.rows || []).length} 行
        {preview.truncated ? '（仅预览前 50 行）' : ''}
      </Text>
    </div>
  );
};

/**
 * Agent 步骤时间线：展示工具调用、写操作审批卡与执行结果。
 */
const AgentSteps: React.FC<AgentStepsProps> = ({
  steps,
  canWrite,
  decidedStepIds,
  onDecision,
  decidingStepId,
  live = true,
}) => {
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editedSql, setEditedSql] = useState('');
  const rows = useMemo(() => mergeSteps(steps), [steps]);

  if (rows.length === 0) {
    return null;
  }

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
      {rows.map((row) => {
        const title = row.title || (row.tool ? TOOL_TITLES[row.tool] || row.tool : '执行中');
        const decided = !!decidedStepIds[row.stepId];
        return (
          <div
            key={row.stepId}
            style={{
              border: '1px solid #f0f0f0',
              borderRadius: 8,
              padding: '6px 10px',
              background: '#fafafa',
              fontSize: 13,
            }}
          >
            <Space size={6} wrap>
              <StatusIcon row={row} />
              {row.write ? <EditOutlined /> : row.tool === 'run_select_sql' ? <DatabaseOutlined /> : <ProfileOutlined />}
              <Text strong>{title}</Text>
              {row.write && <Tag color="orange">写操作</Tag>}
              {typeof row.affectedRows === 'number' && row.status === 'success' && (
                <Tag color="green">影响 {row.affectedRows} 行</Tag>
              )}
            </Space>

            {row.sql && (
              <pre
                style={{
                  margin: '6px 0',
                  padding: 8,
                  background: '#fff',
                  borderRadius: 4,
                  fontSize: 12,
                  whiteSpace: 'pre-wrap',
                  wordBreak: 'break-word',
                  maxHeight: 160,
                  overflow: 'auto',
                }}
              >
                {row.sql}
              </pre>
            )}

            {row.text && !row.sql && (
              <Text type="secondary" style={{ fontSize: 12, whiteSpace: 'pre-wrap' }}>
                {row.text}
              </Text>
            )}

            {row.preview && row.preview.columns && row.preview.columns.length > 0 && (
              <MiniPreviewTable preview={row.preview} />
            )}

            {row.errorMessage && <Alert type="error" showIcon message={row.errorMessage} style={{ marginTop: 6 }} />}

            {row.waiting && !decided && live && (
              <div style={{ marginTop: 8 }}>
                {row.hitRules && row.hitRules.length > 0 && (
                  <Space size={4} wrap style={{ marginBottom: 6 }}>
                    <FieldTimeOutlined />
                    {row.hitRules.map((rule) => (
                      <Tag key={rule} color="red">
                        {rule}
                      </Tag>
                    ))}
                    {typeof row.estimatedRows === 'number' && (
                      <Text type="secondary" style={{ fontSize: 12 }}>
                        预估影响 {row.estimatedRows} 行
                      </Text>
                    )}
                  </Space>
                )}
                {editingId === row.stepId ? (
                  <div style={{ marginBottom: 6 }}>
                    <Input.TextArea
                      rows={4}
                      value={editedSql}
                      onChange={(e) => setEditedSql(e.target.value)}
                      style={{ fontFamily: 'monospace', fontSize: 12 }}
                    />
                  </div>
                ) : null}
                <Space wrap>
                  <Tooltip title={canWrite ? '' : '仅管理员/执行角色可批准写操作'}>
                    <Button
                      type="primary"
                      danger
                      size="small"
                      loading={decidingStepId === row.stepId}
                      disabled={!canWrite}
                      onClick={() =>
                        onDecision(
                          row.stepId,
                          true,
                          editingId === row.stepId ? editedSql : undefined
                        )
                      }
                    >
                      {editingId === row.stepId ? '批准编辑后的 SQL' : '批准执行'}
                    </Button>
                  </Tooltip>
                  <Button
                    size="small"
                    disabled={decidingStepId === row.stepId}
                    onClick={() => onDecision(row.stepId, false)}
                  >
                    拒绝
                  </Button>
                  <Button
                    type="link"
                    size="small"
                    onClick={() => {
                      setEditingId(editingId === row.stepId ? null : row.stepId);
                      setEditedSql(row.sql || '');
                    }}
                  >
                    {editingId === row.stepId ? '收起编辑' : '编辑 SQL'}
                  </Button>
                </Space>
              </div>
            )}
            {row.waiting && decided && live && (
              <Text type="secondary" style={{ fontSize: 12 }}>
                已提交决定，等待执行结果…
              </Text>
            )}
            {/* @AI-Begin As2tP 20261015 Claude Code */}
            {row.waiting && !live && (
              <Text type="warning" style={{ fontSize: 12 }}>
                任务已中断，该写操作未执行
              </Text>
            )}
            {/* @AI-End As2tP 20261015 Claude Code */}
            {row.status === 'rejected' && (
              <Text type="secondary" style={{ fontSize: 12 }}>
                用户已拒绝，未执行
              </Text>
            )}
          </div>
        );
      })}
    </div>
  );
};

export default AgentSteps;
// @AI-End As1tP 20261015 Claude Code
