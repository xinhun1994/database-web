// @AI-Begin Q8wE3 20260922 Claude Code
import React, { useState, useEffect, useMemo, useRef, useCallback } from 'react';
// @AI-End Q8wE3 20260922 Claude Code
// @AI-Begin ET006 20260626 Claude
import { useNavigate } from 'react-router-dom';
// @AI-End ET006 20260626 Claude
import {
  Card,
  Select,
  Input,
  InputNumber,
  Button,
  Table,
  Space,
  message,
  Switch,
  Modal,
  Form,
  Tooltip,
  Tag,
  Tabs,
  Descriptions,
  Alert,
  List,
  Typography,
  Collapse,
  Result,
  Spin,
  Dropdown,
  Menu,
  // @AI-Begin A1bC2 20260813 Claude
  Tree,
  // @AI-End A1bC2 20260813 Claude
} from 'antd';
import type { SortOrder } from 'antd/es/table/interface';
import {
  // @AI-Begin pR3mX 20260626 Claude
  HistoryOutlined,
  // @AI-End pR3mX 20260626 Claude
  PlayCircleOutlined,
  SaveOutlined,
  RollbackOutlined,
  CheckCircleOutlined,
  DownloadOutlined,
  SearchOutlined,
  ThunderboltOutlined,
  BarChartOutlined,
  SafetyCertificateOutlined,
  BulbOutlined,
  RobotOutlined,
  CopyOutlined,
  // @AI-Begin Qe8yN 20261015 Claude Code
  // AI助手按钮保留评论图标，点击改为唤起全局悬浮助手
  CommentOutlined,
  // @AI-End Qe8yN 20261015 Claude Code
  // @AI-Begin Xp4aQ 20260814 Claude
  PartitionOutlined,
  // @AI-End Xp4aQ 20260814 Claude
  // @AI-Begin N3fH6 20260922 Claude Code
  FolderOutlined,
  // @AI-End N3fH6 20260922 Claude Code
  // @AI-Begin k3Qx7 20261016 Claude Code
  // 连接树右键菜单与连接信息弹窗使用的图标
  ExportOutlined,
  InfoCircleOutlined,
  EyeOutlined,
  EyeInvisibleOutlined,
  // @AI-End k3Qx7 20261016 Claude Code
  // @AI-Begin L9mQ2 20261016 Claude Code
  // 执行中页签标题的转圈图标
  LoadingOutlined,
  // @AI-End L9mQ2 20261016 Claude Code
} from '@ant-design/icons';
// @AI-Begin r2Ku8 20260918 Claude Code
import api, { API_BASE_URL } from '../utils/api';
// @AI-End r2Ku8 20260918 Claude Code
import { formatDateTimeForDisplay } from '../utils/dateFormat';
import { copyToClipboard } from '../utils/copyToClipboard';
// @AI-Begin Q1aZ7 20261218 Claude Code
import {
  calculateDefaultColumnWidth,
  calculateResultTableScrollX,
  clampResultColumnWidth,
  getResultColumnWidthScopeKey,
  resolveResultColumnWidth,
} from '../utils/queryResultColumnWidth';
// @AI-End Q1aZ7 20261218 Claude Code
import axios from 'axios';
import {
  ConnectionConfig,
  // @AI-Begin W5tB7 20260922 Claude Code
  ConnectionGroupDetail,
  // @AI-End W5tB7 20260922 Claude Code
  QueryResult,
  SQLOptimizationRequest,
  SQLOptimizationResponse,
  QueryAnalysisRequest,
  QueryAnalysisResponse,
  SQLAuditRequest,
  SQLAuditResponse,
  SQLGenerationResponseData,
  SQLErrorFixRequest,
  SQLErrorFixResponse,
} from '../types';
import EditableTable from './EditableTable';
import SqlEditor from './SqlEditor';
// @AI-Begin Qe1aS 20261015 Claude Code
// 悬浮 AI 小助手：唤起全局浮窗；AI 请求构造与浮窗共用 builder
import { useFloatingAssistant } from '../contexts/FloatingAssistantContext';
import {
  buildErrorFixRequest,
  buildGenerationRequest,
  buildOptimizeRequest,
} from '../services/aiSqlActions';
// @AI-End Qe1aS 20261015 Claude Code
// @AI-Begin Ab2cD 20260813 Claude
import DatabaseTypeIcon from './DatabaseTypeIcon';
// @AI-End Ab2cD 20260813 Claude
// @AI-Begin Xp5bR 20260814 Claude
import ExplainPlanView, { ExplainTree } from './ExplainPlanView';
// @AI-End Xp5bR 20260814 Claude
// @AI-Begin Md1rK 20260814 Claude
import ReactMarkdown from 'react-markdown';
// @AI-End Md1rK 20260814 Claude
import { useAuth } from '../contexts/AuthContext';
import { useAIConfig } from '../contexts/AIConfigContext';
// @AI-Begin Qx1Ev 20260625 Claude
import { useTransaction } from '../contexts/TransactionContext';
// @AI-End Qx1Ev 20260625 Claude
// @AI-Begin hK7nZ 20260626 Claude
import QueryHistoryComponent from './QueryHistory';
// @AI-End hK7nZ 20260626 Claude
// @AI-Begin Zp4Fn 20260626 Claude
import type { MenuProps } from 'antd';
import { StarOutlined } from '@ant-design/icons';
// @AI-End Zp4Fn 20260626 Claude
// @AI-Begin G5hI6 20260813 Claude
import type { DataNode } from 'antd/es/tree';
// @AI-End G5hI6 20260813 Claude

const { TextArea } = Input;

// @AI-Begin Kl7mN 20260813 Claude
// 结果表格最多展示的行数及估算的紧凑行高
const RESULT_TABLE_MAX_ROWS = 8;
const RESULT_TABLE_ROW_HEIGHT = 22; // 估算行高（11px 字号 + 2px 上下内边距 + 边框）
// @AI-End Kl7mN 20260813 Claude

// @AI-Begin V2pR8 20261204 Claude Code
// ROWID 是随结果返回的内部定位列：不展示、不参与搜索/编辑，仅供保存与删除定位
const ROWID_COLUMN_NAME = 'ROWID';
const isRowidColumn = (key: string): boolean => key.toUpperCase() === ROWID_COLUMN_NAME;
// @AI-End V2pR8 20261204 Claude Code

// @AI-Begin R8mK2 20261218 Claude Code
// 查询结果表头单元格：在列右边缘渲染可拖动的列宽调整手柄
type ResultHeaderCellProps = React.TdHTMLAttributes<HTMLTableCellElement> & {
  resizeKey?: string;
  onResizeStart?: (event: React.MouseEvent<HTMLSpanElement>) => void;
};

const ResizableResultHeaderCell: React.FC<ResultHeaderCellProps> = ({
  resizeKey,
  onResizeStart,
  children,
  ...restProps
}) => (
  <th {...restProps}>
    {children}
    {resizeKey && onResizeStart ? (
      <span
        role="separator"
        aria-orientation="vertical"
        aria-label={`拖动调整列宽：${resizeKey}`}
        title="拖动调整列宽"
        className="query-result-column-resizer"
        onMouseDown={onResizeStart}
        onClick={(event) => event.stopPropagation()}
        onDoubleClick={(event) => event.stopPropagation()}
      />
    ) : null}
  </th>
);
// @AI-End R8mK2 20261218 Claude Code

// @AI-Begin S3xW9 20261218 Claude Code
// 固定引用，避免每次渲染重建表头组件导致表头重挂载
const RESULT_TABLE_COMPONENTS = {
  header: {
    cell: ResizableResultHeaderCell,
  },
};
// @AI-End S3xW9 20261218 Claude Code

// @AI-Begin m8Vt2 20261016 Claude Code
// 数据库类型中文展示名，连接树类型层与「连接信息」弹窗共用
const CONN_TYPE_LABELS: Record<string, string> = {
  oracle: 'Oracle',
  mysql: 'MySQL',
  dm: '达梦 (DM)',
  gaussdb: 'GaussDB',
  postgresql: 'PostgreSQL',
  redis: 'Redis',
  kafka: 'Kafka',
};

// 动态参数键中疑似敏感信息（密码/密钥/凭据/令牌）的匹配规则
const SECRET_PARAM_KEY_PATTERN = /password|secret|credential|token/i;

// 解析连接动态参数：实体中可能是 JSON 字符串，也可能直接是对象；统一转成键值对数组
const parseDynamicParams = (
  value: ConnectionConfig['dynamicParams']
): Array<{ key: string; value: string }> => {
  if (value == null || value === '') return [];
  if (typeof value === 'string') {
    try {
      const parsed = JSON.parse(value);
      if (typeof parsed !== 'object' || parsed === null) return [{ key: '', value: String(parsed) }];
      return Object.entries(parsed).map(([key, v]) => ({
        key,
        value: v == null ? '' : typeof v === 'string' ? v : JSON.stringify(v),
      }));
    } catch {
      // 非合法 JSON 时按原始字符串整体展示
      return [{ key: '', value }];
    }
  }
  return Object.entries(value).map(([key, v]) => ({
    key,
    value: v == null ? '' : typeof v === 'string' ? v : JSON.stringify(v),
  }));
};
// @AI-End m8Vt2 20261016 Claude Code

// @AI-Begin K3dR8 20261016 Claude Code
// 环境标签颜色映射：查询页连接信息条与「连接信息」弹窗共用
const ENV_TAG_COLORS: Record<string, string> = {
  DEV: 'default',
  TEST: 'blue',
  STAGING: 'orange',
  PROD: 'red',
};
// @AI-End K3dR8 20261016 Claude Code

// @AI-Begin I6aS0 20261016 Claude Code
// 生成查询页签的服务端会话 id：后端按 (连接id, 会话id) 持有独立物理连接，页签间事务互不干扰
const newQuerySessionId = (): string =>
  `qs-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
// @AI-End I6aS0 20261016 Claude Code

const QueryEditor: React.FC = () => {
  const { hasAnyRole, user } = useAuth();
  const { aiEnabled, features, auditEnforceOnExecute } = useAIConfig();
  // @AI-Begin Qx2Ev 20260625 Claude
  // @AI-Begin WM4kT 20260807 WorkBuddy
  // 需读取 hasUncommitted：手动提交模式下存在未提交更改时，提交/回滚按钮要红色警示并给出提示
  const { updateTx, hasUncommitted } = useTransaction();
  // @AI-End WM4kT 20260807 WorkBuddy
  // @AI-Begin ET007 20260626 Claude
  const navigate = useNavigate();
  // @AI-End ET007 20260626 Claude
  // @AI-End Qx2Ev 20260625 Claude
  const sqlGenerationAvailable = aiEnabled && features.sqlGeneration;
  const sqlOptimizationAvailable = aiEnabled && features.sqlOptimization;
  const sqlAuditAvailable = aiEnabled && features.sqlAudit;
  const queryAnalysisAvailable = aiEnabled && features.queryAnalysis;
  const errorFixAvailable = aiEnabled && features.errorFix;
  const chatAvailable = aiEnabled && features.agent;
  const canExecuteUpdate = hasAnyRole(['ADMIN', 'EXECUTE']);
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [selectedConnection, setSelectedConnection] = useState<ConnectionConfig | undefined>();
  const [sql, setSql] = useState<string>('');
  const [queryResults, setQueryResults] = useState<Array<{ sql: string; result: QueryResult | null; error?: string }>>([]);
  const [activeTab, setActiveTab] = useState<string>('0');
  // @AI-Begin N4pT6 20261016 Claude Code
  // 执行态按页签归属：记录各页签是否执行中（执行中允许切走，结果回写到发起页签）；兼容旧单值 setLoading 调用
  const [loadingTabs, setLoadingTabs] = useState<Record<string, boolean>>({});
  // @AI-End N4pT6 20261016 Claude Code
  const [autoCommit, setAutoCommit] = useState(true);
  const [current, setCurrent] = useState(1);
  const [size, setSize] = useState(20);
  const [redisDatabase, setRedisDatabase] = useState<number>(0);
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [editingRecord, setEditingRecord] = useState<Record<string, any> | null>(null);
  const [form] = Form.useForm();
  const [generationForm] = Form.useForm();
  const [exportModalVisible, setExportModalVisible] = useState(false);
  const [exportFormat, setExportFormat] = useState<string>('');
  const [exportTableName, setExportTableName] = useState<string>('');
  const [exportForm] = Form.useForm();
  const [exportLoading, setExportLoading] = useState(false);
  const [exportScope, setExportScope] = useState<'CURRENT_PAGE' | 'ALL'>('CURRENT_PAGE');
  const [searchTexts, setSearchTexts] = useState<Record<string, string>>({});
  const [filteredRecords, setFilteredRecords] = useState<Record<string, Record<string, any>[]>>({});
  const [localPagination, setLocalPagination] = useState<Record<string, { current: number; pageSize: number }>>({});
  const [selectedColumns, setSelectedColumns] = useState<Record<string, string[]>>({});
  // @AI-Begin T6nB4 20261218 Claude Code
  // 手动拖动后的列宽：scopeKey(querySessionId + 结果页签) -> 列名 -> 宽度
  const [resultColumnWidths, setResultColumnWidths] = useState<Record<string, Record<string, number>>>({});
  const columnResizeCleanupRef = useRef<(() => void) | null>(null);
  // @AI-End T6nB4 20261218 Claude Code
  // @AI-Begin U9pD1 20261218 Claude Code
  // 组件卸载时结束未完成的拖动，避免残留事件监听与拖动态样式
  useEffect(() => {
    return () => {
      columnResizeCleanupRef.current?.();
    };
  }, []);
  // @AI-End U9pD1 20261218 Claude Code
  const [selectedSqlText, setSelectedSqlText] = useState<string>('');
  // @AI-Begin G8tY5 20261204 Claude Code
  // 选中行按页签保存：切换页签/重新查询/翻页后清空；删除时按行内 ROWID 定位
  const [selectedRecordsByTab, setSelectedRecordsByTab] = useState<
    Record<string, { keys: React.Key[]; rows: Record<string, any>[] }>
  >({});
  const clearSelectedRecords = (tabKey: string) => {
    setSelectedRecordsByTab((prev) => ({ ...prev, [tabKey]: { keys: [], rows: [] } }));
  };
  // @AI-End G8tY5 20261204 Claude Code
  // @AI-Begin Qa1bC 20260813 Claude
  // 多查询页签：切换时先快照当前页签、再恢复目标页签
  // @AI-Begin P7sW1 20261016 Claude Code
  // 快照内容：SQL/结果等状态 + 连接、提交模式、未提交标记、分页参数（每页签独立连接，互不干扰）
  // @AI-End P7sW1 20261016 Claude Code
  interface QueryTabSnapshot {
    id: string;
    title: string;
    sql: string;
    queryResults: Array<{ sql: string; result: QueryResult | null; error?: string }>;
    activeTab: string;
    selectedSqlText: string;
    searchTexts: Record<string, string>;
    filteredRecords: Record<string, Record<string, any>[]>;
    localPagination: Record<string, { current: number; pageSize: number }>;
    selectedColumns: Record<string, string[]>;
    // @AI-Begin R2vY5 20261016 Claude Code
    connectionId?: number;
    autoCommit: boolean;
    hasUncommitted: boolean;
    current: number;
    size: number;
    // @AI-End R2vY5 20261016 Claude Code
    // @AI-Begin J7bT1 20261016 Claude Code
    // 服务端会话 id：每页签唯一，执行/事务/导出请求携带，后端按 (连接id, 会话id) 持有独立物理连接
    sessionId: string;
    // @AI-End J7bT1 20261016 Claude Code
  }

  // 生成一个空查询页签快照；新增页签默认继承当前激活页签的连接与提交模式（由调用方传入）
  // @AI-Begin T8xB3 20261016 Claude Code
  const createEmptyTab = (
    id: string,
    seq: number,
    inherit?: { connectionId?: number; autoCommit: boolean; size: number }
  ): QueryTabSnapshot => ({
  // @AI-End T8xB3 20261016 Claude Code
    id,
    title: `查询 ${seq}`,
    sql: '',
    queryResults: [],
    activeTab: '0',
    selectedSqlText: '',
    searchTexts: {},
    filteredRecords: {},
    localPagination: {},
    selectedColumns: {},
    // @AI-Begin V6zF9 20261016 Claude Code
    connectionId: inherit?.connectionId,
    autoCommit: inherit?.autoCommit ?? true,
    hasUncommitted: false,
    current: 1,
    size: inherit?.size ?? 20,
    // @AI-End V6zF9 20261016 Claude Code
    // @AI-Begin K8cU2 20261016 Claude Code
    sessionId: newQuerySessionId(),
    // @AI-End K8cU2 20261016 Claude Code
  });

  // @AI-Begin L9dV3 20261016 Claude Code
  // 首个页签只创建一次：其服务端会话 id 同时供 queryTabs 与 querySessionId 初始化
  const [initialTab] = useState<QueryTabSnapshot>(() => createEmptyTab('qt-1', 1));
  // @AI-End L9dV3 20261016 Claude Code
  const [queryTabs, setQueryTabs] = useState<QueryTabSnapshot[]>([initialTab]);
  const [activeQueryTabId, setActiveQueryTabId] = useState<string>('qt-1');
  const queryTabSeqRef = useRef(1);
  // 恢复快照时置位，让两个派生 effect 跳过本次提交，避免覆盖恢复值
  const restoringRef = useRef(false);
  // @AI-Begin M0eW4 20261016 Claude Code
  // 当前激活页签的服务端会话 id：随页签快照持久/恢复；执行、事务、行内编辑、导出请求携带它走后端会话级物理连接
  const [querySessionId, setQuerySessionId] = useState<string>(initialTab.sessionId);
  // @AI-End M0eW4 20261016 Claude Code
  // @AI-Begin X1cH4 20261016 Claude Code
  // 激活页签 id 与快照数组的实时引用：供异步执行回调判断结果归属（避免闭包陈旧值）
  const activeQueryTabIdRef = useRef<string>('qt-1');
  const queryTabsRef = useRef<QueryTabSnapshot[]>([]);
  useEffect(() => {
    activeQueryTabIdRef.current = activeQueryTabId;
    queryTabsRef.current = queryTabs;
  }, [activeQueryTabId, queryTabs]);
  // 兼容旧调用：setLoading 作用于当前激活页签；loading 表示激活页签是否执行中
  const setLoading = (on: boolean) => {
    setLoadingTabs((prev) => ({ ...prev, [activeQueryTabIdRef.current]: on }));
  };
  const loading = !!loadingTabs[activeQueryTabId];
  // @AI-End X1cH4 20261016 Claude Code

  // 把当前 8 个单实例状态写入当前页签快照
  const persistActiveSnapshot = (): QueryTabSnapshot => ({
    id: activeQueryTabId,
    title: queryTabs.find((t) => t.id === activeQueryTabId)?.title || `查询 ${queryTabs.length + 1}`,
    sql,
    queryResults,
    activeTab,
    selectedSqlText,
    searchTexts,
    filteredRecords,
    localPagination,
    selectedColumns,
    // @AI-Begin Z5kJ7 20261016 Claude Code
    connectionId: selectedConnectionId,
    autoCommit,
    hasUncommitted,
    current,
    size,
    // @AI-End Z5kJ7 20261016 Claude Code
    // @AI-Begin N1fX5 20261016 Claude Code
    sessionId: querySessionId,
    // @AI-End N1fX5 20261016 Claude Code
  });

  // 把目标快照恢复到 8 个单实例状态
  const restoreSnapshot = (snap: QueryTabSnapshot) => {
    restoringRef.current = true;
    setSql(snap.sql);
    setQueryResults(snap.queryResults);
    setActiveTab(snap.activeTab);
    setSelectedSqlText(snap.selectedSqlText);
    setSearchTexts(snap.searchTexts);
    setFilteredRecords(snap.filteredRecords);
    setLocalPagination(snap.localPagination);
    setSelectedColumns(snap.selectedColumns);
    // @AI-Begin B9nM2 20261016 Claude Code
    // 恢复页签自己的连接与事务显示态：选连接 effect 在恢复批次内跳过，故此处同步派生连接对象并同步顶栏事务条
    setSelectedConnectionId(snap.connectionId);
    setSelectedConnection(connections.find((c) => c.id === snap.connectionId));
    setAutoCommit(snap.autoCommit);
    setCurrent(snap.current);
    setSize(snap.size);
    updateTx({
      connectionId: snap.connectionId ?? null,
      connectionName: connections.find((c) => c.id === snap.connectionId)?.name,
      autoCommit: snap.autoCommit,
      hasUncommitted: snap.hasUncommitted,
    });
    // @AI-End B9nM2 20261016 Claude Code
    // @AI-Begin O2gY6 20261016 Claude Code
    // 恢复该页签的服务端会话 id，并对齐会话连接的提交模式（后端会话初始取连接配置值，可能与本页签不一致）
    setQuerySessionId(snap.sessionId);
    alignSessionAutoCommit(snap.connectionId, snap.sessionId, snap.autoCommit);
    // @AI-End O2gY6 20261016 Claude Code
    setActiveQueryTabId(snap.id);
  };

  // 清空当前页签为全新空页签（用于新增页签或关闭最后一个页签后）
  // @AI-Begin D4qP8 20261016 Claude Code
  const resetToEmptyTab = (
    newId: string,
    inherit: { connectionId?: number; autoCommit: boolean; size: number } | undefined,
    newSessionId: string
  ) => {
  // @AI-End D4qP8 20261016 Claude Code
    restoringRef.current = true;
    setSql('');
    setQueryResults([]);
    setActiveTab('0');
    setSelectedSqlText('');
    setSearchTexts({});
    setFilteredRecords({});
    setLocalPagination({});
    setSelectedColumns({});
    // @AI-Begin F7tR1 20261016 Claude Code
    // 新页签继承当前页签连接与提交模式（保持原有行为）；顶栏事务条同步为「该连接、无未提交」
    const nextConnectionId = inherit?.connectionId;
    const nextAutoCommit = inherit?.autoCommit ?? true;
    const nextSize = inherit?.size ?? 20;
    setSelectedConnectionId(nextConnectionId);
    setSelectedConnection(connections.find((c) => c.id === nextConnectionId));
    setAutoCommit(nextAutoCommit);
    setCurrent(1);
    setSize(nextSize);
    updateTx({
      connectionId: nextConnectionId ?? null,
      connectionName: connections.find((c) => c.id === nextConnectionId)?.name,
      autoCommit: nextAutoCommit,
      hasUncommitted: false,
    });
    // @AI-End F7tR1 20261016 Claude Code
    // @AI-Begin P3hZ7 20261016 Claude Code
    // 新页签使用自己的服务端会话 id（与 createEmptyTab 生成的快照保持一致），并对齐会话提交模式
    setQuerySessionId(newSessionId);
    alignSessionAutoCommit(nextConnectionId, newSessionId, nextAutoCommit);
    // @AI-End P3hZ7 20261016 Claude Code
    setActiveQueryTabId(newId);
  };

  // @AI-Begin Q4iA8 20261016 Claude Code
  // 对齐服务端会话的提交模式：后端会话连接初始 autoCommit 取连接配置值，
  // 页签与其不一致时（如继承了手动提交）静默补一次会话级设置，避免界面开关与服务端会话模式错位
  const alignSessionAutoCommit = (connectionId: number | undefined, sessionId: string, tabAutoCommit: boolean) => {
    if (connectionId == null) return;
    const cfgAutoCommit = connections.find((c) => c.id === connectionId)?.autoCommit ?? true;
    if (tabAutoCommit === cfgAutoCommit) return;
    api
      .post(`/query/${connectionId}/autocommit?autoCommit=${tabAutoCommit}&sessionId=${encodeURIComponent(sessionId)}`)
      .catch(() => {});
  };
  // @AI-End Q4iA8 20261016 Claude Code

  // 切换查询页签
  const switchTab = (targetId: string) => {
    // @AI-Begin H2wU6 20261016 Claude Code
    // 执行中允许切换：执行态按页签归属（loadingTabs），结果回写到发起页签，故不再用全局 loading 拦截
    // @AI-End H2wU6 20261016 Claude Code
    if (targetId === activeQueryTabId) return;
    const currentSnapshot = persistActiveSnapshot();
    const target = queryTabs.find((t) => t.id === targetId);
    if (!target) return;
    // @AI-Begin W3kL6 20261204 Claude Code
    // 切换页签清空所有选中行，避免选中态跨页签串用
    setSelectedRecordsByTab({});
    // @AI-End W3kL6 20261204 Claude Code
    setQueryTabs((prev) => prev.map((t) => (t.id === activeQueryTabId ? currentSnapshot : t)));
    restoreSnapshot(target);
  };

  // 新增查询页签
  const addTab = () => {
    const currentSnapshot = persistActiveSnapshot();
    const seq = queryTabSeqRef.current + 1;
    queryTabSeqRef.current = seq;
    const newId = `qt-${seq}`;
    // @AI-Begin J5yA9 20261016 Claude Code
    // 新页签继承当前页签的连接与提交模式（保持原有行为），但持有自己的服务端会话（物理连接隔离）
    const inherit = { connectionId: selectedConnectionId, autoCommit, size };
    const newTab = createEmptyTab(newId, seq, inherit);
    setQueryTabs((prev) => [
      ...prev.map((t) => (t.id === activeQueryTabId ? currentSnapshot : t)),
      newTab,
    ]);
    resetToEmptyTab(newId, inherit, newTab.sessionId);
    // @AI-End J5yA9 20261016 Claude Code
  };

  // 关闭查询页签
  const closeTab = (targetId: string) => {
    const remaining = queryTabs.filter((t) => t.id !== targetId);
    // @AI-Begin N8gK7 20261016 Claude Code
    // 关闭页签时清理其执行中标记（含最后一个页签分支）；若该页签有在途查询，结果回来时因快照不存在会被丢弃
    setLoadingTabs((prev) => {
      if (!(targetId in prev)) return prev;
      const next = { ...prev };
      delete next[targetId];
      return next;
    });
    // @AI-End N8gK7 20261016 Claude Code
    if (remaining.length === 0) {
      // 关闭最后一个页签时，重置为一个全新的空页签（继承当前连接与提交模式）
      const seq = queryTabSeqRef.current + 1;
      queryTabSeqRef.current = seq;
      const newId = `qt-${seq}`;
      // @AI-Begin L3eD4 20261016 Claude Code
      const inherit = { connectionId: selectedConnectionId, autoCommit, size };
      const newTab = createEmptyTab(newId, seq, inherit);
      setQueryTabs([newTab]);
      resetToEmptyTab(newId, inherit, newTab.sessionId);
      // @AI-End L3eD4 20261016 Claude Code
      return;
    }
    setQueryTabs(remaining);
    if (targetId === activeQueryTabId) {
      // 激活相邻页签：优先右侧，其次左侧
      const idx = queryTabs.findIndex((t) => t.id === targetId);
      const next = remaining[Math.min(idx, remaining.length - 1)];
      restoreSnapshot(next);
    }
  };

  // 处理页签新增/关闭（antd editable-card 的 onEdit 回调）
  const handleTabEdit = (
    targetKey: React.MouseEvent | React.KeyboardEvent | string,
    action: 'add' | 'remove'
  ) => {
    if (action === 'add') {
      addTab();
    } else {
      closeTab(String(targetKey));
    }
  };
  // @AI-End Qa1bC 20260813 Claude
  const sqlEditorRef = useRef<any>(null);
  const tableRef = useRef<HTMLDivElement>(null);
  const tableContainerRef = useRef<HTMLDivElement>(null);
  const [columnInfoModalVisible, setColumnInfoModalVisible] = useState(false);
  const [columnInfo, setColumnInfo] = useState<{ columnName: string; typeName?: string; columnSize?: number; remarks?: string; nullable?: number; columnDef?: string } | null>(null);
  const [columnInfoLoading, setColumnInfoLoading] = useState(false);
  
  // AI功能相关状态
  const [optimizationModalVisible, setOptimizationModalVisible] = useState(false);
  const [optimizationLoading, setOptimizationLoading] = useState(false);
  const [optimizationResult, setOptimizationResult] = useState<SQLOptimizationResponse | null>(null);
  const [analysisModalVisible, setAnalysisModalVisible] = useState(false);
  const [analysisLoading, setAnalysisLoading] = useState(false);
  const [analysisResult, setAnalysisResult] = useState<QueryAnalysisResponse | null>(null);
  const [optimizationError, setOptimizationError] = useState<string | null>(null);
  const [analysisError, setAnalysisError] = useState<string | null>(null);
  const [lastOptimizationRequest, setLastOptimizationRequest] = useState<SQLOptimizationRequest | null>(null);
  const [lastAnalysisPayload, setLastAnalysisPayload] = useState<QueryAnalysisRequest | null>(null);
  const [generationModalVisible, setGenerationModalVisible] = useState(false);
  const [generationLoading, setGenerationLoading] = useState(false);
  const [generationResult, setGenerationResult] = useState<SQLGenerationResponseData | null>(null);
  const [generationError, setGenerationError] = useState<string | null>(null);
  const [errorFixModalVisible, setErrorFixModalVisible] = useState(false);
  const [errorFixLoading, setErrorFixLoading] = useState(false);
  const [errorFixResult, setErrorFixResult] = useState<SQLErrorFixResponse | null>(null);
  const [errorFixError, setErrorFixError] = useState<string | null>(null);
  const [errorFixPayload, setErrorFixPayload] = useState<SQLErrorFixRequest | null>(null);
  // @AI-Begin Yd8Nw 20260626 Claude
  const [snippets, setSnippets] = useState<Array<{ id: number; name: string; content: string }>>([]);
  // @AI-End Yd8Nw 20260626 Claude
  // @AI-Begin Xp6cS 20260814 Claude
  // 执行计划弹窗相关状态：计划树、加载、AI 解读
  const [explainModalVisible, setExplainModalVisible] = useState(false);
  const [explainLoading, setExplainLoading] = useState(false);
  const [explainTree, setExplainTree] = useState<ExplainTree | undefined>();
  const [explainSql, setExplainSql] = useState<string>('');
  const [explainAnalysis, setExplainAnalysis] = useState<string>('');
  const [explainAnalyzing, setExplainAnalyzing] = useState(false);
  // @AI-End Xp6cS 20260814 Claude
  // @AI-Begin Qe2dF 20261015 Claude Code
  // 悬浮助手桥接：只取唤起方法，SQL 操作由 agent 在后端经工具完成
  const { openAssistant } = useFloatingAssistant();
  // @AI-End Qe2dF 20261015 Claude Code
  
  const { Text } = Typography;
  const { Panel } = Collapse;

  useEffect(() => {
    loadConnections();
    // @AI-Begin Qb6Jm 20260626 Claude
    loadSnippets();
    // @AI-End Qb6Jm 20260626 Claude
  }, []);

  // @AI-Begin Lv1Ce 20260626 Claude
  const loadSnippets = async () => {
    try {
      const res = await api.get('/sql-snippets');
      setSnippets(res.data || []);
    } catch (_) {}
  };
  // @AI-End Lv1Ce 20260626 Claude

  const loadConnections = async () => {
    try {
      const result = await api.get('/connection');
      // @AI-Begin x2H8p 20260512 @@Qoder
      // 排除 Redis / Kafka（非 JDBC SQL 数据源）
      const filteredConnections = (result.data || []).filter(
        (conn: ConnectionConfig) => conn.databaseType !== 'redis' && conn.databaseType !== 'kafka'
      );
      // @AI-End x2H8p 20260512 @@Qoder
      setConnections(filteredConnections);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  // 当查询结果变化时，如果之前有选中的列，保持选中状态
  useEffect(() => {
    // @AI-Begin Qd2eF 20260813 Claude
    if (restoringRef.current) return; // 恢复页签快照时跳过，避免覆盖恢复的列选择
    // @AI-End Qd2eF 20260813 Claude
    queryResults.forEach((item, index) => {
      const tabKey = String(index);
      if (item.result?.records?.[0]) {
        const allKeys = Object.keys(item.result.records[0]);
        const currentSelected = selectedColumns[tabKey] || [];
        // 过滤掉不存在的列
        const validColumns = currentSelected.filter(col => allKeys.includes(col));
        if (validColumns.length !== currentSelected.length) {
          setSelectedColumns(prev => ({ ...prev, [tabKey]: validColumns }));
        }
      }
    });
  }, [queryResults]);

  useEffect(() => {
    // @AI-Begin Q1jN2 20261016 Claude Code
    // 页签快照恢复批次内跳过：恢复函数已同步连接对象与事务显示态，避免重拉 /connection 并覆盖恢复的未提交标记
    if (restoringRef.current) return;
    // @AI-End Q1jN2 20261016 Claude Code
    if (selectedConnectionId) {
      loadConnectionInfo();
      // 查找选中的连接信息
      const conn = connections.find(c => c.id === selectedConnectionId);
      setSelectedConnection(conn);
      // 如果是 Redis 连接，重置数据库索引为 0
      if (conn?.databaseType === 'redis') {
        setRedisDatabase(0);
      }
    } else {
      setSelectedConnection(undefined);
    }
  }, [selectedConnectionId, connections]);

  // 检测 SQL 语句类型
  const detectSqlType = (sql: string): string => {
    if (!sql || !sql.trim()) {
      return 'UNKNOWN';
    }
    const trimmedSql = sql.trim();
    
    // 检查是否是文件引用格式（更严格的检测）
    // 1. 以@开头
    // 2. 整个字符串是文件路径格式（以.sql结尾，且不包含SQL关键字）
    // 3. 格式为：filename.sql(数字) 或 filename.sql (数字)
    if (trimmedSql.startsWith('@')) {
      return 'FILE_REFERENCE';
    }
    
    // 检查是否只包含文件路径格式（不包含SQL关键字）
    // 先检查是否看起来像文件路径：包含.sql且不包含SQL关键字
    const upperSql = trimmedSql.toUpperCase();
    const sqlKeywords = ['SELECT', 'INSERT', 'UPDATE', 'DELETE', 'CREATE', 'DROP', 
                        'ALTER', 'TRUNCATE', 'FROM', 'WHERE', 'JOIN', 'INNER', 
                        'LEFT', 'RIGHT', 'ON', 'AND', 'OR', 'GROUP', 'ORDER', 'HAVING'];
    const hasSqlKeyword = sqlKeywords.some(keyword => upperSql.includes(keyword));
    
    // 如果包含.sql但没有任何SQL关键字，且格式匹配文件路径，则认为是文件引用
    if (!hasSqlKeyword && trimmedSql.match(/^[^;]*\.sql(\s*\([\d-]+\))?\s*$/i)) {
      return 'FILE_REFERENCE';
    }
    
    // 移除可能的注释和空白，获取第一个单词
    const firstWord = upperSql.split(/\s+/)[0];
    
    // @AI-Begin T9kP6 20260715 Claude
    // 支持 WITH ... SELECT ... 的 CTE 查询语句
    if (firstWord === 'SELECT' || firstWord === 'WITH') {
      return 'SELECT';
    // @AI-End T9kP6 20260715 Claude
    } else if (firstWord === 'INSERT') {
      return 'INSERT';
    } else if (firstWord === 'UPDATE') {
      return 'UPDATE';
    } else if (firstWord === 'DELETE') {
      return 'DELETE';
    } else if (firstWord === 'CREATE') {
      return 'CREATE';
    } else if (firstWord === 'DROP') {
      return 'DROP';
    } else if (firstWord === 'ALTER') {
      return 'ALTER';
    } else if (firstWord === 'TRUNCATE') {
      return 'TRUNCATE';
    } else if (firstWord.startsWith('DECLARE') || firstWord.startsWith('BEGIN')) {
      return 'PLSQL';
    } else {
      return 'OTHER';
    }
  };

  // 检查 SQL 是否为 SELECT 查询
  const isSelectQuery = (sql: string): boolean => {
    return detectSqlType(sql) === 'SELECT';
  };

  // 解析SQL语句，支持分号分隔的多个SQL，正确处理PL/SQL块
  const parseSqlStatements = (sqlText: string): string[] => {
    if (!sqlText.trim()) return [];

    // @AI-Begin X9kL2 20260706 Claude
    // 有选中文本时使用选中文本，没有时使用全文；统一走分号拆分逻辑
    const hasSelection = selectedSqlText && selectedSqlText.trim();
    const sourceText = hasSelection ? selectedSqlText.trim() : sqlText.trim();
    // @AI-End X9kL2 20260706 Claude

    // 智能解析SQL语句，需要识别多个独立的PL/SQL块，每个块以 / 结尾
    const statements: string[] = [];
    const trimmedSql = sourceText;
    
    // 状态变量
    let inSingleQuote = false;
    let inDoubleQuote = false;
    let inLineComment = false;
    let inBlockComment = false;
    let inPlSqlBlock = false;
    let blockDepth = 0; // PL/SQL块嵌套深度
    let currentStatement = '';
    
    for (let i = 0; i < trimmedSql.length; i++) {
      const c = trimmedSql[i];
      const nextChar = i < trimmedSql.length - 1 ? trimmedSql[i + 1] : '\0';
      const prevChar = i > 0 ? trimmedSql[i - 1] : '\0';
      
      // 处理单行注释
      if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c === '-' && nextChar === '-') {
        inLineComment = true;
        i++; // 跳过第二个 '-'
        continue;
      }
      
      if (inLineComment) {
        if (c === '\n') {
          inLineComment = false;
          currentStatement += c; // 保留换行符
        }
        continue;
      }
      
      // 处理块注释
      if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c === '/' && nextChar === '*') {
        inBlockComment = true;
        i++; // 跳过 '*'
        continue;
      }
      
      if (inBlockComment) {
        if (c === '*' && nextChar === '/') {
          inBlockComment = false;
          i++; // 跳过 '/'
        }
        continue;
      }
      
      // 处理单引号字符串
      if (!inDoubleQuote && c === "'") {
        if (inSingleQuote && nextChar === "'") {
          // 转义的单引号
          currentStatement += c + nextChar;
          i++;
          continue;
        }
        inSingleQuote = !inSingleQuote;
        currentStatement += c;
        continue;
      }
      
      // 处理双引号字符串
      if (!inSingleQuote && c === '"') {
        inDoubleQuote = !inDoubleQuote;
        currentStatement += c;
        continue;
      }
      
      // 在字符串中，直接添加字符
      if (inSingleQuote || inDoubleQuote) {
        currentStatement += c;
        continue;
      }
      
      // 检测PL/SQL块关键字（只在非注释、非字符串状态下）
      if (!inLineComment && !inBlockComment) {
        const remaining = trimmedSql.substring(i);
        const upperRemaining = remaining.toUpperCase();
        
        // 检测DECLARE
        if (upperRemaining.startsWith('DECLARE') && 
            (remaining.length === 7 || !/[A-Z0-9_]/.test(remaining[7]))) {
          if (!inPlSqlBlock) {
            inPlSqlBlock = true;
            blockDepth = 0;
          }
        }
        // 检测BEGIN
        else if (upperRemaining.startsWith('BEGIN') && 
                 (remaining.length === 5 || !/[A-Z0-9_]/.test(remaining[5]))) {
          if (!inPlSqlBlock) {
            inPlSqlBlock = true;
            blockDepth = 1;
          } else {
            blockDepth++;
          }
        }
        // 检测END
        else if (inPlSqlBlock && upperRemaining.startsWith('END') &&
                 (remaining.length === 3 || !/[A-Z0-9_]/.test(remaining[3]))) {
          // 检查是否是END IF, END LOOP等嵌套结构
          if (upperRemaining.startsWith('END IF') || 
              upperRemaining.startsWith('END LOOP') || 
              upperRemaining.startsWith('END CASE') || 
              upperRemaining.startsWith('END WHILE') ||
              upperRemaining.startsWith('END FOR')) {
            if (blockDepth > 0) {
              blockDepth--;
            }
          } else {
            // 最外层的END
            if (blockDepth > 0) {
              blockDepth--;
            }
          }
        }
      }
      
      // 添加字符到当前语句
      currentStatement += c;
      
      // 检查语句结束
      let isStatementEnd = false;
      
      // Oracle的 / 分隔符（单独一行，前后可能有空白）
      // 对于PL/SQL块，/ 表示块结束
      if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote &&
          c === '/' && (i === 0 || prevChar === '\n' || /\s/.test(prevChar))) {
        // 检查后面是否是换行或文件结束
        let j = i + 1;
        let foundNewline = false;
        while (j < trimmedSql.length && /\s/.test(trimmedSql[j])) {
          if (trimmedSql[j] === '\n') {
            foundNewline = true;
            break;
          }
          j++;
        }
        // 如果 / 后面是换行或文件结束，且当前在PL/SQL块中
        if ((foundNewline || j >= trimmedSql.length) && inPlSqlBlock && blockDepth === 0) {
          isStatementEnd = true;
        }
      }
      
      // 分号结束（但不在PL/SQL块中）
      if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote &&
          c === ';' && !inPlSqlBlock) {
        isStatementEnd = true;
      }
      
      // 文件结束
      if (i === trimmedSql.length - 1) {
        isStatementEnd = true;
      }
      
      if (isStatementEnd) {
        const stmt = currentStatement.trim();
        if (stmt.length > 0) {
          statements.push(stmt);
        }
        currentStatement = '';
        inPlSqlBlock = false;
        blockDepth = 0;
      }
    }
    
    // 处理最后一个未完成的语句
    const lastStmt = currentStatement.trim();
    if (lastStmt.length > 0) {
      statements.push(lastStmt);
    }
    
    return statements.length > 0 ? statements : [trimmedSql];
  };

  // @AI-Begin T5sL8 20261016 Claude Code
  // 当前选中连接 id 的实时引用：loadConnectionInfo 响应到达时校验是否已切走，丢弃过期结果
  const selectedConnectionIdRef = useRef<number | undefined>(selectedConnectionId);
  useEffect(() => {
    selectedConnectionIdRef.current = selectedConnectionId;
  }, [selectedConnectionId]);
  // @AI-End T5sL8 20261016 Claude Code

  const loadConnectionInfo = async () => {
    if (!selectedConnectionId) return;
    // @AI-Begin U6tM9 20261016 Claude Code
    // 记录发起时的连接 id 与页签 id：多页签下切换频繁，响应到达时若已切走则丢弃，避免覆盖新页签的连接与事务显示态
    const requestConnId = selectedConnectionId;
    const requestTabId = activeQueryTabIdRef.current;
    // @AI-End U6tM9 20261016 Claude Code
    try {
      const result = await api.get(`/connection/${requestConnId}`);
      // @AI-Begin V7uN1 20261016 Claude Code
      // 两个页签持有同一连接时，仅比对连接 id 会误放行另一页签的迟到响应，需同时校验页签归属
      if (selectedConnectionIdRef.current !== requestConnId || activeQueryTabIdRef.current !== requestTabId) return;
      // @AI-End V7uN1 20261016 Claude Code
      setAutoCommit(result.data?.autoCommit ?? true);
      // @AI-Begin Qx7Ev 20260625 Claude
      updateTx({ connectionId: requestConnId, connectionName: result.data?.name, autoCommit: result.data?.autoCommit ?? true, hasUncommitted: false });
      // @AI-End Qx7Ev 20260625 Claude
    } catch (error: any) {
      message.error('加载连接信息失败: ' + error.message);
    }
  };

  // 从SQL语句中解析表名（保留schema前缀）
  // 返回所有FROM子句中的表名（处理JOIN情况）
  const extractTableNames = (sql: string): string[] => {
    if (!sql) return [];

    const trimmedSql = sql.trim();
    const upperSql = trimmedSql.toUpperCase();

    // 处理SELECT语句
    if (upperSql.startsWith('SELECT')) {
      const tables: string[] = [];

      // 查找所有FROM位置（处理多个子查询和JOIN）
      let searchPos = 0;
      const fromPattern = /FROM\s+/gi;

      while (true) {
        const match = fromPattern.exec(upperSql);
        if (!match) break;

        // 提取FROM后面的内容
        let fromStart = match.index + match[0].length;
        // 找到下一个关键字或子查询结束位置
        let fromEnd = findClauseEnd(upperSql, fromStart);
        let fromPart = trimmedSql.substring(fromStart, fromEnd).trim();

        // 移除子查询包围（括号内的内容）
        while (fromPart.startsWith('(') && fromPart.endsWith(')')) {
          fromPart = fromPart.substring(1, fromPart.length - 1).trim();
        }

        // 提取第一个表名（到第一个JOIN、逗号或子句前）
        const tableName = extractFirstTable(fromPart);
        if (tableName) {
          tables.push(tableName);
        }

        searchPos = fromEnd;
      }

      // 查找所有JOIN（LEFT JOIN, RIGHT JOIN, INNER JOIN等）
      const joinPatterns = [
        /LEFT\s+JOIN\s+/gi,
        /RIGHT\s+JOIN\s+/gi,
        /INNER\s+JOIN\s+/gi,
        /FULL\s+JOIN\s+/gi,
        /CROSS\s+JOIN\s+/gi,
        /JOIN\s+/gi,
      ];

      for (const pattern of joinPatterns) {
        pattern.lastIndex = 0; // 重置
        while (true) {
          const match = pattern.exec(upperSql);
          if (!match) break;

          const joinStart = match.index + match[0].length;
          const joinEnd = findClauseEnd(upperSql, joinStart);
          let joinPart = trimmedSql.substring(joinStart, joinEnd).trim();

          // 移除子查询包围
          while (joinPart.startsWith('(') && joinPart.endsWith(')')) {
            joinPart = joinPart.substring(1, joinPart.length - 1).trim();
          }

          const tableName = extractFirstTable(joinPart);
          if (tableName && !tables.includes(tableName)) {
            tables.push(tableName);
          }
        }
      }

      return tables;
    }

    // 处理UPDATE语句
    if (upperSql.startsWith('UPDATE')) {
      const updateIndex = upperSql.indexOf('UPDATE ');
      if (updateIndex === -1) return [];

      let tablePart = trimmedSql.substring(updateIndex + 7).trim();

      // 移除SET子句
      const setIndex = tablePart.toUpperCase().indexOf(' SET ');
      if (setIndex !== -1) {
        tablePart = tablePart.substring(0, setIndex).trim();
      }

      // 移除可能的别名
      const spaceIndex = tablePart.indexOf(' ');
      if (spaceIndex !== -1) {
        tablePart = tablePart.substring(0, spaceIndex);
      }

      // 移除可能的引号
      tablePart = tablePart.replace(/^["'`]|["'`]$/g, '');

      return tablePart ? [tablePart] : [];
    }

    return [];
  };

  // 查找SQL子句结束位置（WHERE、GROUP BY、ORDER BY、LIMIT等之前）
  const findClauseEnd = (upperSql: string, startPos: number): number => {
    const keywords = ['WHERE', 'GROUP BY', 'ORDER BY', 'HAVING', 'LIMIT', 'OFFSET', 'INNER JOIN',
      'LEFT JOIN', 'RIGHT JOIN', 'FULL JOIN', 'CROSS JOIN', 'JOIN', 'UNION', ';', ')'];

    let earliest = upperSql.length;

    for (const kw of keywords) {
      const idx = upperSql.indexOf(kw, startPos);
      if (idx !== -1 && idx < earliest) {
        earliest = idx;
      }
    }

    return earliest;
  };

  // 从表片段中提取第一个表名（到第一个空格、逗号、ON或括号前）
  const extractFirstTable = (tableFragment: string): string => {
    // 移除可能的前导括号
    let part = tableFragment.trim();

    // 找到第一个分隔符
    const separators = [' ', ',', '\n', '\t', ' ON ', ' on ', 'AS ', ' as '];
    let minIdx = part.length;

    for (const sep of separators) {
      const idx = part.indexOf(sep);
      if (idx !== -1 && idx < minIdx) {
        minIdx = idx;
      }
    }

    if (minIdx < part.length) {
      part = part.substring(0, minIdx);
    }

    // 移除引号
    part = part.replace(/^["'`]|["'`]$/g, '');

    return part.trim();
  };

  // 兼容旧函数（返回第一个表名）
  const extractTableName = (sql: string): string | null => {
    const tables = extractTableNames(sql);
    return tables.length > 0 ? tables[0] : null;
  };

  const fetchTablePrimaryKeys = async (connectionId: number, tableName: string): Promise<string[]> => {
    const tableParts = tableName.split('.');
    const schema = tableParts.length > 1 ? tableParts[0] : undefined;
    const actualTableName = tableParts.length > 1 ? tableParts[1] : tableParts[0];

    const params: Record<string, string> = { tableName: actualTableName };
    if (schema) {
      params.schema = schema;
    }

    try {
      const structureResult = await api.get(`/object/${connectionId}/table-structure`, { params });
      return structureResult.data?.primaryKeys || [];
    } catch (error) {
      console.warn('获取主键信息失败', error);
      return [];
    }
  };

  const findRecordKey = (columnName: string, recordKeys: string[]): string | undefined =>
    recordKeys.find((key) => key.toLowerCase() === columnName.toLowerCase());

  // @AI-Begin J5nQ3 20261204 Claude Code
  // 大小写不敏感地从结果行读取 ROWID；缺失或空值返回 undefined
  const getRowidValue = (record: Record<string, any>): string | undefined => {
    const key = Object.keys(record).find((k) => isRowidColumn(k));
    const value = key ? record[key] : undefined;
    if (value === undefined || value === null) {
      return undefined;
    }
    const text = String(value).trim();
    return text === '' ? undefined : text;
  };
  // @AI-End J5nQ3 20261204 Claude Code

  const executeQuery = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }

    // 解析SQL语句
    const sqlStatements = parseSqlStatements(sql);
    if (sqlStatements.length === 0) {
      message.warning('没有可执行的SQL语句');
      return;
    }

    // 检查是否有文件引用格式
    const fileReferences: string[] = [];
    sqlStatements.forEach((stmt, index) => {
      const sqlType = detectSqlType(stmt);
      if (sqlType === 'FILE_REFERENCE') {
        fileReferences.push(`第 ${index + 1} 条: ${stmt}`);
      }
    });

    if (fileReferences.length > 0) {
      message.error(
        `检测到文件引用格式，请输入实际的SQL语句：\n${fileReferences.join('\n')}\n如需执行SQL文件，请使用"批量执行SQL脚本"功能。`
      );
      return;
    }

    // 验证所有 SQL 语句都是 SELECT 查询
    const nonSelectStatements: string[] = [];
    sqlStatements.forEach((stmt, index) => {
      if (!isSelectQuery(stmt)) {
        const sqlType = detectSqlType(stmt);
        nonSelectStatements.push(`第 ${index + 1} 条: ${sqlType} 语句`);
      }
    });

    if (nonSelectStatements.length > 0) {
      message.error(
        `"执行查询"按钮只能执行 SELECT 查询，检测到以下非查询语句：\n${nonSelectStatements.join('\n')}\n请使用"执行更新"按钮执行这些语句。`
      );
      return;
    }

    const auditPassed = await ensureAuditPassed(sqlStatements);
    if (!auditPassed) {
      return;
    }

    setLoading(true);
    const results: Array<{ sql: string; result: QueryResult | null; error?: string }> = [];
    
    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行查询 ${i + 1}/${sqlStatements.length}`);
          
          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
            current: 1,  // 每次重新查询都从第一页开始
            size,
          };
          
          // 如果是 Redis 连接，添加数据库索引
          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }
          
          // SQL 查询可能执行较久，这里将 Axios 超时设置为 0（永不超时），
          // 具体的超时控制由后端 JDBC / 达梦数据库自身负责。
          const result = await api.post('/query/execute', requestData, { timeout: 0 });
          results.push({
            sql: sqlStatement,
            result: result.data,
          });
          
          // 初始化该结果的状态
          const tabKey = String(i);
          setSearchTexts(prev => ({ ...prev, [tabKey]: '' }));
          setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
          setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: size } }));
          setSelectedColumns(prev => ({ ...prev, [tabKey]: [] }));
        } catch (error: any) {
          results.push({
            sql: sqlStatement,
            result: null,
            error: error.message,
          });
        }
      }
      
      setQueryResults(results);
      if (results.length > 0) {
        setActiveTab('0');
      }
      
      // 显示执行结果摘要
      const successCount = results.filter(r => r.result !== null).length;
      const failCount = results.filter(r => r.error).length;
      if (failCount === 0) {
        message.success(`所有查询执行成功 (${successCount}/${sqlStatements.length})`);
      } else {
        message.warning(`执行完成: 成功 ${successCount} 个, 失败 ${failCount} 个`);
      }
    } catch (error: any) {
      message.error('执行查询失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };


  const executeUpdate = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }

    // 解析SQL语句
    const sqlStatements = parseSqlStatements(sql);
    if (sqlStatements.length === 0) {
      message.warning('没有可执行的SQL语句');
      return;
    }

    // 检查是否有文件引用格式
    const fileReferences: string[] = [];
    sqlStatements.forEach((stmt, index) => {
      const sqlType = detectSqlType(stmt);
      if (sqlType === 'FILE_REFERENCE') {
        fileReferences.push(`第 ${index + 1} 条: ${stmt}`);
      }
    });

    if (fileReferences.length > 0) {
      message.error(
        `检测到文件引用格式，请输入实际的SQL语句：\n${fileReferences.join('\n')}\n如需执行SQL文件，请使用"批量执行SQL脚本"功能。`
      );
      return;
    }

    const auditPassed = await ensureAuditPassed(sqlStatements);
    if (!auditPassed) {
      return;
    }

    // @AI-Begin Qp4Ev 20260625 Claude
    // 危险操作前置预检：只读连接直接拦截，命中危险规则需二次确认
    const dangerConfirmed = await ensureDangerConfirmed(sqlStatements);
    if (!dangerConfirmed) {
      return;
    }
    // @AI-End Qp4Ev 20260625 Claude

    setLoading(true);
    const results: Array<{ sql: string; result: QueryResult | null; error?: string }> = [];
    let totalAffectedRows = 0;
    let hasErrors = false;

    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行更新 ${i + 1}/${sqlStatements.length}`);

          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
          };

          // 如果是 Redis 连接，添加数据库索引
          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }

          // @AI-Begin Qr5Ev 20260625 Claude
          // 已通过前置预检（含二次确认），回带确认标记放行后端 guard
          requestData.confirmed = true;
          // @AI-End Qr5Ev 20260625 Claude

          // 执行更新同样可能是长事务，这里禁用前端超时，让后端决定超时策略。
          const result = await api.post('/query/update', requestData, { timeout: 0 });
          const affectedRows = result.data || 0;
          totalAffectedRows += affectedRows;

          // 构建成功结果，显示影响行数
          const resultData: QueryResult = {
            records: [{
              '__type': 'UPDATE_RESULT',
              '__affectedRows': affectedRows,
              '__message': `SQL执行成功，影响行数: ${affectedRows}`,
              '__sqlType': detectSqlType(sqlStatement),
            }],
            total: 1,
            current: 1,
            size: 1,
          };
          results.push({
            sql: sqlStatement,
            result: resultData,
          });
        } catch (error: any) {
          hasErrors = true;
          results.push({
            sql: sqlStatement,
            result: null,
            error: error.message,
          });
        }
      }

      // 设置查询结果（用于在结果框中显示）
      setQueryResults(results);
      if (results.length > 0) {
        setActiveTab('0');
      }

      // 显示执行结果摘要
      const successCount = results.filter(r => r.result !== null).length;
      const failCount = results.filter(r => r.error).length;
      // @AI-Begin Qx6Ev 20260625 Claude
      // 手动提交模式下成功写入即标记存在未提交事务
      if (!autoCommit && successCount > 0) {
        updateTx({ connectionId: selectedConnectionId, connectionName: selectedConnection?.name, autoCommit, hasUncommitted: true });
      }
      // @AI-End Qx6Ev 20260625 Claude
      if (failCount === 0) {
        message.success(`所有更新执行成功，总影响行数: ${totalAffectedRows}`);
      } else {
        message.warning(`执行完成: 成功 ${successCount} 个, 失败 ${failCount} 个`);
      }
    } catch (error: any) {
      message.error('执行更新失败: ' + error.message);
      // 即使有异常也尝试显示结果
      if (results.length > 0) {
        setQueryResults(results);
        setActiveTab('0');
      }
    } finally {
      setLoading(false);
    }
  };

  // @AI-Begin K3mP9 20260706 Claude
  const handleExecute = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }

    const sqlStatements = parseSqlStatements(sql);
    if (sqlStatements.length === 0) {
      message.warning('没有可执行的SQL语句');
      return;
    }

    const fileReferences: string[] = [];
    sqlStatements.forEach((stmt, index) => {
      const sqlType = detectSqlType(stmt);
      if (sqlType === 'FILE_REFERENCE') {
        fileReferences.push(`第 ${index + 1} 条: ${stmt}`);
      }
    });

    if (fileReferences.length > 0) {
      message.error(
        `检测到文件引用格式，请输入实际的SQL语句：\n${fileReferences.join('\n')}\n如需执行SQL文件，请使用"批量执行SQL脚本"功能。`
      );
      return;
    }

    const allSelect = sqlStatements.every((stmt) => isSelectQuery(stmt));

    if (!allSelect && !canExecuteUpdate) {
      const nonSelectList = sqlStatements
        .map((stmt, i) => ({ stmt, i }))
        .filter(({ stmt }) => !isSelectQuery(stmt))
        .map(({ stmt, i }) => `第 ${i + 1} 条: ${detectSqlType(stmt)} 语句`);
      message.error(
        `当前用户无更新权限，以下语句需要 EXECUTE 角色：\n${nonSelectList.join('\n')}`
      );
      return;
    }

    const auditPassed = await ensureAuditPassed(sqlStatements);
    if (!auditPassed) {
      return;
    }

    if (!allSelect) {
      const dangerConfirmed = await ensureDangerConfirmed(sqlStatements);
      if (!dangerConfirmed) {
        return;
      }
    }

    // @AI-Begin Z2aB4 20261016 Claude Code
    // 归属固定在点击执行时的页签：审计/危险预检 await 期间用户可能已切走，不能到执行体里再取当前页签
    const ownerTabId = activeQueryTabIdRef.current;
    if (allSelect) {
      await doExecuteQuery(sqlStatements, ownerTabId);
    } else {
      await doExecuteUpdate(sqlStatements, ownerTabId);
    }
    // @AI-End Z2aB4 20261016 Claude Code
  };
  // @AI-End K3mP9 20260706 Claude

  // @AI-Begin S6lP5 20261016 Claude Code
  // 执行结果按页签归属回写：发起页签在前台走实时状态，在后台则合并进其快照（已关闭则丢弃）
  const applyExecutionOutcome = (
    ownerTabId: string,
    results: Array<{ sql: string; result: QueryResult | null; error?: string }>,
    derived: {
      searchTexts: Record<string, string>;
      filteredRecords: Record<string, Record<string, any>[]>;
      localPagination: Record<string, { current: number; pageSize: number }>;
      selectedColumns: Record<string, string[]>;
    }
  ) => {
    if (activeQueryTabIdRef.current === ownerTabId) {
      setQueryResults(results);
      if (results.length > 0) setActiveTab('0');
      setSearchTexts((prev) => ({ ...prev, ...derived.searchTexts }));
      setFilteredRecords((prev) => ({ ...prev, ...derived.filteredRecords }));
      setLocalPagination((prev) => ({ ...prev, ...derived.localPagination }));
      setSelectedColumns((prev) => ({ ...prev, ...derived.selectedColumns }));
      return;
    }
    const ownerExists = queryTabsRef.current.some((t) => t.id === ownerTabId);
    if (!ownerExists) return;
    setQueryTabs((prev) =>
      prev.map((t) =>
        t.id === ownerTabId
          ? {
              ...t,
              queryResults: results,
              activeTab: results.length > 0 ? '0' : t.activeTab,
              searchTexts: { ...t.searchTexts, ...derived.searchTexts },
              filteredRecords: { ...t.filteredRecords, ...derived.filteredRecords },
              localPagination: { ...t.localPagination, ...derived.localPagination },
              selectedColumns: { ...t.selectedColumns, ...derived.selectedColumns },
            }
          : t
      )
    );
  };

  // 标记发起页签存在未提交更改：页签在前台更新顶栏事务条，在后台只写入其快照
  const markOwnerUncommitted = (
    ownerTabId: string,
    info: { connectionId?: number; connectionName?: string; autoCommit: boolean }
  ) => {
    if (activeQueryTabIdRef.current === ownerTabId) {
      updateTx({
        connectionId: info.connectionId,
        connectionName: info.connectionName,
        autoCommit: info.autoCommit,
        hasUncommitted: true,
      });
      return;
    }
    setQueryTabs((prev) =>
      prev.map((t) => (t.id === ownerTabId ? { ...t, hasUncommitted: true } : t))
    );
  };
  // @AI-End S6lP5 20261016 Claude Code

  // @AI-Begin K4nQ8 20260706 Claude
  // @AI-Begin C6dE8 20261016 Claude Code
  // ownerTabId 由 handleExecute 在点击时捕获传入；派生状态先累积到局部 map，完成时按页签归属一次性回写
  const doExecuteQuery = async (sqlStatements: string[], ownerTabId: string) => {
    // @AI-Begin M2yS7 20261204 Claude Code
    // 重新查询后原选中行已不可信，清空该页签选中
    clearSelectedRecords(ownerTabId);
    // @AI-End M2yS7 20261204 Claude Code
    setLoadingTabs((prev) => ({ ...prev, [ownerTabId]: true }));
    const results: Array<{ sql: string; result: QueryResult | null; error?: string }> = [];
    const derived = {
      searchTexts: {} as Record<string, string>,
      filteredRecords: {} as Record<string, Record<string, any>[]>,
      localPagination: {} as Record<string, { current: number; pageSize: number }>,
      selectedColumns: {} as Record<string, string[]>,
    };
    // @AI-End C6dE8 20261016 Claude Code

    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行查询 ${i + 1}/${sqlStatements.length}`);

          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
            current: 1,
            size,
            // @AI-Begin R5jB9 20261016 Claude Code
            // 携带当前页签的服务端会话 id：同连接不同页签各持物理连接，事务互不干扰
            sessionId: querySessionId,
            // @AI-End R5jB9 20261016 Claude Code
          };

          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }

          const result = await api.post('/query/execute', requestData, { timeout: 0 });
          results.push({
            sql: sqlStatement,
            result: result.data,
          });

          // @AI-Begin W4rT3 20261016 Claude Code
          const tabKey = String(i);
          derived.searchTexts[tabKey] = '';
          derived.filteredRecords[tabKey] = result.data?.records || [];
          derived.localPagination[tabKey] = { current: 1, pageSize: size };
          derived.selectedColumns[tabKey] = [];
          // @AI-End W4rT3 20261016 Claude Code
        } catch (error: any) {
          results.push({
            sql: sqlStatement,
            result: null,
            error: error.message,
          });
        }
      }

      // @AI-Begin Y6uV1 20261016 Claude Code
      applyExecutionOutcome(ownerTabId, results, derived);
      // @AI-End Y6uV1 20261016 Claude Code

      const successCount = results.filter(r => r.result !== null).length;
      const failCount = results.filter(r => r.error).length;
      if (failCount === 0) {
        message.success(`所有查询执行成功 (${successCount}/${sqlStatements.length})`);
      } else {
        message.warning(`执行完成: 成功 ${successCount} 个, 失败 ${failCount} 个`);
      }
    } catch (error: any) {
      message.error('执行查询失败: ' + error.message);
    } finally {
      // @AI-Begin A2xC5 20261016 Claude Code
      setLoadingTabs((prev) => ({ ...prev, [ownerTabId]: false }));
      // @AI-End A2xC5 20261016 Claude Code
    }
  };
  // @AI-End K4nQ8 20260706 Claude

  // @AI-Begin L5pR9 20260706 Claude
  // @AI-Begin C3zD6 20261016 Claude Code
  // ownerTabId 由 handleExecute 在点击时捕获传入；提交模式取发起时的值，完成时结果按页签归属回写
  const doExecuteUpdate = async (sqlStatements: string[], ownerTabId: string) => {
    const ownerAutoCommit = autoCommit;
    setLoadingTabs((prev) => ({ ...prev, [ownerTabId]: true }));
    // @AI-End C3zD6 20261016 Claude Code
    const results: Array<{ sql: string; result: QueryResult | null; error?: string }> = [];
    let totalAffectedRows = 0;

    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行更新 ${i + 1}/${sqlStatements.length}`);

          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
            confirmed: true,
            // @AI-Begin S6kC0 20261016 Claude Code
            sessionId: querySessionId,
            // @AI-End S6kC0 20261016 Claude Code
          };

          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }

          const result = await api.post('/query/update', requestData, { timeout: 0 });
          const affectedRows = result.data || 0;
          totalAffectedRows += affectedRows;

          const resultData: QueryResult = {
            records: [{
              '__type': 'UPDATE_RESULT',
              '__affectedRows': affectedRows,
              '__message': `SQL执行成功，影响行数: ${affectedRows}`,
              '__sqlType': detectSqlType(sqlStatement),
            }],
            total: 1,
            current: 1,
            size: 1,
          };
          results.push({
            sql: sqlStatement,
            result: resultData,
          });
        } catch (error: any) {
          results.push({
            sql: sqlStatement,
            result: null,
            error: error.message,
          });
        }
      }

      // @AI-Begin E5bE7 20261016 Claude Code
      // 更新语句无筛选/分页等派生状态，传空 map；未提交标记按发起页签归属处理
      applyExecutionOutcome(ownerTabId, results, {
        searchTexts: {},
        filteredRecords: {},
        localPagination: {},
        selectedColumns: {},
      });

      if (!ownerAutoCommit && results.some(r => r.result !== null)) {
        markOwnerUncommitted(ownerTabId, {
          connectionId: selectedConnectionId,
          connectionName: selectedConnection?.name,
          autoCommit: ownerAutoCommit,
        });
      }
      // @AI-End E5bE7 20261016 Claude Code

      const successCount = results.filter(r => r.result !== null).length;
      const failCount = results.filter(r => r.error).length;
      if (failCount === 0) {
        message.success(`所有更新执行成功，总影响行数: ${totalAffectedRows}`);
      } else {
        message.warning(`执行完成: 成功 ${successCount} 个, 失败 ${failCount} 个`);
      }
    } catch (error: any) {
      message.error('执行更新失败: ' + error.message);
      if (results.length > 0) {
        // @AI-Begin G7dF9 20261016 Claude Code
        applyExecutionOutcome(ownerTabId, results, {
          searchTexts: {},
          filteredRecords: {},
          localPagination: {},
          selectedColumns: {},
        });
        // @AI-End G7dF9 20261016 Claude Code
      }
    } finally {
      // @AI-Begin H9eG1 20261016 Claude Code
      setLoadingTabs((prev) => ({ ...prev, [ownerTabId]: false }));
      // @AI-End H9eG1 20261016 Claude Code
    }
  };
  // @AI-End L5pR9 20260706 Claude

  const handleAutoCommitChange = async (checked: boolean) => {
    if (!selectedConnectionId) return;
    try {
      // @AI-Begin X1pH5 20261016 Claude Code
      // 会话级设置：只作用于当前页签的物理连接，不写回连接配置
      await api.post(`/query/${selectedConnectionId}/autocommit?autoCommit=${checked}&sessionId=${encodeURIComponent(querySessionId)}`);
      // @AI-End X1pH5 20261016 Claude Code
      setAutoCommit(checked);
      // @AI-Begin Qx3Ev 20260625 Claude
      updateTx({ connectionId: selectedConnectionId, connectionName: selectedConnection?.name, autoCommit: checked, hasUncommitted: false });
      // @AI-End Qx3Ev 20260625 Claude
      message.success(`已${checked ? '开启' : '关闭'}自动提交`);
    } catch (error: any) {
      message.error('设置失败: ' + error.message);
    }
  };

  const handleCommit = async () => {
    if (!selectedConnectionId) return;
    try {
      // @AI-Begin Y2qI6 20261016 Claude Code
      await api.post(`/query/${selectedConnectionId}/commit?sessionId=${encodeURIComponent(querySessionId)}`);
      // @AI-End Y2qI6 20261016 Claude Code
      // @AI-Begin Qx4Ev 20260625 Claude
      updateTx({ hasUncommitted: false });
      // @AI-End Qx4Ev 20260625 Claude
      message.success('提交成功');
    } catch (error: any) {
      message.error('提交失败: ' + error.message);
    }
  };

  const handleRollback = async () => {
    if (!selectedConnectionId) return;
    try {
      // @AI-Begin Z3rJ7 20261016 Claude Code
      await api.post(`/query/${selectedConnectionId}/rollback?sessionId=${encodeURIComponent(querySessionId)}`);
      // @AI-End Z3rJ7 20261016 Claude Code
      // @AI-Begin Qx5Ev 20260625 Claude
      updateTx({ hasUncommitted: false });
      // @AI-End Qx5Ev 20260625 Claude
      message.success('回滚成功');
    } catch (error: any) {
      message.error('回滚失败: ' + error.message);
    }
  };

  // 导出功能
  const handleExport = async (format: string, scope: 'CURRENT_PAGE' | 'ALL' = 'CURRENT_PAGE') => {
    const currentResult = queryResults[parseInt(activeTab)];
    if (!currentResult || !currentResult.result) {
      message.warning('没有可导出的查询结果');
      return;
    }

    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }

    const sqlForExport = currentResult.sql || sql;
    if (!sqlForExport.trim()) {
      message.warning('没有可导出的SQL语句');
      return;
    }

    setExportScope(scope);

    // 对于SQL导出，需要表名
    if (format === 'INSERT' || format === 'UPDATE') {
      // 尝试从SQL中提取表名
      const tableName = extractTableName(sqlForExport);
      setExportFormat(format);
      setExportTableName(tableName || '');
      setExportModalVisible(true);
      exportForm.setFieldsValue({ tableName: tableName || '' });
      return;
    }

    // 直接导出Excel或JSON
    await performExport(format, null, [], sqlForExport, scope);
  };

  const handleExportConfirm = async () => {
    try {
      const values = await exportForm.validateFields();
      const currentResult = queryResults[parseInt(activeTab)];
      const sqlForExport = currentResult?.sql || sql;
      
      let primaryKeys: string[] = [];

      // 对于UPDATE，尝试获取主键信息
      if (exportFormat === 'UPDATE' && selectedConnectionId && values.tableName) {
        primaryKeys = await fetchTablePrimaryKeys(selectedConnectionId, values.tableName);
      }

      setExportModalVisible(false);
      await performExport(exportFormat, values.tableName, primaryKeys, sqlForExport, exportScope);
    } catch (error: any) {
      // 表单验证失败，不关闭对话框
      if (error.errorFields) {
        return;
      }
      message.error('导出失败: ' + error.message);
    }
  };

  const performExport = async (format: string, tableName: string | null, primaryKeys: string[], sqlForExport: string, scope: 'CURRENT_PAGE' | 'ALL' = 'CURRENT_PAGE') => {
    if (!selectedConnectionId) return;

    // @AI-Begin ET008 20260626 Claude
    // 全量导出走异步任务队列，避免 OOM 和 HTTP 超时
    if (scope === 'ALL') {
      setExportLoading(true);
      try {
        // @AI-Begin ET018 20260626 Claude
        await api.post('/export-tasks', {
          connectionId: selectedConnectionId,
          sql: sqlForExport,
          format,
          tableName: tableName || undefined,
          primaryKeys: primaryKeys?.length ? primaryKeys : undefined,
        });
        // @AI-End ET018 20260626 Claude
        message.success({
          content: (
            <span>
              导出任务已提交，后台处理中。
              <a
                style={{ marginLeft: 8 }}
                onClick={() => navigate('/export-tasks')}
              >
                查看导出任务
              </a>
            </span>
          ),
          duration: 6,
        });
      } catch (err: any) {
        message.error('提交导出任务失败：' + (err.response?.data?.message || err.message));
      } finally {
        setExportLoading(false);
      }
      return;
    }
    // @AI-End ET008 20260626 Claude

    setExportLoading(true);
    // 使用 ref 来保存 hideLoading 函数，以便在进度回调中更新
    const hideLoadingRef = { current: message.loading('正在导出数据，请稍候...', 0) as (() => void) | null };

    try {
      const currentResult = queryResults[parseInt(activeTab)];
      const currentPage = currentResult?.result?.current || current || 1;
      const pageSize = currentResult?.result?.size || size || 20;

      const exportData = {
        connectionId: selectedConnectionId,
        sql: sqlForExport,
        format: format,
        tableName: tableName,
        primaryKeys: primaryKeys,
        exportScope: scope,
        current: scope === 'CURRENT_PAGE' ? currentPage : undefined,
        size: scope === 'CURRENT_PAGE' ? pageSize : undefined,
        batchSize: 10000, // 分片大小，默认10000条
        // @AI-Begin W0oG4 20261016 Claude Code
        // 导出与当前页签的查询/未提交更改处于同一事务上下文
        sessionId: querySessionId,
        // @AI-End W0oG4 20261016 Claude Code
      };

      // 使用axios直接调用，因为需要处理文件下载
      const token = localStorage.getItem('token');
      
      // 添加超时设置（5分钟）
      const response = await axios({
        method: 'POST',
        // @AI-Begin w4Px7 20260918 Claude Code
        url: `${API_BASE_URL}/query/export`,
        // @AI-End w4Px7 20260918 Claude Code
        data: exportData,
        responseType: 'blob',
        timeout: 300000, // 5分钟超时
        headers: {
          'Content-Type': 'application/json',
          'Authorization': token ? `Bearer ${token}` : '',
        },
        // 添加进度回调
        onDownloadProgress: (progressEvent) => {
          // 关闭之前的 loading 消息
          if (hideLoadingRef.current) {
            hideLoadingRef.current();
          }
          
          if (progressEvent.total && progressEvent.total > 0) {
            const percentCompleted = Math.round((progressEvent.loaded * 100) / progressEvent.total);
            // 更新 loading 消息
            hideLoadingRef.current = message.loading(`正在导出数据... ${percentCompleted}%`, 0);
          } else {
            // 如果没有总大小，显示已下载大小
            const loadedMB = (progressEvent.loaded / 1024 / 1024).toFixed(2);
            hideLoadingRef.current = message.loading(`正在导出数据... 已下载 ${loadedMB} MB`, 0);
          }
        },
      });

      // 关闭 loading 消息
      if (hideLoadingRef.current) {
        hideLoadingRef.current();
      }

      // 确定文件扩展名
      let extension = '';
      let formatName = '';
      switch (format) {
        case 'INSERT':
          extension = '.sql';
          formatName = 'INSERT SQL';
          break;
        case 'UPDATE':
          extension = '.sql';
          formatName = 'UPDATE SQL';
          break;
        case 'EXCEL':
          extension = '.xlsx';
          formatName = 'Excel';
          break;
        case 'JSON':
          extension = '.json';
          formatName = 'JSON';
          break;
      }

      // 创建下载链接
      const url = window.URL.createObjectURL(new Blob([response.data]));
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `export${extension}`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);

      message.success(`${formatName} 导出成功`);
    } catch (error: any) {
      // 关闭 loading 消息
      if (hideLoadingRef.current) {
        hideLoadingRef.current();
      }
      let errorMessage = '导出失败';
      
      if (error.code === 'ECONNABORTED' || error.message?.includes('timeout')) {
        errorMessage = '导出超时，数据量可能过大，请尝试缩小查询范围';
      } else if (error.response?.data) {
        // 尝试解析 blob 错误响应
        try {
          const text = await new Blob([error.response.data]).text();
          const json = JSON.parse(text);
          errorMessage = json.message || '导出失败';
        } catch {
          errorMessage = error.response?.data?.message || error.message || '导出失败';
        }
      } else {
        errorMessage = error.message || '导出失败';
      }
      
      message.error(errorMessage);
    } finally {
      setExportLoading(false);
    }
  };

  const handleEdit = (record: Record<string, any>) => {
    setEditingRecord(record);
    form.setFieldsValue(record);
    setEditModalVisible(true);
  };

  const handleSaveEdit = async () => {
    if (!selectedConnectionId || !editingRecord) return;
    try {
      const values = await form.validateFields();
      // @AI-Begin H4mX9 20261204 Claude Code
      // 结果行携带 ROWID 时以它为唯一行定位，允许修改原主键列
      const rowidKey = Object.keys(editingRecord).find((key) => isRowidColumn(key));
      const rowidValue = rowidKey ? editingRecord[rowidKey] : undefined;
      const locatedByRowid =
        rowidValue !== undefined && rowidValue !== null && String(rowidValue).trim() !== '';
      // @AI-End H4mX9 20261204 Claude Code
      // @AI-Begin K7pD1 20261204 Claude Code
      const recordKeys = Object.keys(editingRecord).filter(
        (key) => key.toUpperCase() !== 'RN' && !isRowidColumn(key)
      );
      // @AI-End K7pD1 20261204 Claude Code
      if (recordKeys.length === 0) {
        message.warning('无法确定更新条件');
        return;
      }

      // 从SQL语句中解析表名（使用当前活动的查询结果对应的SQL）
      const currentResult = queryResults[parseInt(activeTab)];
      const sqlForTable = currentResult?.sql || sql;
      const tableName = extractTableName(sqlForTable);
      if (!tableName) {
        message.error('无法从SQL语句中解析表名，请确保SQL语句包含FROM子句');
        return;
      }

      // @AI-Begin R1sB4 20261204 Claude Code
      // 按 ROWID 定位时跳过主键查询
      const primaryKeys = locatedByRowid
        ? []
        : (await fetchTablePrimaryKeys(selectedConnectionId, tableName)).filter(
            (key) => key.toUpperCase() !== 'RN'
          );
      // @AI-End R1sB4 20261204 Claude Code

      const where: Record<string, any> = {};
      const data: Record<string, any> = {};
      const pkRecordKeys = new Set<string>();

      // @AI-Begin N6wE2 20261204 Claude Code
      if (locatedByRowid) {
        where.ROWID = rowidValue;
      }
      // @AI-End N6wE2 20261204 Claude Code
      // @AI-Begin P8yC7 20261204 Claude Code
      if (!locatedByRowid && primaryKeys.length > 0) {
      // @AI-End P8yC7 20261204 Claude Code
        for (const pk of primaryKeys) {
          const recordKey = findRecordKey(pk, recordKeys);
          if (!recordKey) {
            message.error(`查询结果中缺少主键列「${pk}」，无法准确定位记录。请确保 SQL 包含所有主键字段。`);
            return;
          }
          pkRecordKeys.add(recordKey.toLowerCase());
          where[recordKey] = editingRecord[recordKey];
        }
      // @AI-Begin Q3vF8 20261204 Claude Code
      } else if (!locatedByRowid) {
      // @AI-End Q3vF8 20261204 Claude Code
        message.error('无法获取表主键信息，无法进行保存');
        return;
      }

      // 只更新非主键且有变化的字段
      for (const key of recordKeys) {
        if (pkRecordKeys.has(key.toLowerCase())) {
          continue;
        }
        if (values[key] !== undefined && values[key] !== editingRecord[key]) {
          data[key] = values[key];
        }
      }

      if (Object.keys(data).length === 0) {
        message.warning('没有字段需要更新');
        return;
      }

      await api.post('/query/update-record', {
        connectionId: selectedConnectionId,
        tableName: tableName,
        data,
        where,
        // @AI-Begin U8mE2 20261016 Claude Code
        // 行内编辑并入当前页签独立的事务上下文
        sessionId: querySessionId,
        // @AI-End U8mE2 20261016 Claude Code
      });

      // @AI-Begin Nv3qK 20260807 WorkBuddy
      // 手动提交模式下内联编辑修改了数据，等同产生未提交事务，需红色警示提醒提交/回滚
      // updateTx 为合并更新（内部 setState((prev) => ({ ...prev, ...partial })），仅置 hasUncommitted 不会丢失 connectionId/autoCommit 等字段
      if (!autoCommit) {
        updateTx({ hasUncommitted: true });
      }
      // @AI-End Nv3qK 20260807 WorkBuddy

      message.success('更新成功');
      setEditModalVisible(false);
      
      // 重新执行当前标签页对应的SQL查询
      // @AI-Begin T9cJ5 20261204 Claude Code
      // 重新查询后原选中行已不可信，清空选中
      clearSelectedRecords(activeTab);
      // @AI-End T9cJ5 20261204 Claude Code
      if (currentResult?.result) {
        const sqlStatement = currentResult.sql;
        const requestData: any = {
          connectionId: selectedConnectionId,
          sql: sqlStatement,
          current: currentResult.result.current || 1,
          size: currentResult.result.size || 20,
          // @AI-Begin V9nF3 20261016 Claude Code
          sessionId: querySessionId,
          // @AI-End V9nF3 20261016 Claude Code
        };
        
        if (selectedConnection?.databaseType === 'redis') {
          requestData.databaseIndex = redisDatabase;
        }
        
        api.post('/query/execute', requestData).then(result => {
          const newResults = [...queryResults];
          newResults[parseInt(activeTab)] = {
            sql: sqlStatement,
            result: result.data,
          };
          setQueryResults(newResults);
          const tabKey = activeTab;
          setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
        }).catch(error => {
          message.error('重新查询失败: ' + error.message);
        });
      }
    } catch (error: any) {
      message.error('更新失败: ' + error.message);
    }
  };

  // @AI-Begin D6hN2 20261204 Claude Code
  // 按 ROWID 删除选中行：任意一行取不到 ROWID 即中止，避免退回主键/全表误删
  const handleDeleteSelected = (tabKey: string, sqlForTable: string) => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    const selectedRows = selectedRecordsByTab[tabKey]?.rows || [];
    if (selectedRows.length === 0) {
      return;
    }
    const rowids: string[] = [];
    for (const row of selectedRows) {
      const rowid = getRowidValue(row);
      if (!rowid) {
        message.warning('当前结果不含 ROWID（多表关联或复杂查询），无法按 ROWID 删除，请改用执行更新语句');
        return;
      }
      rowids.push(rowid);
    }
    const tableName = extractTableName(sqlForTable);
    if (!tableName) {
      message.error('无法从SQL语句中解析表名，请确保SQL语句包含FROM子句');
      return;
    }

    Modal.confirm({
      title: '确认删除选中行',
      okText: '删除',
      okButtonProps: { danger: true },
      content: (
        <div>
          <div>表名：{tableName}</div>
          <div>待删除 {rowids.length} 行</div>
          <div>删除方式：按 ROWID 删除</div>
        </div>
      ),
      onOk: async () => {
        try {
          const result = await api.post('/query/delete-records', {
            connectionId: selectedConnectionId,
            tableName,
            rowids,
            sessionId: querySessionId,
          });
          const deleted = Number(result.data) || 0;
          message.success(`已删除 ${deleted} 行`);
          if (!autoCommit) {
            updateTx({ hasUncommitted: true });
          }
          clearSelectedRecords(tabKey);
          // 重新执行当前页签 SQL，保持 current/size/sessionId，同时刷新 filteredRecords
          const pageResult = queryResults[parseInt(tabKey)]?.result;
          handlePageChange(pageResult?.current || 1, pageResult?.size || size, tabKey);
        } catch (error: any) {
          message.error('删除失败: ' + error.message);
        }
      },
    });
  };
  // @AI-End D6hN2 20261204 Claude Code

  const handlePageChange = (page: number, pageSize: number, tabKey: string) => {
    // @AI-Begin E1rW4 20261204 Claude Code
    // 翻页后原选中行已不在当前页，清空选中
    clearSelectedRecords(tabKey);
    // @AI-End E1rW4 20261204 Claude Code
    setCurrent(page);
    setSize(pageSize);
    const currentResult = queryResults[parseInt(tabKey)];
    if (currentResult?.result) {
      // 重新执行该SQL查询
      const sqlStatement = currentResult.sql;
      const requestData: any = {
        connectionId: selectedConnectionId,
        sql: sqlStatement,
        current: page,
        size: pageSize,
        // @AI-Begin T7lD1 20261016 Claude Code
        sessionId: querySessionId,
        // @AI-End T7lD1 20261016 Claude Code
      };
      
      if (selectedConnection?.databaseType === 'redis') {
        requestData.databaseIndex = redisDatabase;
      }
      
      api.post('/query/execute', requestData).then(result => {
        const newResults = [...queryResults];
        newResults[parseInt(tabKey)] = {
          sql: sqlStatement,
          result: result.data,
        };
        setQueryResults(newResults);
        setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
      }).catch(error => {
        message.error('重新查询失败: ' + error.message);
      });
    }
  };

  // 格式化单元格值
  const formatCellValue = (value: any): string => {
    if (value === null || value === undefined) {
      return '';
    }
    const formattedDate = formatDateTimeForDisplay(value);
    if (formattedDate !== null) {
      return formattedDate;
    }
    if (typeof value === 'object') {
      return JSON.stringify(value);
    }
    return String(value);
  };

  // 过滤记录
  useEffect(() => {
    // @AI-Begin Qf3gH 20260813 Claude
    if (restoringRef.current) return; // 恢复页签快照时跳过，避免覆盖恢复的筛选与分页
    // @AI-End Qf3gH 20260813 Claude
    queryResults.forEach((item, index) => {
      const tabKey = String(index);
      if (!item.result?.records) {
        setFilteredRecords(prev => ({ ...prev, [tabKey]: [] }));
        return;
      }

      const searchText = searchTexts[tabKey] || '';
      if (!searchText.trim()) {
        setFilteredRecords(prev => ({ ...prev, [tabKey]: item.result!.records }));
        setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: prev[tabKey]?.pageSize || 20 } }));
        return;
      }

      const searchLower = searchText.toLowerCase().trim();
      const filtered = item.result.records.filter((record) => {
        // 搜索所有字段的值
        // @AI-Begin Z8fS3 20261204 Claude Code
        // 隐藏列 ROWID 不参与搜索，避免命中用户看不到的值
        return Object.entries(record)
          .filter(([key]) => !isRowidColumn(key))
          .some(([, value]) => {
        // @AI-End Z8fS3 20261204 Claude Code
          const formattedValue = formatCellValue(value);
          return formattedValue.toLowerCase().includes(searchLower);
        });
      });
      setFilteredRecords(prev => ({ ...prev, [tabKey]: filtered }));
      setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: prev[tabKey]?.pageSize || 20 } }));
    });
  }, [searchTexts, queryResults]);

  // @AI-Begin Qh4iJ 20260813 Claude
  // 每次渲染后清除恢复标记，确保后续正常的 queryResults/searchTexts 变更仍能驱动派生 effect
  useEffect(() => {
    restoringRef.current = false;
  });
  // @AI-End Qh4iJ 20260813 Claude

  // 排序函数
  const getSorter = (key: string) => {
    return (a: Record<string, any>, b: Record<string, any>) => {
      const aValue = a[key];
      const bValue = b[key];

      // 处理 null/undefined
      if (aValue === null || aValue === undefined) {
        return bValue === null || bValue === undefined ? 0 : 1;
      }
      if (bValue === null || bValue === undefined) {
        return -1;
      }

      // 尝试数字比较
      const aNum = Number(aValue);
      const bNum = Number(bValue);
      if (!isNaN(aNum) && !isNaN(bNum)) {
        return aNum - bNum;
      }

      // 字符串比较
      const aStr = String(aValue).toLowerCase();
      const bStr = String(bValue).toLowerCase();
      return aStr.localeCompare(bStr, 'zh-CN');
    };
  };

  // 高亮匹配的文本
  const highlightText = (text: string, searchText: string) => {
    if (!searchText.trim()) return text;
    const escapedSearch = searchText.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const regex = new RegExp(`(${escapedSearch})`, 'gi');
    const parts = text.split(regex);
    const searchLower = searchText.toLowerCase();
    return (
      <span>
        {parts.map((part, index) => {
          // split 使用捕获组时，匹配的部分会保留在数组中
          // 奇数索引通常是匹配的部分（因为 split 会保留捕获组）
          // 更可靠的方法是直接比较内容
          const isMatch = part.toLowerCase() === searchLower;
          return isMatch ? (
            <span key={index} style={{ backgroundColor: '#ffeb3b', fontWeight: 'bold' }}>
              {part}
            </span>
          ) : (
            <span key={index}>{part}</span>
          );
        })}
      </span>
    );
  };

  const executeOptimization = async (request: SQLOptimizationRequest) => {
    setOptimizationLoading(true);
    setOptimizationError(null);
    setOptimizationResult(null);
    try {
      const result = await api.post('/ai/sql/optimize', request);
      setOptimizationResult(result.data);
    } catch (error: any) {
      const errorMessage = error?.message || 'SQL优化失败';
      setOptimizationError(errorMessage);
      message.error('SQL优化失败: ' + errorMessage);
    } finally {
      setOptimizationLoading(false);
    }
  };

  const executeAudit = async (request: SQLAuditRequest) => {
    try {
      const result = await api.post('/ai/sql/audit', request);
      return result.data as SQLAuditResponse;
    } catch (error: any) {
      const errorMessage = error?.message || 'SQL审计失败';
      message.error('SQL审计失败: ' + errorMessage);
      return null;
    }
  };

  const ensureAuditPassed = async (statements: string[]): Promise<boolean> => {
    if (!auditEnforceOnExecute || !sqlAuditAvailable || !selectedConnectionId) {
      return true;
    }

    for (const statement of statements) {
      try {
        const result = await api.post('/ai/sql/audit', {
          connectionId: selectedConnectionId,
          sql: statement,
          userId: user?.id,
          userRole: user?.role,
        });
        const audit = result.data as SQLAuditResponse;
        if (audit && audit.allowed === false) {
          message.error(
            `SQL 审计阻断执行：${audit.reason || '检测到高风险操作'}\n语句：${statement.substring(0, 120)}`
          );
          return false;
        }
      } catch (error: any) {
        message.error('强制审计失败，已阻断执行: ' + (error?.message || '未知错误'));
        return false;
      }
    }
    return true;
  };

  // @AI-Begin Qd6Ev 20260625 Claude
  /**
   * 危险操作前置预检：调用 /query/inspect，只读连接拦截，命中危险规则弹二次确认。
   * Redis 连接不走静态 SQL 预检。
   */
  const ensureDangerConfirmed = async (statements: string[]): Promise<boolean> => {
    if (!selectedConnectionId || selectedConnection?.databaseType === 'redis') {
      return true;
    }

    const flagged: Array<{ sql: string; rules: string[]; rows: number | null }> = [];
    for (const statement of statements) {
      try {
        const result = await api.post('/query/inspect', {
          connectionId: selectedConnectionId,
          sql: statement,
        });
        const guard = result.data as {
          blocked?: boolean;
          needConfirm?: boolean;
          hitRules?: string[];
          estimatedRows?: number | null;
        };
        if (!guard) {
          continue;
        }
        if (guard.blocked) {
          message.error(`只读连接禁止写操作（${(guard.hitRules || []).join(', ')}）：${statement.substring(0, 120)}`);
          return false;
        }
        if (guard.needConfirm) {
          flagged.push({
            sql: statement,
            rules: guard.hitRules || [],
            rows: guard.estimatedRows ?? null,
          });
        }
      } catch (error: any) {
        // 预检失败不阻断（交由后端 guard 兜底），仅记录
        console.warn('危险操作预检失败:', error?.message || error);
      }
    }

    if (flagged.length === 0) {
      return true;
    }

    const summary = flagged
      .map((f) => {
        const rulesText = f.rules.length ? f.rules.join('、') : '写操作';
        const rowsText = f.rows != null ? `，预估影响约 ${f.rows} 行` : '';
        return `· [${rulesText}${rowsText}] ${f.sql.substring(0, 100)}`;
      })
      .join('\n');

    return await new Promise<boolean>((resolve) => {
      Modal.confirm({
        title: '危险操作确认',
        width: 600,
        content: (
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 320, overflow: 'auto' }}>
            {`以下 ${flagged.length} 条语句命中危险规则，请确认是否继续执行：\n\n${summary}`}
          </div>
        ),
        okText: '确认执行',
        okButtonProps: { danger: true },
        cancelText: '取消',
        onOk: () => resolve(true),
        onCancel: () => resolve(false),
      });
    });
  };
  // @AI-End Qd6Ev 20260625 Claude

  const executeAnalysis = async (payload: QueryAnalysisRequest) => {
    setAnalysisLoading(true);
    setAnalysisError(null);
    setAnalysisResult(null);
    try {
      const result = await api.post('/ai/query/analyze', payload);
      setAnalysisResult(result.data);
    } catch (error: any) {
      const errorMessage = error?.message || '查询结果分析失败';
      setAnalysisError(errorMessage);
      message.error('查询结果分析失败: ' + errorMessage);
    } finally {
      setAnalysisLoading(false);
    }
  };

  const handleOpenGenerationModal = () => {
    if (!sqlGenerationAvailable) {
      message.warning('AI生成SQL功能已禁用');
      return;
    }
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    setGenerationResult(null);
    setGenerationError(null);
    generationForm.resetFields();
    generationForm.setFieldsValue({
      requirement: '',
      preferredTables: [],
      resultType: 'SELECT',
      limit: 100,
      includeExplanation: true,
      businessContext: '',
    });
    setGenerationModalVisible(true);
  };

  const handleCloseGenerationModal = () => {
    setGenerationModalVisible(false);
    setGenerationLoading(false);
    setGenerationError(null);
    setGenerationResult(null);
    generationForm.resetFields();
  };

  const handleExecuteSqlGeneration = async () => {
    try {
      const values = await generationForm.validateFields();
      if (!selectedConnectionId) {
        message.warning('请先选择连接');
        return;
      }
      if (!sqlGenerationAvailable) {
        message.warning('AI生成SQL功能已禁用');
        return;
      }
      // @AI-Begin Qe6xC 20261015 Claude Code
      // 与悬浮小助手共用同一处 NL2SQL 请求构造
      const payload = buildGenerationRequest({
        connectionId: selectedConnectionId,
        requirement: values.requirement.trim(),
        resultType: values.resultType,
        preferredTables: Array.isArray(values.preferredTables)
          ? values.preferredTables.filter((item: string) => item && item.trim())
          : undefined,
        limit: values.limit,
        includeExplanation: values.includeExplanation,
        businessContext: values.businessContext?.trim() || undefined,
      });
      // @AI-End Qe6xC 20261015 Claude Code
      setGenerationLoading(true);
      setGenerationError(null);
      const result = await api.post('/ai/sql/generate', payload);
      setGenerationResult(result.data);
      if (!result.data?.generatedSql) {
        message.warning('AI未返回可用的SQL，请稍后重试');
      }
    } catch (error: any) {
      if (error?.errorFields) {
        return;
      }
      const errorMessage = error?.message || 'SQL生成失败';
      setGenerationError(errorMessage);
      message.error('SQL生成失败: ' + errorMessage);
    } finally {
      setGenerationLoading(false);
    }
  };

  const handleApplyGeneratedSql = (generatedSql?: string) => {
    if (!generatedSql) {
      message.warning('当前没有可应用的SQL');
      return;
    }
    setSql(generatedSql);
    message.success('已将AI生成的SQL写入编辑器');
  };

  const handleCopyGeneratedSql = async (generatedSql?: string) => {
    if (!generatedSql || generatedSql.trim() === '') {
      message.warning('暂无可复制的SQL');
      return;
    }
    const success = await copyToClipboard(generatedSql);
    if (success) {
      message.success('已复制到剪贴板');
    } else {
      message.error('复制失败，请手动复制');
    }
  };

  // 复制为INSERT语句（支持多表选择弹窗）
  const handleCopyAsInsert = async () => {
    const currentResult = queryResults[parseInt(activeTab)];
    if (!currentResult || !currentResult.result || !currentResult.result.records || currentResult.result.records.length === 0) {
      message.warning('没有可复制的查询结果');
      return;
    }

    const records = currentResult.result.records;

    // 尝试从SQL中提取所有表名
    const tableNames = extractTableNames(currentResult.sql);

    if (tableNames.length === 0) {
      // 无法解析表名，使用prompt让用户输入
      const userInput = prompt('无法从SQL语句中解析表名，请输入表名（支持schema.table格式）:');
      if (!userInput || !userInput.trim()) {
        message.warning('未输入表名，操作已取消');
        return;
      }
      generateInsertStatements(records, userInput.trim(), selectedConnection?.databaseType);
      return;
    }

    if (tableNames.length === 1) {
      // 只有一个表，直接使用
      generateInsertStatements(records, tableNames[0], selectedConnection?.databaseType);
      return;
    }

    // 多个表，弹出选择框
    // @AI-Begin hT5wQ 20260428 Qoder
    const modalRef = Modal.confirm({
      title: '选择目标表',
      content: (
        <div>
          <p>检测到SQL语句包含多个表，请选择要导出INSERT的表：</p>
          <Select
            style={{ width: '100%', marginTop: 8 }}
            placeholder="请选择表名"
            onChange={(value) => {
              generateInsertStatements(records, value, selectedConnection?.databaseType);
              modalRef.destroy();
            }}
            options={tableNames.map(name => ({ label: name, value: name }))}
          />
          <div style={{ marginTop: 16 }}>
            <Text type="secondary">检测到的表：</Text>
            <div style={{ marginTop: 8 }}>
              {tableNames.map((name, idx) => (
                <Tag key={idx} style={{ marginBottom: 4 }}>{name}</Tag>
              ))}
            </div>
          </div>
          <div style={{ marginTop: 12 }}>
            <Text type="secondary">或者手动输入表名：</Text>
            <Input
              style={{ marginTop: 4 }}
              placeholder="手动输入表名（支持schema.table格式）"
              onPressEnter={(e) => {
                const value = (e.target as HTMLInputElement).value;
                if (value.trim()) {
                  generateInsertStatements(records, value.trim(), selectedConnection?.databaseType);
                  modalRef.destroy();
                }
              }}
            />
          </div>
        </div>
      ),
      okText: '确定',
      cancelText: '取消',
      width: 500,
      footer: null,
    });
    // @AI-End hT5wQ 20260428 Qoder
  };

  // 生成INSERT语句
  // @AI-Begin W5rT9 20260715 Claude
  // 使用 Object.entries() 进行 key-value 配对，消除列顺序依赖，防止达梦等数据库的系统隐藏列导致列值错位
  const generateInsertStatements = async (records: Record<string, any>[], tableName: string, databaseType?: string) => {
    if (!records || records.length === 0) {
      message.warning('没有可复制的数据');
      return;
    }

    const insertStatements: string[] = [];

    // 移除表名中的引号
    const cleanTableName = tableName.replace(/["'`]/g, '');

    // 判断是否使用TO_DATE函数（Oracle和DM）
    const useToDate = databaseType === 'oracle' || databaseType === 'dm';

    // 已知的数据库系统列名，需要在 INSERT 生成时过滤
    const SYSTEM_COLUMNS = new Set(['RN', 'ROWID', 'ROWNUM', 'ORA_ROWSCN', 'TRXID', 'ROW_ID']);

    // 格式化日期值的辅助函数（提取到循环外部，避免重复创建）
    const formatDateValue = (dateStr: string, dateFormat: string): string => {
      if (useToDate) {
        return `TO_DATE('${dateStr}', '${dateFormat}')`;
      } else {
        return `'${dateStr}'`;
      }
    };

    // 格式化单个值的辅助函数（提取到循环外部，避免重复创建）
    const formatValue = (value: any): string => {
      if (value === null || value === undefined) {
        return 'NULL';
      }

      // 处理数字类型（整数和浮点数）
      if (typeof value === 'number') {
        return String(value);
      }

      // 处理布尔类型
      if (typeof value === 'boolean') {
        return value ? '1' : '0';
      }

      // 处理日期类型
      if (value instanceof Date) {
        const year = value.getFullYear();
        const month = String(value.getMonth() + 1).padStart(2, '0');
        const day = String(value.getDate()).padStart(2, '0');
        const hours = String(value.getHours()).padStart(2, '0');
        const minutes = String(value.getMinutes()).padStart(2, '0');
        const seconds = String(value.getSeconds()).padStart(2, '0');
        const dateStr = `${year}-${month}-${day} ${hours}:${minutes}:${seconds}`;
        return formatDateValue(dateStr, 'YYYY-MM-DD HH24:MI:SS');
      }

      // 处理日期字符串（多种格式）
      if (typeof value === 'string') {
        const strValue = value as string;

        // 匹配 ISO 格式: 2024-01-01T12:00:00 或 2024-01-01T12:00:00.000Z
        const isoMatch = strValue.match(/^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2})(\.\d{3})?(Z|[+-]\d{2}:\d{2})?$/);
        if (isoMatch) {
          const dateStr = `${isoMatch[1]} ${isoMatch[2]}`;
          return formatDateValue(dateStr, 'YYYY-MM-DD HH24:MI:SS');
        }

        // 匹配标准日期时间格式: 2024-01-01 12:00:00
        const dateTimeMatch = strValue.match(/^(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2})/);
        if (dateTimeMatch) {
          return formatDateValue(dateTimeMatch[1], 'YYYY-MM-DD HH24:MI:SS');
        }

        // 匹配日期格式: 2024-01-01
        const dateMatch = strValue.match(/^(\d{4}-\d{2}-\d{2})$/);
        if (dateMatch) {
          return formatDateValue(dateMatch[1], 'YYYY-MM-DD');
        }

        // 匹配时间格式: 12:00:00
        const timeMatch = strValue.match(/^(\d{2}:\d{2}:\d{2})$/);
        if (timeMatch) {
          return formatDateValue(timeMatch[1], 'HH24:MI:SS');
        }
        // @AI-Begin K7mQ2 20260716 Claude
        // 已移除 new Date(strValue) 兜底解析：V8 宽松日期解析会把 'input-button-001' 等非日期字符串
        // 误判为日期（如 2001-01-01），导致 INSERT 字段值错位；标准日期格式已由上方正则覆盖。
        // @AI-End K7mQ2 20260716 Claude
      }

      // 处理字符串类型：转义单引号
      const stringValue = String(value).replace(/'/g, "''");
      return `'${stringValue}'`;
    };

    for (const record of records) {
      // 使用 Object.entries() 进行 key-value 配对，确保列名和值原子绑定
      // 同时过滤数据库系统列（RN、ROWID 等），避免达梦等数据库的系统隐藏列导致列值错位
      const entries = Object.entries(record)
        .filter(([key]) => !SYSTEM_COLUMNS.has(key.toUpperCase()));

      // 列名和值从同一个 entry 中获取，不依赖数组索引
      const cleanColumns = entries.map(([key]) => key.replace(/["'`]/g, ''));
      const values = entries.map(([, value]) => formatValue(value));

      insertStatements.push(`INSERT INTO ${cleanTableName} (${cleanColumns.join(', ')}) VALUES (${values.join(', ')});`);
    }

    const insertSql = insertStatements.join('\n');
    const success = await copyToClipboard(insertSql);
    if (success) {
      message.success(`已复制 ${records.length} 条INSERT语句到剪贴板`);
    } else {
      message.error('复制失败，请手动复制');
    }
  };
  // @AI-End W5rT9 20260715 Claude

  // 复制为JSON
  const handleCopyAsJson = async () => {
    const currentResult = queryResults[parseInt(activeTab)];
    if (!currentResult || !currentResult.result || !currentResult.result.records || currentResult.result.records.length === 0) {
      message.warning('没有可复制的查询结果');
      return;
    }

    try {
      // @AI-Begin M3vK9 20261204 Claude Code
      // ROWID 是页面不显示的定位列，复制为 JSON 时剔除，避免把隐藏值带进剪贴板
      const copyRecords = currentResult.result.records.map((record: Record<string, any>) => {
        const filtered: Record<string, any> = {};
        Object.keys(record).forEach((key) => {
          if (!isRowidColumn(key)) {
            filtered[key] = record[key];
          }
        });
        return filtered;
      });
      const jsonString = JSON.stringify(copyRecords, null, 2);
      // @AI-End M3vK9 20261204 Claude Code
      const success = await copyToClipboard(jsonString);
      if (success) {
        message.success(`已复制 ${currentResult.result.records.length} 条记录为JSON到剪贴板`);
      } else {
        message.error('复制失败，请手动复制');
      }
    } catch (error: any) {
      message.error('转换为JSON失败: ' + error.message);
    }
  };

  // SQL优化处理函数
  const handleOptimizeSQL = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }
    if (!sqlOptimizationAvailable) {
      message.warning('AI SQL优化功能已禁用');
      return;
    }

    // 使用选中的SQL或完整的SQL
    const sqlToOptimize = selectedSqlText && selectedSqlText.trim() 
      ? selectedSqlText.trim() 
      : sql.trim();

    setOptimizationModalVisible(true);
    
    // @AI-Begin Qe4jK 20261015 Claude Code
    // 与悬浮小助手共用同一处优化请求构造，避免 payload 漂移
    const request = buildOptimizeRequest(selectedConnectionId, sqlToOptimize);
    // @AI-End Qe4jK 20261015 Claude Code
    setLastOptimizationRequest(request);
    await executeOptimization(request);
  };

  // @AI-Begin Xp7dT 20260814 Claude
  // 查看执行计划：对当前选中 SQL（或全文）调用 /api/explain，并在弹窗内展示计划树
  const handleExplainPlan = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    const sqlToExplain = selectedSqlText && selectedSqlText.trim()
      ? selectedSqlText.trim()
      : sql.trim();
    if (!sqlToExplain) {
      message.warning('请输入SQL语句');
      return;
    }
    setExplainModalVisible(true);
    setExplainTree(undefined);
    setExplainAnalysis('');
    setExplainSql(sqlToExplain);
    setExplainLoading(true);
    try {
      const res: any = await api.post('/explain', { connectionId: selectedConnectionId, sql: sqlToExplain });
      setExplainTree(res.data);
    } catch (e: any) {
      message.error(`获取执行计划失败: ${e?.message || e}`);
    } finally {
      setExplainLoading(false);
    }
  };

  // 执行计划 AI 解读：叠加调用 /api/explain/analyze，返回 Markdown 解读与优化建议
  const handleExplainAnalyze = async () => {
    if (!selectedConnectionId || !explainSql) {
      return;
    }
    setExplainAnalyzing(true);
    try {
      const res: any = await api.post('/explain/analyze', { connectionId: selectedConnectionId, sql: explainSql });
      setExplainAnalysis(res.data || '（AI 未返回内容）');
    } catch (e: any) {
      message.error(`AI 解读失败: ${e?.message || e}`);
    } finally {
      setExplainAnalyzing(false);
    }
  };
  // @AI-End Xp7dT 20260814 Claude

  // 查询结果分析处理函数
  const handleAnalyzeQueryResult = async (queryResult: QueryResult, sql: string) => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!queryAnalysisAvailable) {
      message.warning('AI查询分析功能已禁用');
      return;
    }
    if (!queryResult || !queryResult.records || queryResult.records.length === 0) {
      message.warning('没有可分析的数据');
      return;
    }

    setAnalysisModalVisible(true);
    
    // 转换查询结果为ResultData格式
    const columns = queryResult.records[0] ? Object.keys(queryResult.records[0]) : [];
    const rows = queryResult.records.map(record => 
      columns.map(col => record[col])
    );
  
    const request: QueryAnalysisRequest = {
      connectionId: selectedConnectionId,
      sql: sql,
      resultData: {
        columns,
        rows,
        rowCount: queryResult.total,
      },
      analysisTypes: ['STATISTICS', 'ANOMALY_DETECTION', 'VISUALIZATION', 'INSIGHTS'],
    };
    setLastAnalysisPayload(request);
    await executeAnalysis(request);
  };

  // SQL错误分析与修复
  const executeErrorFix = async (payload: SQLErrorFixRequest) => {
    if (!errorFixAvailable) {
      message.warning('SQL错误修复功能已禁用');
      return;
    }
    setErrorFixLoading(true);
    setErrorFixError(null);
    setErrorFixResult(null);
    try {
      const result = await api.post('/ai/sql/error-fix', payload);
      setErrorFixResult(result.data);
    } catch (error: any) {
      const errorMessage = error?.message || 'SQL错误分析失败';
      setErrorFixError(errorMessage);
      message.error('SQL错误分析失败: ' + errorMessage);
    } finally {
      setErrorFixLoading(false);
    }
  };

  // 打开错误修复弹窗
  const handleFixSQLError = (sql: string, errorMessage: string) => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }
    if (!errorMessage.trim()) {
      message.warning('请提供错误信息');
      return;
    }

    // @AI-Begin Qe5lZ 20261015 Claude Code
    // 与悬浮小助手共用同一处纠错请求构造
    const payload = buildErrorFixRequest(selectedConnectionId, sql, errorMessage);
    // @AI-End Qe5lZ 20261015 Claude Code
    setErrorFixPayload(payload);
    setErrorFixResult(null);
    setErrorFixError(null);
    setErrorFixModalVisible(true);
    executeErrorFix(payload);
  };

  // 应用修复后的SQL到编辑器
  const handleApplyFixedSql = (fixedSql: string) => {
    if (!fixedSql || !fixedSql.trim()) {
      message.warning('暂无可应用的SQL');
      return;
    }
    const commentedSql = `-- 【AI修复后的SQL - 原始SQL可能有语法错误，请确认后执行】\n${fixedSql.trim()}`;
    setSql(commentedSql);
    setErrorFixModalVisible(false);
    message.success('已将修复后的SQL写入编辑器（已添加注释标记）');
  };

  // 复制修复后的SQL
  const handleCopyFixedSql = async (fixedSql: string) => {
    if (!fixedSql || !fixedSql.trim()) {
      message.warning('暂无可复制的SQL');
      return;
    }
    const success = await copyToClipboard(fixedSql);
    if (success) {
      message.success('已复制到剪贴板');
    } else {
      message.error('复制失败，请手动复制');
    }
  };

  // 生成优化的列定义
  // 获取列信息
  const handleGetColumnInfo = async (columnName: string, sql: string) => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }

    setColumnInfoLoading(true);
    setColumnInfoModalVisible(true);
    setColumnInfo({ columnName });

    try {
      // 从SQL中提取表名
      const tableName = extractTableName(sql);
      if (!tableName) {
        message.warning('无法从SQL语句中解析表名，无法获取列信息');
        setColumnInfo({ columnName });
        return;
      }

      // 解析表名（可能包含schema）
      const tableParts = tableName.split('.');
      const schema = tableParts.length > 1 ? tableParts[0] : undefined;
      const actualTableName = tableParts.length > 1 ? tableParts[1] : tableParts[0];

      const params: any = { tableName: actualTableName };
      if (schema) {
        params.schema = schema;
      }

      const structureResult = await api.get(`/object/${selectedConnectionId}/table-structure`, { params });
      const columns = structureResult.data?.columns || [];
      
      // 查找对应的列信息
      const column = columns.find((col: any) => 
        col.columnName?.toLowerCase() === columnName.toLowerCase() ||
        col.COLUMN_NAME?.toLowerCase() === columnName.toLowerCase()
      );

      if (column) {
        setColumnInfo({
          columnName: column.columnName || column.COLUMN_NAME || columnName,
          typeName: column.typeName || column.TYPE_NAME,
          columnSize: column.columnSize || column.COLUMN_SIZE,
          remarks: column.remarks || column.REMARKS,
          nullable: column.nullable !== undefined ? column.nullable : (column.NULLABLE !== undefined ? column.NULLABLE : undefined),
          columnDef: column.columnDef || column.COLUMN_DEF,
        });
      } else {
        message.warning('未找到列信息');
        setColumnInfo({ columnName });
      }
    } catch (error: any) {
      message.error('获取列信息失败: ' + error.message);
      setColumnInfo({ columnName });
    } finally {
      setColumnInfoLoading(false);
    }
  };

  // @AI-Begin V4kH7 20261218 Claude Code
  // 拖动表头右边缘调整列宽：实时更新当前会话/结果页签/列名的宽度覆盖
  const startResultColumnResize = (
    event: React.MouseEvent<HTMLSpanElement>,
    scopeKey: string,
    columnKey: string,
    startWidth: number
  ) => {
    if (event.button !== 0) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();

    // 上一位拖动若未正常收尾，先清理其监听与样式
    columnResizeCleanupRef.current?.();

    const startX = event.clientX;
    const body = document.body;
    body.classList.add('query-result-column-resizing');

    // 拖动结束后紧跟的 click 可能落在表头公共祖先上，捕获阶段拦截避免误触发排序
    const suppressHeaderClick = (clickEvent: MouseEvent) => {
      clickEvent.preventDefault();
      clickEvent.stopPropagation();
      clickEvent.stopImmediatePropagation();
    };

    function stopTracking() {
      document.removeEventListener('mousemove', handleMouseMove);
      document.removeEventListener('mouseup', handleMouseUp);
      window.removeEventListener('blur', handleMouseUp);
      body.classList.remove('query-result-column-resizing');
      if (columnResizeCleanupRef.current === stopTracking) {
        columnResizeCleanupRef.current = null;
      }
    }

    function handleMouseMove(moveEvent: MouseEvent) {
      const nextWidth = clampResultColumnWidth(startWidth + moveEvent.clientX - startX);
      setResultColumnWidths((prev) => {
        const scopeWidths = prev[scopeKey];
        if (scopeWidths && scopeWidths[columnKey] === nextWidth) {
          return prev;
        }
        return {
          ...prev,
          [scopeKey]: {
            ...(scopeWidths || {}),
            [columnKey]: nextWidth,
          },
        };
      });
    }

    function handleMouseUp() {
      stopTracking();
      document.addEventListener('click', suppressHeaderClick, true);
      window.setTimeout(() => {
        document.removeEventListener('click', suppressHeaderClick, true);
      }, 0);
    }

    columnResizeCleanupRef.current = stopTracking;
    document.addEventListener('mousemove', handleMouseMove);
    document.addEventListener('mouseup', handleMouseUp);
    window.addEventListener('blur', handleMouseUp);
  };
  // @AI-End V4kH7 20261218 Claude Code

  const getColumns = (queryResult: QueryResult | null, tabKey: string, sql?: string) => {
    // 即使结果为空，也尝试获取列信息（从第一条记录或空记录）
    if (!queryResult?.records || queryResult.records.length === 0) {
      return [];
    }

    // @AI-Begin Y7bK3 20261204 Claude Code
    // ROWID 为内部定位列，不进入表格列定义
    const allKeys = Object.keys(queryResult.records[0]).filter((key) => !isRowidColumn(key));
    // @AI-End Y7bK3 20261204 Claude Code
    const currentSelected = selectedColumns[tabKey] || [];
    
    // 根据选中的列过滤
    const filteredKeys = currentSelected.length > 0
      ? allKeys.filter((key) => currentSelected.includes(key))
      : allKeys;

    // @AI-Begin W2qF5 20261218 Claude Code
    // 读取当前查询会话与结果页签对应的手动列宽覆盖
    const columnWidthScopeKey = getResultColumnWidthScopeKey(querySessionId, tabKey);
    const savedColumnWidths = resultColumnWidths[columnWidthScopeKey];
    // @AI-End W2qF5 20261218 Claude Code

    return filteredKeys.map((key) => {
      // 计算列宽：根据列名和内容长度动态调整
      const sampleValues = queryResult.records
        .slice(0, 10)
        .map((r) => formatCellValue(r[key]))
        .filter((v) => v);
      // @AI-Begin Ef4gH 20260813 Claude
      // @AI-Begin X7sM3 20261218 Claude Code
      const columnWidth = resolveResultColumnWidth(
        key,
        calculateDefaultColumnWidth(key, sampleValues),
        savedColumnWidths
      );
      // @AI-End X7sM3 20261218 Claude Code
      // @AI-End Ef4gH 20260813 Claude

      return {
        title: (
          <Tooltip title={key}>
            <span style={{ fontWeight: 600 }}>{key}</span>
          </Tooltip>
        ),
        dataIndex: key,
        key,
        width: columnWidth,
        ellipsis: {
          showTitle: false,
        },
        sorter: getSorter(key),
        sortDirections: ['ascend', 'descend'] as SortOrder[],
        onHeaderCell: () => ({
          onContextMenu: (e: React.MouseEvent) => {
            e.preventDefault();
            if (sql) {
              handleGetColumnInfo(key, sql);
            }
          },
          // @AI-Begin Y5cJ8 20261218 Claude Code
          resizeKey: key,
          onResizeStart: (e: React.MouseEvent<HTMLSpanElement>) =>
            startResultColumnResize(e, columnWidthScopeKey, key, columnWidth),
          // @AI-End Y5cJ8 20261218 Claude Code
        }),
        render: (text: any, record: any) => {
          const formattedValue = formatCellValue(text);
          
          // NULL 值特殊显示
          if (text === null || text === undefined) {
            return (
              <Tag color="default" style={{ margin: 0 }}>
                <span style={{ color: '#999', fontStyle: 'italic' }}>NULL</span>
              </Tag>
            );
          }

          // @AI-Begin Ij6kL 20260813 Claude
          // 值过长时单行缩略显示（不换行），鼠标悬浮展示完整内容
          return (
            <Tooltip
              title={
                <div style={{ maxWidth: 500, maxHeight: 300, overflow: 'auto' }}>
                  <pre style={{ margin: 0, whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                    {formattedValue}
                  </pre>
                </div>
              }
              overlayStyle={{ maxWidth: 600 }}
            >
              <div
                style={{
                  // @AI-Begin Z1vR6 20261218 Claude Code
                  width: '100%',
                  // @AI-End Z1vR6 20261218 Claude Code
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap',
                }}
              >
                {formattedValue}
              </div>
            </Tooltip>
          );
          // @AI-End Ij6kL 20260813 Claude
        },
      };
    });
  };

  // 连接树相关状态：左侧树按「分组 → 数据库类型 → 连接」三级展示，替换原「选择连接」下拉框
  const [connectionSearch, setConnectionSearch] = useState<string>('');
  const [connectionExpandedKeys, setConnectionExpandedKeys] = useState<React.Key[]>([]);
  // @AI-Begin R7tY5 20260922 Claude Code
  // 连接分组明细；加载失败时静默处理，整树退化为仅「未分组」一层
  const [connectionGroups, setConnectionGroups] = useState<ConnectionGroupDetail[]>([]);

  // @AI-Begin s6Np4 20261016 Claude Code
  // 连接树右键「查看连接信息」弹窗：当前展示的连接，以及密码/密钥是否明文展示
  const [connInfoRecord, setConnInfoRecord] = useState<ConnectionConfig | null>(null);
  const [connInfoShowSecrets, setConnInfoShowSecrets] = useState<boolean>(false);

  // 打开连接信息弹窗前重置敏感信息为掩码态
  const openConnectionInfo = (conn: ConnectionConfig | null) => {
    setConnInfoShowSecrets(false);
    setConnInfoRecord(conn);
  };

  // 连接树叶子右键菜单：跳转数据库对象 / 查看连接信息；仅对 conn- 叶子节点返回菜单项
  const renderConnectionTreeTitle = (node: DataNode): React.ReactNode => {
    const k = String(node.key);
    if (!k.startsWith('conn-')) return node.title as React.ReactNode;
    const id = Number(k.slice(k.lastIndexOf('-') + 1));
    if (Number.isNaN(id)) return node.title as React.ReactNode;
    const items: MenuProps['items'] = [
      { key: 'jump-explorer', icon: <ExportOutlined />, label: '跳转数据库对象' },
      { key: 'connection-info', icon: <InfoCircleOutlined />, label: '查看连接信息' },
    ];
    return (
      <Dropdown
        trigger={['contextMenu']}
        onOpenChange={(open) => {
          // 右键展开菜单时同步把该连接切换为当前连接（等同左键选中）
          if (open) setSelectedConnectionId(id);
        }}
        menu={{
          items,
          onClick: ({ key }) => {
            if (key === 'jump-explorer') {
              navigate(`/explorer?connectionId=${id}`);
            } else if (key === 'connection-info') {
              const conn = connections.find((c) => c.id === id) ?? null;
              if (!conn) {
                message.warning('未找到连接信息');
                return;
              }
              openConnectionInfo(conn);
            }
          },
        }}
      >
        {node.title as React.ReactElement}
      </Dropdown>
    );
  };
  // @AI-End s6Np4 20261016 Claude Code

  // @AI-Begin h5Ju9 20261016 Claude Code
  // 编辑器内「查看DDL」只读弹窗状态
  const [objectDdlVisible, setObjectDdlVisible] = useState(false);
  const [objectDdlLoading, setObjectDdlLoading] = useState(false);
  const [objectDdlContent, setObjectDdlContent] = useState('');
  const [objectDdlTitle, setObjectDdlTitle] = useState('查看DDL');

  // SqlEditor 右键/Ctrl+单击回调：按解析出的表或视图名请求 DDL 并弹窗
  const handleViewObjectDdl = useCallback(
    async (payload: { objectName: string; objectType: 'table' | 'view'; schema?: string }) => {
      if (!selectedConnectionId) {
        message.warning('请先选择连接');
        return;
      }
      setObjectDdlTitle(
        `${payload.objectType === 'table' ? '表' : '视图'} ${payload.objectName} 的 DDL`
      );
      setObjectDdlContent('');
      setObjectDdlVisible(true);
      setObjectDdlLoading(true);
      try {
        const params: Record<string, string> = {
          objectType: payload.objectType,
          objectName: payload.objectName,
        };
        if (payload.schema) params.schema = payload.schema;
        const result = await api.get(`/object/${selectedConnectionId}/ddl`, { params });
        setObjectDdlContent(result.data || '暂无DDL内容');
      } catch (error: any) {
        const errorContent = '生成DDL失败: ' + error.message;
        message.error(errorContent);
        setObjectDdlContent(errorContent);
      } finally {
        setObjectDdlLoading(false);
      }
    },
    [selectedConnectionId]
  );

  // 复制 DDL 文本
  const handleCopyObjectDdl = () => {
    copyToClipboard(objectDdlContent);
    message.success('DDL已复制到剪贴板');
  };
  // @AI-End h5Ju9 20261016 Claude Code

  // 挂载后加载分组明细，用于左侧连接树按分组展示
  useEffect(() => {
    api
      .get('/connection-group/details')
      .then((res) => setConnectionGroups(res.data || []))
      .catch(() => {});
  }, []);

  // 构建「分组 → 数据库类型 → 连接」三级连接树；
  // 组内连接均为同一数据库类型时省略类型层，连接直接挂在分组节点下
  const buildConnectionTree = useCallback(
    (keyword: string): { treeData: DataNode[]; parentKeys: React.Key[] } => {
      // @AI-Begin g2Yc8 20261016 Claude Code
      // 数据库类型中文名改用模块级 CONN_TYPE_LABELS（连接信息弹窗共用同一份映射）
      // @AI-End g2Yc8 20261016 Claude Code
      const typeOrder: Array<ConnectionConfig['databaseType']> = [
        'oracle',
        'mysql',
        'dm',
        'gaussdb',
        'postgresql',
        'redis',
        'kafka',
      ];
      const kw = keyword.trim().toLowerCase();
      const filtered = kw
        ? connections.filter((c) =>
            [c.name, c.host, c.database].some((v) => (v || '').toLowerCase().includes(kw))
          )
        : connections;
      const connById = new Map<number, ConnectionConfig>();
      filtered.forEach((c) => {
        if (c.id != null) connById.set(c.id, c);
      });

      const treeData: DataNode[] = [];
      const parentKeys: React.Key[] = [];

      // 连接叶子节点：key 带分组前缀，避免同一连接归属多个分组时 key 冲突
      const buildConnNodes = (groupKey: string, list: ConnectionConfig[]): DataNode[] =>
        list.map((c) => ({
          key: `conn-${groupKey}-${c.id}`,
          title: (
            <span title={`${c.host}:${c.port}/${c.database}`}>{c.name}</span>
          ),
        }));

      // 组内子节点：类型单一则连接直连分组，否则按类型再分一层
      const buildGroupChildren = (groupKey: string, list: ConnectionConfig[]): DataNode[] => {
        const presentTypes = Array.from(new Set(list.map((c) => c.databaseType)));
        if (presentTypes.length <= 1) {
          return buildConnNodes(groupKey, list);
        }
        return typeOrder
          .filter((type) => presentTypes.includes(type))
          .map((type): DataNode => {
            const sameType = list.filter((c) => c.databaseType === type);
            const typeKey = `${groupKey}-type-${type}`;
            parentKeys.push(typeKey);
            return {
              key: typeKey,
              selectable: false,
              title: (
                <span>
                  <DatabaseTypeIcon type={type} />
                  {/* @AI-Begin r7Kf3 20261016 Claude Code */}
                  {/* 类型中文名统一取模块级 CONN_TYPE_LABELS */}
                  {CONN_TYPE_LABELS[type] || type}
                  {/* @AI-End r7Kf3 20261016 Claude Code */}
                  <span style={{ color: '#999', marginLeft: 4 }}>({sameType.length})</span>
                </span>
              ),
              children: buildConnNodes(groupKey, sameType),
            };
          });
      };

      // 分组节点：文件夹图标与类型层区分层级
      const buildGroupNode = (groupKey: string, name: string, list: ConnectionConfig[]): DataNode => {
        parentKeys.push(groupKey);
        return {
          key: groupKey,
          selectable: false,
          title: (
            <span>
              <FolderOutlined />
              {name}
              <span style={{ color: '#999', marginLeft: 4 }}>({list.length})</span>
            </span>
          ),
          children: buildGroupChildren(groupKey, list),
        };
      };

      // 已分组连接 id 集合，用于兜底计算「未分组」
      const groupedConnIds = new Set<number>();
      connectionGroups.forEach((g) =>
        g.connections?.forEach((ci) => {
          if (ci.id != null) groupedConnIds.add(ci.id);
        })
      );
      connectionGroups
        .slice()
        .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
        .forEach((g) => {
          // 与当前可访问连接取交集：权限过滤或搜索后不在列表内的连接不展示，空分组隐藏
          const list = (g.connections || [])
            .map((ci) => connById.get(ci.id))
            .filter((c): c is ConnectionConfig => c != null);
          if (list.length === 0) return;
          treeData.push(buildGroupNode(`group-${g.id ?? g.name}`, g.name, list));
        });
      const ungrouped = filtered.filter((c) => c.id == null || !groupedConnIds.has(c.id));
      if (ungrouped.length > 0) {
        treeData.push(buildGroupNode('group-ungrouped', '未分组', ungrouped));
      }
      return { treeData, parentKeys };
    },
    [connections, connectionGroups]
  );

  const connectionTreeData = useMemo(
    () => buildConnectionTree(connectionSearch).treeData,
    [buildConnectionTree, connectionSearch]
  );

  // 连接与分组加载完成后默认展开分组及类型节点（不受搜索关键字影响）；
  // 仅自动展开「新出现」的父级 key：连接与分组两个异步请求先后返回触发重跑时，
  // 保留用户已手动折叠的节点
  const autoExpandedParentKeysRef = useRef<Set<React.Key>>(new Set());
  useEffect(() => {
    if (connections.length === 0) return;
    const parentKeys = buildConnectionTree('').parentKeys;
    const seen = autoExpandedParentKeysRef.current;
    const freshKeys = parentKeys.filter((k) => !seen.has(k));
    if (freshKeys.length === 0) return;
    freshKeys.forEach((k) => seen.add(k));
    setConnectionExpandedKeys((prev) => Array.from(new Set([...prev, ...freshKeys])));
  }, [connections, buildConnectionTree]);

  // 选中连接对应的全部树节点 key（同一连接可能同时出现在多个分组下）
  const connectionSelectedKeys = useMemo(() => {
    if (selectedConnectionId == null) return [];
    const suffix = `-${selectedConnectionId}`;
    const keys: React.Key[] = [];
    const walk = (nodes: DataNode[]) => {
      nodes.forEach((n) => {
        const k = String(n.key);
        if (k.startsWith('conn-') && k.endsWith(suffix)) keys.push(n.key);
        if (n.children) walk(n.children);
      });
    };
    walk(connectionTreeData);
    return keys;
  }, [connectionTreeData, selectedConnectionId]);

  // @AI-Begin K2fH3 20261016 Claude Code
  // 连接信息条「切换连接」下拉选项：按分组聚合（同一连接只出现在其首个分组），支持按名称/主机/库搜索
  const connectionSwitchOptions = useMemo(() => {
    const connById = new Map<number, ConnectionConfig>();
    connections.forEach((c) => {
      if (c.id != null) connById.set(c.id, c);
    });
    const assigned = new Set<number>();
    const makeOption = (c: ConnectionConfig) => ({
      value: c.id as number,
      searchText: `${c.name || ''} ${c.host || ''} ${c.database || ''}`.toLowerCase(),
      displayLabel: c.name,
      label: (
        <span>
          <DatabaseTypeIcon type={c.databaseType} /> {c.name}
          <span style={{ color: '#999', fontSize: 12, marginLeft: 8 }}>
            {c.host}:{c.port}/{c.database}
          </span>
        </span>
      ),
    });
    const groups = connectionGroups
      .slice()
      .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
      .map((g) => {
        const options = (g.connections || [])
          .map((ci) => connById.get(ci.id))
          .filter((c): c is ConnectionConfig => c != null && !assigned.has(c.id as number))
          .map((c) => {
            assigned.add(c.id as number);
            return makeOption(c);
          });
        return { label: g.name, options };
      })
      .filter((g) => g.options.length > 0);
    const ungrouped = connections
      .filter((c) => c.id != null && !assigned.has(c.id))
      .map(makeOption);
    if (ungrouped.length > 0) groups.push({ label: '未分组', options: ungrouped });
    return groups;
  }, [connections, connectionGroups]);
  // @AI-End K2fH3 20261016 Claude Code

  // 仅连接叶子节点参与选中；分组/类型节点 selectable=false，此处再兜底校验
  const handleConnectionTreeSelect = (keys: React.Key[]) => {
    const key = keys[0];
    if (key == null) return;
    const k = String(key);
    if (!k.startsWith('conn-')) return;
    const id = Number(k.slice(k.lastIndexOf('-') + 1));
    if (!Number.isNaN(id)) {
      setSelectedConnectionId(id);
    }
  };
  // @AI-End R7tY5 20260922 Claude Code

  // @AI-Begin wN2qV 20260626 Claude
  const sqlExecuteContent = (
    <div style={{ display: 'flex', gap: 12, alignItems: 'flex-start' }}>
      {/* @AI-Begin M9nO0 20260813 Claude */}
      {/* 左侧连接树：按「分组 → 数据库类型 → 连接」展示（组内类型单一时省略类型层），替换原「选择连接」下拉框 */}
      <Card style={{ width: 240, flexShrink: 0 }}>
        <Input
          allowClear
          prefix={<SearchOutlined />}
          placeholder="搜索连接"
          value={connectionSearch}
          onChange={(e) => setConnectionSearch(e.target.value)}
          style={{ marginBottom: 12 }}
        />
        {/* @AI-Begin U2iO9 20260922 Claude Code */}
        <Tree
          showLine
          blockNode
          expandedKeys={connectionExpandedKeys}
          onExpand={(keys) => setConnectionExpandedKeys(keys)}
          selectedKeys={connectionSelectedKeys}
          onSelect={handleConnectionTreeSelect}
          treeData={connectionTreeData}
          // @AI-Begin t9Rw5 20261016 Claude Code
          // 连接叶子节点通过 titleRender 包裹右键菜单（跳转数据库对象 / 查看连接信息）
          titleRender={renderConnectionTreeTitle}
          // @AI-End t9Rw5 20261016 Claude Code
        />
        {/* @AI-End U2iO9 20260922 Claude Code */}
      </Card>
      {/* @AI-End M9nO0 20260813 Claude */}
      <div style={{ flex: 1, minWidth: 0 }}>
      {/* @AI-Begin Qj5kL 20260813 Claude */}
      {/* 多查询页签：切换/新建/关闭查询页签；真实内容仍由下方编辑器卡片与结果卡片渲染 */}
      <Tabs
        type="editable-card"
        size="small"
        activeKey={activeQueryTabId}
        onChange={switchTab}
        onEdit={handleTabEdit}
        hideAdd={false}
        style={{ marginBottom: 4 }}
        items={queryTabs.map((t) => ({
          key: t.id,
          // @AI-Begin M4gI5 20261016 Claude Code
          // 页签标题追加所属连接名与执行中转圈，便于多页签辨识
          label: (
            <span style={{ display: 'inline-flex', flexDirection: 'column', lineHeight: 1.15, padding: '2px 0' }}>
              <span>
                {t.title}
                {loadingTabs[t.id] && <LoadingOutlined style={{ marginLeft: 6, fontSize: 11 }} />}
              </span>
              {t.connectionId != null && (
                <span
                  style={{
                    fontSize: 11,
                    color: '#999',
                    maxWidth: 110,
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    whiteSpace: 'nowrap',
                  }}
                >
                  {connections.find((c) => c.id === t.connectionId)?.name || ''}
                </span>
              )}
            </span>
          ),
          // @AI-End M4gI5 20261016 Claude Code
          children: null,
        }))}
      />
      {/* @AI-End Qj5kL 20260813 Claude */}
      {/* @AI-Begin P6hJ7 20261016 Claude Code */}
      {/* 当前连接信息条：展示当前页签连接的关键信息（非敏感字段），可随时切换连接或查看详情 */}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 12,
          padding: '6px 12px',
          marginBottom: 8,
          background: '#fafafa',
          border: '1px solid #f0f0f0',
          borderRadius: 6,
        }}
      >
        <Space size={8} style={{ minWidth: 0, flex: 1 }}>
          {selectedConnection ? (
            <>
              <DatabaseTypeIcon type={selectedConnection.databaseType} />
              {/* @AI-Begin F0gH2 20261016 Claude Code */}
              {/* 连接名与地址均限制最大宽度并省略号截断，避免长文本把右侧切换控件挤出 */}
              <span
                style={{
                  fontWeight: 600,
                  display: 'inline-block',
                  maxWidth: 220,
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap',
                  verticalAlign: 'middle',
                }}
              >
                {selectedConnection.name}
              </span>
              <span
                style={{
                  color: '#999',
                  fontSize: 12,
                  display: 'inline-block',
                  maxWidth: 360,
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap',
                  verticalAlign: 'middle',
                }}
              >
                {selectedConnection.host}:{selectedConnection.port}/{selectedConnection.database}
                {selectedConnection.schema ? ` · ${selectedConnection.schema}` : ''}
              </span>
              {/* @AI-End F0gH2 20261016 Claude Code */}
              <Tag
                color={ENV_TAG_COLORS[selectedConnection.env || 'DEV'] || 'default'}
                style={{ marginInlineEnd: 0 }}
              >
                {selectedConnection.env || 'DEV'}
              </Tag>
              {(selectedConnection.writeProtection || 'NONE') !== 'NONE' && (
                <Tag
                  color={selectedConnection.writeProtection === 'READ_ONLY' ? 'red' : 'orange'}
                  style={{ marginInlineEnd: 0 }}
                >
                  {selectedConnection.writeProtection === 'READ_ONLY' ? '只读' : '执行确认'}
                </Tag>
              )}
            </>
          ) : (
            <span style={{ color: '#999' }}>未选择连接，请在左侧连接树或右侧下拉中选择</span>
          )}
        </Space>
        <Space size={8} style={{ flexShrink: 0 }}>
          <Select
            showSearch
            size="small"
            style={{ width: 240 }}
            placeholder="切换连接"
            value={selectedConnectionId ?? undefined}
            onChange={(v: number) => setSelectedConnectionId(v)}
            optionFilterProp="searchText"
            optionLabelProp="displayLabel"
            popupMatchSelectWidth={360}
            options={connectionSwitchOptions}
          />
          <Tooltip title="查看连接信息">
            <Button
              size="small"
              icon={<InfoCircleOutlined />}
              disabled={!selectedConnection}
              onClick={() => openConnectionInfo(selectedConnection ?? null)}
            />
          </Tooltip>
        </Space>
      </div>
      {/* @AI-End P6hJ7 20261016 Claude Code */}
      <Card style={{ marginBottom: 8 }} bodyStyle={{ padding: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }} size="small">
          <Space>
            {/* @AI-Begin M6qS0 20260706 Claude */}
            <Button
              type="primary"
              icon={<PlayCircleOutlined />}
              onClick={handleExecute}
              loading={loading}
            >
              执行
            </Button>
            {/* @AI-End M6qS0 20260706 Claude */}
            <Button
              icon={<RobotOutlined />}
              onClick={handleOpenGenerationModal}
              loading={generationLoading}
              disabled={!sqlGenerationAvailable || !selectedConnectionId}
              title={
                !sqlGenerationAvailable ? 'AI生成SQL功能已禁用' : '根据自然语言生成SQL'
              }
            >
              AI生成SQL
            </Button>
            <Button
              icon={<ThunderboltOutlined />}
              onClick={handleOptimizeSQL}
              loading={optimizationLoading}
              disabled={!sqlOptimizationAvailable || !selectedConnectionId || !sql.trim()}
              title={
                !sqlOptimizationAvailable ? 'AI SQL优化功能已禁用' : 'AI SQL优化建议'
              }
            >
              SQL优化
            </Button>
            {/* @AI-Begin Xp8eU 20260814 Claude */}
            <Button
              icon={<PartitionOutlined />}
              onClick={handleExplainPlan}
              disabled={!selectedConnectionId || !sql.trim()}
              title="查看当前 SQL 的执行计划"
            >
              执行计划
            </Button>
            {/* @AI-End Xp8eU 20260814 Claude */}
            {/* @AI-Begin rT9wQ 20260824 Claude */}
            {/* 已移除安全审计、数据洞察按钮 */}
            {/* @AI-End rT9wQ 20260824 Claude */}
            <Button
              icon={<CommentOutlined />}
              // @AI-Begin Qe7vB 20261015 Claude Code
              // 改为唤起全局悬浮 AI 小助手并预填当前连接（旧右侧 Drawer 已删除）
              onClick={() => openAssistant(selectedConnectionId)}
              // @AI-End Qe7vB 20261015 Claude Code
              disabled={!chatAvailable || !selectedConnectionId}
              title={!chatAvailable ? 'AI 智能体已禁用' : '打开 AI 小助手'}
            >
              AI助手
            </Button>
            {/* @AI-Begin Fx3Tn 20260626 Claude */}
            <Dropdown
              trigger={['click']}
              onOpenChange={(open) => { if (open) loadSnippets(); }}
              menu={{
                items: snippets.length === 0
                  ? [{ key: 'empty', label: <span style={{ color: '#999' }}>暂无收藏</span>, disabled: true }]
                  : snippets.map((s) => ({
                      key: String(s.id),
                      label: <Tooltip title={s.content} placement="right"><span>{s.name}</span></Tooltip>,
                    })) as MenuProps['items'],
                onClick: ({ key }) => {
                  const s = snippets.find((x) => String(x.id) === key);
                  if (s) { setSql(s.content); message.success(`已应用：${s.name}`); }
                },
              }}
            >
              <Button icon={<StarOutlined />}>我的收藏</Button>
            </Dropdown>
            {/* @AI-End Fx3Tn 20260626 Claude */}
            {selectedConnection?.databaseType === 'redis' && (
              <>
                <span>数据库:</span>
                <Select
                  style={{ width: 120 }}
                  value={redisDatabase}
                  onChange={setRedisDatabase}
                >
                  {Array.from({ length: 16 }, (_, i) => (
                    <Select.Option key={i} value={i}>
                      DB {i}
                    </Select.Option>
                  ))}
                </Select>
              </>
            )}
            {selectedConnection?.databaseType !== 'redis' && canExecuteUpdate && (
              <>
                <span>自动提交:</span>
                <Switch checked={autoCommit} onChange={handleAutoCommitChange} />
                {!autoCommit && (
                  <>
                    {/* @AI-Begin M9kPw 20260807 WorkBuddy */}
                    {/* 存在未提交事务时按钮置红（danger），并用 Tooltip 提示及时提交/回滚；title 为空时 antd 不展示气泡 */}
                    <Tooltip title={hasUncommitted ? '存在未提交事务，请及时提交或回滚' : undefined}>
                      <Button danger={hasUncommitted} icon={<CheckCircleOutlined />} onClick={handleCommit}>
                        提交
                      </Button>
                    </Tooltip>
                    <Tooltip title={hasUncommitted ? '存在未提交事务，请及时提交或回滚' : undefined}>
                      <Button danger={hasUncommitted} icon={<RollbackOutlined />} onClick={handleRollback}>
                        回滚
                      </Button>
                    </Tooltip>
                    {/* @AI-End M9kPw 20260807 WorkBuddy */}
                  </>
                )}
              </>
            )}
          </Space>
          {/* @AI-Begin PD001 20260626 Claude */}
          {selectedConnection?.env === 'PROD' && (
            <Alert
              type="error"
              showIcon
              banner
              message={`⚠️ 生产环境连接：${selectedConnection.name}，请谨慎操作，误操作将直接影响线上数据！`}
            />
          )}
          {/* @AI-End PD001 20260626 Claude */}
          <SqlEditor
            value={sql}
            onChange={setSql}
            connectionId={selectedConnectionId}
            connection={selectedConnection}
            height="140px"
            placeholder="请输入SQL语句（支持多个SQL，用分号分隔；选中文本可只执行选中的SQL）..."
            onSelectionChange={setSelectedSqlText}
            // @AI-Begin R4tY8 20261016 Claude Code
            // 编辑器右键菜单/Ctrl+单击表名视图名时查看 DDL
            onViewDdl={handleViewObjectDdl}
            // @AI-End R4tY8 20261016 Claude Code
          />
        </Space>
      </Card>

      {queryResults.length > 0 && (
        <Card bodyStyle={{ padding: 16 }}>
          <Tabs
            activeKey={activeTab}
            onChange={setActiveTab}
            type="card"
            items={queryResults.map((item, index) => {
              const tabKey = String(index);
              const queryResult = item.result;
              const error = item.error;
              const searchText = searchTexts[tabKey] || '';
              const currentFilteredRecords = filteredRecords[tabKey] || [];
              const currentPagination = localPagination[tabKey] || { current: 1, pageSize: 20 };
              const currentSelectedColumns = selectedColumns[tabKey] || [];
              const columns = getColumns(queryResult, tabKey, item.sql);
              // @AI-Begin A8tN3 20261218 Claude Code
              // 横向滚动宽度取当前可见列宽总和（含行选择列），不再固定 max-content
              const resultTableScrollX = columns.length > 0
                ? calculateResultTableScrollX(columns.map((column) => column.width), canExecuteUpdate)
                : 'max-content';
              // @AI-End A8tN3 20261218 Claude Code

              return {
                key: tabKey,
                label: (
                  <span>
                    查询 {index + 1}
                    {error ? (
                      <Tag color="red" style={{ marginLeft: 8 }}>失败</Tag>
                    ) : queryResult ? (
                      <Tag color="green" style={{ marginLeft: 8 }}>成功</Tag>
                    ) : null}
                  </span>
                ),
                children: error ? (
                  <div style={{ padding: '20px', textAlign: 'center' }}>
                    <Tag color="red" style={{ fontSize: '14px', padding: '8px 16px' }}>
                      执行失败: {error}
                    </Tag>
                    <div style={{ marginTop: '16px', color: '#666', fontSize: '12px', maxWidth: '700px', margin: '16px auto 0' }}>
                      <div style={{ marginBottom: '8px', fontWeight: 500 }}>执行的SQL:</div>
                      <div style={{
                        background: '#f5f5f5',
                        padding: '8px 12px',
                        borderRadius: '4px',
                        textAlign: 'left',
                        wordBreak: 'break-all',
                        fontFamily: 'monospace',
                        fontSize: '12px',
                      }}>
                        {item.sql}
                      </div>
                    </div>
                    {aiEnabled && (
                      <div style={{ marginTop: '16px' }}>
                        <Button
                          type="primary"
                          icon={<RobotOutlined />}
                          onClick={() => handleFixSQLError(item.sql, error || '')}
                          style={{ marginRight: 8 }}
                        >
                          AI修复
                        </Button>
                      </div>
                    )}
                  </div>
                ) : queryResult ? (
                  (() => {
                    const firstRecord = queryResult.records?.[0];
                    // 检测是否是更新操作结果（UPDATE_RESULT）
                    if (firstRecord && (firstRecord as any).__type === 'UPDATE_RESULT') {
                      const updateResult = firstRecord as any;
                      return (
                        <div style={{ padding: '24px', textAlign: 'center' }}>
                          <div style={{
                            background: '#f6ffed',
                            border: '1px solid #b7eb8f',
                            borderRadius: '4px',
                            padding: '20px 40px',
                            display: 'inline-block',
                          }}>
                            <div style={{ fontSize: '32px', fontWeight: 600, color: '#52c41a', marginBottom: '8px' }}>
                              {updateResult.__affectedRows}
                            </div>
                            <div style={{ fontSize: '14px', color: '#52c41a' }}>
                              影响行数
                            </div>
                          </div>
                          <div style={{ marginTop: '16px', color: '#666', fontSize: '12px', maxWidth: '600px', margin: '16px auto 0' }}>
                            <div style={{ marginBottom: '8px', fontWeight: 500 }}>执行的SQL:</div>
                            <div style={{
                              background: '#f5f5f5',
                              padding: '8px 12px',
                              borderRadius: '4px',
                              textAlign: 'left',
                              wordBreak: 'break-all',
                              fontFamily: 'monospace',
                              fontSize: '12px',
                            }}>
                              {item.sql}
                            </div>
                          </div>
                        </div>
                      );
                    }
                    // 正常SELECT结果渲染
                    // @AI-Begin Mn8oP 20260813 Claude
                    // 计算当前页展示的数据行，用于 dataSource 与按行数决定滚动高度
                    const tableData = (() => {
                      const data = searchText.trim()
                        ? currentFilteredRecords.slice(
                            (currentPagination.current - 1) * currentPagination.pageSize,
                            currentPagination.current * currentPagination.pageSize
                          )
                        : currentFilteredRecords;
                      // 如果只有一行且所有值都是null，说明是占位行，返回空数组以显示表头但不显示数据行
                      if (data.length === 1) {
                        const firstRow = data[0];
                        const allNull = Object.values(firstRow).every(val => val === null || val === undefined);
                        if (allNull) {
                          return [];
                        }
                      }
                      return data;
                    })();
                    // @AI-End Mn8oP 20260813 Claude
                    // @AI-Begin F4uP6 20261204 Claude Code
                    const selectedCount = selectedRecordsByTab[tabKey]?.rows.length || 0;
                    // 列计数排除隐藏的 ROWID
                    const visibleColumnCount = queryResult.records?.[0]
                      ? Object.keys(queryResult.records[0]).filter((key) => !isRowidColumn(key)).length
                      : 0;
                    // @AI-End F4uP6 20261204 Claude Code
                    return (
                      <React.Fragment>
                    {/* @AI-Begin kV2xS 20260824 Claude */}
                    {/* 使用 flex 布局替代 float，防止右侧操作按钮溢出左侧连接树区域 */}
                    <div style={{ marginBottom: 16, display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
                      <Space style={{ flexShrink: 0 }}>
                        <Tag color="blue">
                          共 {queryResult.total} 条记录
                          {searchText && (
                            <span style={{ marginLeft: 8 }}>
                              (筛选后: {currentFilteredRecords.length} 条)
                            </span>
                          )}
                        </Tag>
                        {queryResult?.records?.[0] && (
                          <Tag color="green">
                            {/* @AI-Begin A9wT2 20261204 Claude Code */}
                            {currentSelectedColumns.length > 0
                              ? `${columns.length} / ${visibleColumnCount} 列`
                              : `${visibleColumnCount} 列`}
                            {/* @AI-End A9wT2 20261204 Claude Code */}
                          </Tag>
                        )}
                      </Space>
                      <Space style={{ flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                    {/* @AI-End kV2xS 20260824 Claude */}
                        <Button
                          icon={<BarChartOutlined />}
                          onClick={() => handleAnalyzeQueryResult(queryResult, item.sql)}
                          disabled={!queryAnalysisAvailable}
                          title={!queryAnalysisAvailable ? "AI查询分析功能已禁用" : "AI查询结果分析"}
                        >
                          数据分析
                        </Button>
                        {/* @AI-Begin R6nQ1 20261204 Claude Code */}
                        <Button
                          danger
                          disabled={!canExecuteUpdate || selectedCount === 0}
                          onClick={() => handleDeleteSelected(tabKey, item.sql)}
                        >
                          删除选中({selectedCount})
                        </Button>
                        {/* @AI-End R6nQ1 20261204 Claude Code */}
                        <Button
                          icon={<CopyOutlined />}
                          onClick={handleCopyAsJson}
                          title="复制当前页数据为JSON格式"
                        >
                          复制为JSON
                        </Button>
                        <Button
                          icon={<CopyOutlined />}
                          onClick={handleCopyAsInsert}
                          title="复制当前页数据为INSERT语句"
                        >
                          复制为INSERT
                        </Button>
                        <Select
                          mode="multiple"
                          placeholder="选择要显示的列..."
                          value={currentSelectedColumns}
                          onChange={(value) => {
                            setSelectedColumns(prev => ({ ...prev, [tabKey]: value }));
                          }}
                          allowClear
                          style={{ width: 300 }}
                          maxTagCount="responsive"
                          showSearch
                          filterOption={(input, option) =>
                            String(option?.label ?? '').toLowerCase().includes(input.toLowerCase())
                          }
                        >
                          {queryResult?.records?.[0] &&
                            Object.keys(queryResult.records[0])
                              // @AI-Begin C8kH5 20261204 Claude Code
                              .filter((key) => !isRowidColumn(key))
                              // @AI-End C8kH5 20261204 Claude Code
                              .map((key) => (
                                <Select.Option key={key} value={key} label={key}>
                                  {key}
                                </Select.Option>
                              ))}
                        </Select>
                        <Input
                          placeholder="搜索字段值..."
                          prefix={<SearchOutlined />}
                          value={searchText}
                          onChange={(e) => {
                            // @AI-Begin X4mD7 20261204 Claude Code
                            // 筛选后行集合变化，清空选中避免误删
                            clearSelectedRecords(tabKey);
                            // @AI-End X4mD7 20261204 Claude Code
                            setSearchTexts(prev => ({ ...prev, [tabKey]: e.target.value }));
                          }}
                          allowClear
                          style={{ width: 250 }}
                        />
                        <Dropdown
                          overlay={
                            <Menu>
                              <Menu.SubMenu key="currentPage" title="导出当前页">
                                <Menu.Item key="EXCEL_CURRENT" icon={<DownloadOutlined />} onClick={() => handleExport('EXCEL', 'CURRENT_PAGE')}>
                                  导出为Excel
                                </Menu.Item>
                                <Menu.Item key="JSON_CURRENT" icon={<DownloadOutlined />} onClick={() => handleExport('JSON', 'CURRENT_PAGE')}>
                                  导出为JSON
                                </Menu.Item>
                                <Menu.Divider />
                                <Menu.Item key="INSERT_CURRENT" icon={<DownloadOutlined />} onClick={() => handleExport('INSERT', 'CURRENT_PAGE')}>
                                  导出为INSERT SQL
                                </Menu.Item>
                                <Menu.Item key="UPDATE_CURRENT" icon={<DownloadOutlined />} onClick={() => handleExport('UPDATE', 'CURRENT_PAGE')}>
                                  导出为UPDATE SQL
                                </Menu.Item>
                              </Menu.SubMenu>
                              <Menu.SubMenu key="all" title="导出所有数据">
                                <Menu.Item key="EXCEL_ALL" icon={<DownloadOutlined />} onClick={() => handleExport('EXCEL', 'ALL')}>
                                  导出为Excel（分片导出）
                                </Menu.Item>
                                <Menu.Item key="JSON_ALL" icon={<DownloadOutlined />} onClick={() => handleExport('JSON', 'ALL')}>
                                  导出为JSON（分片导出）
                                </Menu.Item>
                                <Menu.Divider />
                                <Menu.Item key="INSERT_ALL" icon={<DownloadOutlined />} onClick={() => handleExport('INSERT', 'ALL')}>
                                  导出为INSERT SQL（分片导出）
                                </Menu.Item>
                                <Menu.Item key="UPDATE_ALL" icon={<DownloadOutlined />} onClick={() => handleExport('UPDATE', 'ALL')}>
                                  导出为UPDATE SQL（分片导出）
                                </Menu.Item>
                              </Menu.SubMenu>
                            </Menu>
                          }
                          trigger={['click']}
                        >
                          <Button 
                            icon={<DownloadOutlined />} 
                            loading={exportLoading}
                            disabled={exportLoading}
                          >
                            导出
                          </Button>
                        </Dropdown>
                      </Space>
                    </div>
                    <div ref={tableContainerRef}>
                      <Table
                        columns={columns}
                        // @AI-Begin B4wP9 20261218 Claude Code
                        components={RESULT_TABLE_COMPONENTS}
                        // @AI-End B4wP9 20261218 Claude Code
                        dataSource={tableData}
                        // @AI-Begin L2tG8 20261204 Claude Code
                        // 仅写权限用户可多选；选中行对象按页签保存，供 ROWID 删除使用
                        rowSelection={
                          canExecuteUpdate
                            ? {
                                selectedRowKeys: selectedRecordsByTab[tabKey]?.keys || [],
                                onChange: (keys: React.Key[], rows: Record<string, any>[]) =>
                                  setSelectedRecordsByTab((prev) => ({
                                    ...prev,
                                    [tabKey]: { keys, rows },
                                  })),
                              }
                            : undefined
                        }
                        // @AI-End L2tG8 20261204 Claude Code
                        locale={{
                          emptyText: queryResult.total === 0 ? '查询结果为空' : '暂无数据'
                        }}
                        rowKey={(record, index) => {
                          // @AI-Begin R8xQ2 20261204 Claude Code
                          // 优先用 ROWID 作为行标识：前端列排序后 index 会变，用定位列避免选中态错位
                          const rowid = getRowidValue(record);
                          if (rowid !== undefined) {
                            return rowid;
                          }
                          // @AI-End R8xQ2 20261204 Claude Code
                          return record.key !== undefined ? String(record.key) : String(index);
                        }}
                        pagination={
                          searchText.trim()
                            ? {
                                current: currentPagination.current,
                                pageSize: currentPagination.pageSize,
                                total: currentFilteredRecords.length,
                                showSizeChanger: true,
                                showQuickJumper: true,
                                showTotal: (total, range) =>
                                  `第 ${range[0]}-${range[1]} 条，共 ${total} 条（筛选后）`,
                                pageSizeOptions: ['10', '20', '50', '100', '200'],
                                onChange: (page, pageSize) => {
                                  // @AI-Begin N4qC8 20261204 Claude Code
                                  // 本地筛选分页换页同样清空选中，避免按旧行号误删
                                  clearSelectedRecords(tabKey);
                                  // @AI-End N4qC8 20261204 Claude Code
                                  setLocalPagination(prev => ({ ...prev, [tabKey]: { current: page, pageSize } }));
                                },
                                onShowSizeChange: (page, pageSize) => {
                                  // @AI-Begin P5tD2 20261204 Claude Code
                                  clearSelectedRecords(tabKey);
                                  // @AI-End P5tD2 20261204 Claude Code
                                  setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize } }));
                                },
                              }
                            : {
                                current: queryResult.current,
                                pageSize: queryResult.size,
                                total: queryResult.total,
                                showSizeChanger: true,
                                showQuickJumper: true,
                                showTotal: (total, range) =>
                                  `第 ${range[0]}-${range[1]} 条，共 ${total} 条`,
                                pageSizeOptions: ['10', '20', '50', '100', '200'],
                                onChange: (page, pageSize) => {
                                  handlePageChange(page, pageSize, tabKey);
                                },
                                onShowSizeChange: (page, pageSize) => {
                                  handlePageChange(page, pageSize, tabKey);
                                },
                              }
                        }
                        // @AI-Begin C9kL2 20261218 Claude Code
                        scroll={{ x: resultTableScrollX, y: tableData.length > RESULT_TABLE_MAX_ROWS ? RESULT_TABLE_MAX_ROWS * RESULT_TABLE_ROW_HEIGHT : undefined }}
                        // @AI-End C9kL2 20261218 Claude Code
                        size="small"
                        bordered
                        // @AI-Begin D3mQ7 20261218 Claude Code
                        className={columns.length > 0 ? 'query-result-table query-result-table--resizable' : 'query-result-table'}
                        // @AI-End D3mQ7 20261218 Claude Code
                        onRow={(record) => ({
                          onDoubleClick: canExecuteUpdate ? () => handleEdit(record) : undefined,
                          style: { cursor: canExecuteUpdate ? 'pointer' : 'default' },
                        })}
                        style={{
                          fontSize: '11px',
                        }}
                      />
                    </div>
                    </React.Fragment>
                    );
                    })()
                ) : null,
              };
            })}
          />
        </Card>
      )}

      <Modal
        title="编辑记录"
        open={editModalVisible}
        onOk={handleSaveEdit}
        onCancel={() => setEditModalVisible(false)}
        width={600}
      >
        {/* @AI-Begin Jd7Kp 20261207 Claude Code */}
        <div style={{ maxHeight: '60vh', overflowY: 'auto', paddingRight: 8 }}>
          {/* @AI-End Jd7Kp 20261207 Claude Code */}
        <Form form={form} layout="vertical">
          {editingRecord &&
            Object.keys(editingRecord)
              // @AI-Begin B1qN9 20261204 Claude Code
              // 排除行号"RN"与内部定位列 ROWID
              .filter((key) => key.toUpperCase() !== 'RN' && !isRowidColumn(key))
              // @AI-End B1qN9 20261204 Claude Code
              .map((key) => (
                <Form.Item key={key} name={key} label={key}>
                  <Input />
                </Form.Item>
              ))}
        </Form>
        {/* @AI-Begin Wf4Nc 20261207 Claude Code */}
        </div>
        {/* @AI-End Wf4Nc 20261207 Claude Code */}
      </Modal>

      <Modal
        title="AI生成SQL"
        open={generationModalVisible}
        onCancel={handleCloseGenerationModal}
        width={820}
        destroyOnClose
        footer={[
          <Button key="close" onClick={handleCloseGenerationModal}>
            关闭
          </Button>,
          <Button
            key="generate"
            type="primary"
            loading={generationLoading}
            onClick={handleExecuteSqlGeneration}
            disabled={!sqlGenerationAvailable}
          >
            生成SQL
          </Button>,
        ]}
      >
        {!sqlGenerationAvailable && (
          <Alert
            message="AI生成SQL功能已禁用"
            description="请联系管理员启用该功能后再使用此能力。"
            type="warning"
            showIcon
            style={{ marginBottom: 16 }}
          />
        )}
        <Form form={generationForm} layout="vertical">
          <Form.Item
            label="业务需求描述"
            name="requirement"
            rules={[{ required: true, message: '请输入要生成的SQL需求描述' }]}
          >
            <TextArea rows={4} placeholder="例如：查询最近30天内金额超过1000元的订单及客户信息" />
          </Form.Item>
          <Form.Item label="期望SQL类型" name="resultType">
            <Select placeholder="默认由AI判断">
              <Select.Option value="SELECT">SELECT</Select.Option>
              <Select.Option value="INSERT">INSERT</Select.Option>
              <Select.Option value="UPDATE">UPDATE</Select.Option>
              <Select.Option value="DELETE">DELETE</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item label="优先表/视图" name="preferredTables">
            <Select
              mode="tags"
              placeholder="可输入希望使用的表名，按回车确认"
              tokenSeparators={[',', ';', ' ']}
            />
          </Form.Item>
          <Form.Item label="最大返回行数" name="limit">
            <InputNumber min={1} style={{ width: '100%' }} placeholder="例如100" />
          </Form.Item>
          <Form.Item
            label="需要详细解释"
            name="includeExplanation"
            valuePropName="checked"
          >
            <Switch />
          </Form.Item>
          <Form.Item label="补充业务上下文" name="businessContext">
            <TextArea rows={3} placeholder="可选：提供业务背景、过滤条件、输出要求等" />
          </Form.Item>
        </Form>

        {generationError && (
          <Alert
            message="SQL生成失败"
            description={generationError}
            type="error"
            showIcon
            style={{ marginBottom: 16 }}
          />
        )}

        {generationLoading && !generationResult && (
          <div style={{ textAlign: 'center', padding: '24px 0' }}>
            <Spin />
            <div style={{ marginTop: 8 }}>正在根据需求生成SQL...</div>
          </div>
        )}

        {generationResult && (
          <div style={{ marginTop: 16 }}>
            <Text strong style={{ fontSize: 16 }}>
              生成的SQL
            </Text>
            <pre
              style={{
                background: '#f6f8fa',
                padding: '12px',
                borderRadius: 4,
                marginTop: 12,
                whiteSpace: 'pre-wrap',
                wordBreak: 'break-word',
                maxHeight: 240,
                overflow: 'auto',
              }}
            >
              {generationResult.generatedSql || 'AI暂未返回SQL，请重新生成。'}
            </pre>
            <Space style={{ marginTop: 12 }}>
              <Button
                type="primary"
                onClick={() => handleApplyGeneratedSql(generationResult.generatedSql)}
              >
                应用到编辑器
              </Button>
              <Button
                icon={<CopyOutlined />}
                onClick={() => handleCopyGeneratedSql(generationResult.generatedSql)}
              >
                复制SQL
              </Button>
            </Space>

            {generationResult.explanation && (
              <div style={{ marginTop: 16 }}>
                <Text strong>用途说明：</Text>
                <div style={{ marginTop: 8 }}>{generationResult.explanation}</div>
              </div>
            )}

            {generationResult.reasoningSteps && generationResult.reasoningSteps.length > 0 && (
              <div style={{ marginTop: 16 }}>
                <Text strong>推理步骤：</Text>
                <List
                  size="small"
                  dataSource={generationResult.reasoningSteps}
                  renderItem={(item, index) => (
                    <List.Item>
                      <span style={{ marginRight: 8 }}>{index + 1}.</span>
                      <span>{item}</span>
                    </List.Item>
                  )}
                />
              </div>
            )}

            <Space size="large" style={{ marginTop: 16, flexWrap: 'wrap' }}>
              {generationResult.tables && generationResult.tables.length > 0 && (
                <div>
                  <Text strong>涉及表：</Text>
                  <Space wrap style={{ marginTop: 8 }}>
                    {generationResult.tables.map((table) => (
                      <Tag key={table} color="blue">
                        {table}
                      </Tag>
                    ))}
                  </Space>
                </div>
              )}
              {generationResult.parameters && generationResult.parameters.length > 0 && (
                <div>
                  <Text strong>参数提示：</Text>
                  <Space direction="vertical" size={4} style={{ marginTop: 8 }}>
                    {generationResult.parameters.map((param) => (
                      <Tag key={param} color="purple">
                        {param}
                      </Tag>
                    ))}
                  </Space>
                </div>
              )}
            </Space>

            {generationResult.validationTips && generationResult.validationTips.length > 0 && (
              <div style={{ marginTop: 16 }}>
                <Text strong>执行建议：</Text>
                <List
                  size="small"
                  dataSource={generationResult.validationTips}
                  renderItem={(tip, index) => (
                    <List.Item>
                      <span style={{ marginRight: 8 }}>{index + 1}.</span>
                      <span>{tip}</span>
                    </List.Item>
                  )}
                />
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* SQL优化Modal */}
      <Modal
        title="SQL优化建议"
        open={optimizationModalVisible}
        onCancel={() => {
          setOptimizationModalVisible(false);
          setOptimizationResult(null);
          setOptimizationError(null);
          setLastOptimizationRequest(null);
        }}
        footer={[
          <Button key="close" onClick={() => {
            setOptimizationModalVisible(false);
            setOptimizationResult(null);
            setOptimizationError(null);
            setLastOptimizationRequest(null);
          }}>
            关闭
          </Button>,
          optimizationResult?.optimizedSql && (
            <Button
              key="apply"
              type="primary"
              onClick={() => {
                if (optimizationResult?.optimizedSql) {
                  // 添加注释标记，然后替换编辑器内容
                  const commentedSql = `-- 【AI优化后的SQL - 请确认后执行】\n${optimizationResult.optimizedSql.trim()}`;
                  setSql(commentedSql);
                  setOptimizationModalVisible(false);
                  message.success('已将优化后的SQL写入编辑器（已添加注释标记）');
                }
              }}
            >
              应用优化SQL
            </Button>
          ),
        ]}
        width={900}
        style={{ top: 20 }}
      >
        {optimizationLoading ? (
          <div style={{ textAlign: 'center', padding: '40px' }}>
            <Space direction="vertical" size="large">
              <div>正在分析SQL并生成优化建议...</div>
            </Space>
          </div>
        ) : optimizationResult ? (
          <div style={{ maxHeight: '70vh', overflowY: 'auto' }}>
            {/* 性能评估 */}
            {optimizationResult.estimatedPerformance && (
              <Alert
                message="性能评估"
                description={
                  <Descriptions column={1} size="small" bordered>
                    {optimizationResult.estimatedPerformance.currentCost && (
                      <Descriptions.Item label="当前成本">
                        {optimizationResult.estimatedPerformance.currentCost}
                      </Descriptions.Item>
                    )}
                    {optimizationResult.estimatedPerformance.optimizedCost && (
                      <Descriptions.Item label="优化后成本">
                        {optimizationResult.estimatedPerformance.optimizedCost}
                      </Descriptions.Item>
                    )}
                    {optimizationResult.estimatedPerformance.improvement && (
                      <Descriptions.Item label="性能提升">
                        <Text type="success" strong>
                          {optimizationResult.estimatedPerformance.improvement}
                        </Text>
                      </Descriptions.Item>
                    )}
                  </Descriptions>
                }
                type="info"
                showIcon
                style={{ marginBottom: 16 }}
              />
            )}

            {/* 优化建议 */}
            {optimizationResult.optimizationSuggestions && optimizationResult.optimizationSuggestions.length > 0 && (
              <div style={{ marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>优化建议 ({optimizationResult.optimizationSuggestions.length})</Text>
                <List
                  dataSource={optimizationResult.optimizationSuggestions}
                  renderItem={(item, index) => {
                    const severityColor = item.severity === 'HIGH' ? 'red' : item.severity === 'MEDIUM' ? 'orange' : 'blue';
                    return (
                      <List.Item key={index}>
                        <List.Item.Meta
                          title={
                            <Space>
                              <Tag color={severityColor}>{item.severity}</Tag>
                              <Tag>{item.type}</Tag>
                              <Text strong>{item.title}</Text>
                            </Space>
                          }
                          description={
                            <div>
                              <div style={{ marginBottom: 8 }}>{item.description}</div>
                              {item.location && (
                                <div style={{ marginBottom: 8 }}>
                                  <Text type="secondary">位置: {item.location}</Text>
                                </div>
                              )}
                              {item.impact && (
                                <div style={{ marginBottom: 8 }}>
                                  <Text type="secondary">影响: {item.impact}</Text>
                                </div>
                              )}
                              {item.suggestedIndex && (
                                <Alert
                                  message="建议创建索引"
                                  description={
                                    <Text code style={{ fontSize: 12 }}>
                                      {item.suggestedIndex}
                                    </Text>
                                  }
                                  type="warning"
                                  showIcon
                                  style={{ marginTop: 8 }}
                                />
                              )}
                              {item.suggestedSql && (
                                <Alert
                                  message="建议的SQL"
                                  description={
                                    <Text code style={{ fontSize: 12, whiteSpace: 'pre-wrap' }}>
                                      {item.suggestedSql}
                                    </Text>
                                  }
                                  type="info"
                                  showIcon
                                  style={{ marginTop: 8 }}
                                />
                              )}
                            </div>
                          }
                        />
                      </List.Item>
                    );
                  }}
                />
              </div>
            )}

            {/* 执行计划分析 */}
            {optimizationResult.executionPlanAnalysis && (
              <div style={{ marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>执行计划分析</Text>
                <Card size="small" style={{ marginTop: 8 }}>
                  <Text style={{ whiteSpace: 'pre-wrap' }}>
                    {optimizationResult.executionPlanAnalysis}
                  </Text>
                </Card>
              </div>
            )}

            {/* 优化后的SQL */}
            {/* @AI-Begin wL9fK 20260428 Qoder */}
            {optimizationResult.optimizedSql && (
              <div style={{ marginTop: 16 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
                  <Text strong style={{ fontSize: 16 }}>优化后的SQL</Text>
                  <Space>
                    <Button
                      size="small"
                      icon={<CopyOutlined />}
                      onClick={async () => {
                        const success = await copyToClipboard(optimizationResult.optimizedSql!);
                        if (success) {
                          message.success('已复制优化SQL到剪贴板');
                        } else {
                          message.error('复制失败，请手动复制');
                        }
                      }}
                    >
                      复制
                    </Button>
                    <Button
                      size="small"
                      type="primary"
                      onClick={() => {
                        const commentedSql = `-- 【AI优化后的SQL - 请确认后执行】\n${optimizationResult.optimizedSql!.trim()}`;
                        setSql(commentedSql);
                        setOptimizationModalVisible(false);
                        message.success('已将优化后的SQL写入编辑器（已添加注释标记）');
                      }}
                    >
                      应用到编辑器
                    </Button>
                  </Space>
                </div>
                <Card size="small" style={{ background: '#f6f8fa' }}>
                  <pre style={{ margin: 0, whiteSpace: 'pre-wrap', wordBreak: 'break-all', fontSize: 13, fontFamily: 'monospace' }}>
                    {optimizationResult.optimizedSql}
                  </pre>
                </Card>
              </div>
            )}
            {/* @AI-End wL9fK 20260428 Qoder */}

            {!optimizationResult.optimizationSuggestions?.length && 
             !optimizationResult.executionPlanAnalysis && 
             !optimizationResult.optimizedSql && (
              <Alert
                message="暂无优化建议"
                description="当前SQL已经是最优的，或者无法提供优化建议。"
                type="success"
                showIcon
              />
            )}
          </div>
        ) : optimizationError ? (
          <Result
            status="error"
            title="SQL优化失败"
            subTitle={optimizationError}
            extra={[
              <Button
                key="retry"
                type="primary"
                disabled={!lastOptimizationRequest}
                loading={optimizationLoading}
                onClick={() => lastOptimizationRequest && executeOptimization(lastOptimizationRequest)}
              >
                重试
              </Button>,
            ]}
          />
        ) : (
          <Result
            status="info"
            title="等待优化分析"
            subTitle="选择SQL后点击“SQL优化”即可生成优化建议。"
          />
        )}
      </Modal>

      {/* SQL错误分析与修复Modal */}
      <Modal
        title="SQL错误分析与修复"
        open={errorFixModalVisible}
        onCancel={() => {
          setErrorFixModalVisible(false);
          setErrorFixResult(null);
          setErrorFixError(null);
          setErrorFixPayload(null);
        }}
        footer={[
          <Button key="close" onClick={() => {
            setErrorFixModalVisible(false);
            setErrorFixResult(null);
            setErrorFixError(null);
            setErrorFixPayload(null);
          }}>
            关闭
          </Button>,
          errorFixResult?.fixedSql && (
            <Button
              key="apply"
              type="primary"
              onClick={() => handleApplyFixedSql(errorFixResult?.fixedSql || '')}
            >
              应用修复SQL到编辑器
            </Button>
          ),
        ]}
        width={900}
        style={{ top: 20 }}
      >
        {errorFixLoading ? (
          <div style={{ textAlign: 'center', padding: '40px' }}>
            <Space direction="vertical" size="large">
              <Spin />
              <div>正在分析SQL错误...</div>
            </Space>
          </div>
        ) : errorFixResult ? (
          <div style={{ maxHeight: '70vh', overflowY: 'auto' }}>
            {/* @AI-Begin Qq8Rx 20260721 Claude */}
            {/* AI思考过程 */}
            {errorFixResult.thoughtProcess && errorFixResult.thoughtProcess.length > 0 && (
              <div style={{ marginBottom: 16 }}>
                <Collapse defaultActiveKey={['thoughtProcess']}>
                  <Panel
                    key="thoughtProcess"
                    header={`AI思考过程（经 ${errorFixResult.analysisRounds ?? errorFixResult.thoughtProcess.length} 轮自动分析）`}
                  >
                    <List
                      size="small"
                      dataSource={errorFixResult.thoughtProcess}
                      renderItem={(item) => (
                        <List.Item key={item.round}>
                          <div>
                            <Tag color="blue">第{item.round}轮</Tag>
                            {item.action && <Tag color="geekblue">{item.action}</Tag>}
                            <div style={{ marginTop: 4, color: '#555' }}>{item.thought}</div>
                          </div>
                        </List.Item>
                      )}
                    />
                  </Panel>
                </Collapse>
              </div>
            )}
            {/* @AI-End Qq8Rx 20260721 Claude */}
            {/* 原始错误信息 */}
            {errorFixPayload && (
              <Alert
                message="原始错误信息"
                description={
                  <div>
                    <div style={{ marginBottom: 8 }}>
                      <Text strong>错误:</Text> {errorFixPayload.errorMessage}
                    </div>
                    <div style={{ marginBottom: 4 }}>
                      <Text strong>SQL:</Text>
                    </div>
                    <pre style={{
                      background: '#f5f5f5',
                      padding: '8px',
                      borderRadius: '4px',
                      fontSize: '12px',
                      fontFamily: 'monospace',
                      maxHeight: '100px',
                      overflow: 'auto',
                      wordBreak: 'break-all',
                    }}>
                      {errorFixPayload.sql}
                    </pre>
                  </div>
                }
                type="error"
                showIcon
                style={{ marginBottom: 16 }}
              />
            )}

            {/* 错误分析 */}
            {errorFixResult.errorAnalysis && (
              <Alert
                message="错误分析"
                description={errorFixResult.errorAnalysis}
                type="info"
                showIcon
                style={{ marginBottom: 16 }}
              />
            )}

            {/* 修复建议 */}
            {errorFixResult.fixSuggestion && (
              <Alert
                message="修复建议"
                description={errorFixResult.fixSuggestion}
                type="warning"
                showIcon
                style={{ marginBottom: 16 }}
              />
            )}

            {/* 修复步骤 */}
            {errorFixResult.fixSteps && errorFixResult.fixSteps.length > 0 && (
              <div style={{ marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>修复步骤</Text>
                <List
                  size="small"
                  style={{ marginTop: 8 }}
                  dataSource={errorFixResult.fixSteps}
                  renderItem={(step, index) => (
                    <List.Item key={index}>
                      <Text>{step}</Text>
                    </List.Item>
                  )}
                />
              </div>
            )}

            {/* 修复后的SQL */}
            {errorFixResult.fixedSql && (
              <div style={{ marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>修复后的SQL</Text>
                <Card
                  size="small"
                  style={{ marginTop: 8, background: '#f6ffed', border: '1px solid #b7eb8f' }}
                  title={null}
                  extra={
                    <Button
                      size="small"
                      icon={<CopyOutlined />}
                      onClick={() => handleCopyFixedSql(errorFixResult.fixedSql || '')}
                    >
                      复制
                    </Button>
                  }
                >
                  <pre style={{
                    whiteSpace: 'pre-wrap',
                    wordBreak: 'break-all',
                    fontSize: '12px',
                    fontFamily: 'monospace',
                    margin: 0,
                  }}>
                    {errorFixResult.fixedSql}
                  </pre>
                </Card>
              </div>
            )}

            {/* 相关数据库对象 */}
            {errorFixResult.relatedObjects && errorFixResult.relatedObjects.length > 0 && (
              <div style={{ marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>相关数据库对象</Text>
                <Space wrap style={{ marginTop: 8 }}>
                  {errorFixResult.relatedObjects.map((obj, index) => (
                    <Tag key={index} color="blue">{obj}</Tag>
                  ))}
                </Space>
              </div>
            )}

            {/* 预防建议 */}
            {errorFixResult.preventionAdvice && (
              <Alert
                message="预防建议"
                description={errorFixResult.preventionAdvice}
                type="success"
                showIcon
                style={{ marginBottom: 16 }}
              />
            )}
          </div>
        ) : errorFixError ? (
          <Result
            status="error"
            title="SQL错误分析失败"
            subTitle={errorFixError}
            extra={[
              <Button
                key="retry"
                type="primary"
                disabled={!errorFixPayload}
                loading={errorFixLoading}
                onClick={() => errorFixPayload && executeErrorFix(errorFixPayload)}
              >
                重试
              </Button>,
            ]}
          />
        ) : (
          <Result
            status="info"
            title="等待分析"
            subTitle="正在分析SQL错误，请稍候..."
          />
        )}
      </Modal>

      {/* 查询结果分析Modal */}
      <Modal
        title="查询结果分析"
        open={analysisModalVisible}
        onCancel={() => {
          setAnalysisModalVisible(false);
          setAnalysisResult(null);
          setAnalysisError(null);
          setLastAnalysisPayload(null);
        }}
        footer={[
          <Button key="close" onClick={() => {
            setAnalysisModalVisible(false);
            setAnalysisResult(null);
            setAnalysisError(null);
            setLastAnalysisPayload(null);
          }}>
            关闭
          </Button>,
        ]}
        width={1000}
        style={{ top: 20 }}
      >
        {analysisLoading ? (
          <div style={{ textAlign: 'center', padding: '40px' }}>
            <Space direction="vertical" size="large">
              <div>正在分析查询结果...</div>
            </Space>
          </div>
        ) : analysisResult ? (
          <div style={{ maxHeight: '70vh', overflowY: 'auto' }}>
            <Collapse defaultActiveKey={['statistics', 'anomalies', 'visualization', 'insights']}>
              {/* 统计信息 */}
              {analysisResult.statistics && (
                <Panel header="统计信息" key="statistics">
                  <Descriptions column={1} bordered size="small">
                    <Descriptions.Item label="总行数">
                      {analysisResult.statistics.totalRows}
                    </Descriptions.Item>
                  </Descriptions>
                  
                  {analysisResult.statistics.numericColumns && 
                   Object.keys(analysisResult.statistics.numericColumns).length > 0 && (
                    <div style={{ marginTop: 16 }}>
                      <Text strong>数值列统计</Text>
                      {Object.entries(analysisResult.statistics.numericColumns).map(([col, stats]) => (
                        <Card key={col} size="small" style={{ marginTop: 8 }}>
                          <Text strong>{col}</Text>
                          <Descriptions column={2} size="small" style={{ marginTop: 8 }}>
                            {stats.mean !== undefined && (
                              <Descriptions.Item label="平均值">{stats.mean.toFixed(2)}</Descriptions.Item>
                            )}
                            {stats.median !== undefined && (
                              <Descriptions.Item label="中位数">{stats.median.toFixed(2)}</Descriptions.Item>
                            )}
                            {stats.min !== undefined && (
                              <Descriptions.Item label="最小值">{stats.min}</Descriptions.Item>
                            )}
                            {stats.max !== undefined && (
                              <Descriptions.Item label="最大值">{stats.max}</Descriptions.Item>
                            )}
                            {stats.stdDev !== undefined && (
                              <Descriptions.Item label="标准差">{stats.stdDev.toFixed(2)}</Descriptions.Item>
                            )}
                          </Descriptions>
                        </Card>
                      ))}
                    </div>
                  )}

                  {analysisResult.statistics.categoricalColumns && 
                   Object.keys(analysisResult.statistics.categoricalColumns).length > 0 && (
                    <div style={{ marginTop: 16 }}>
                      <Text strong>分类列统计</Text>
                      {Object.entries(analysisResult.statistics.categoricalColumns).map(([col, stats]) => (
                        <Card key={col} size="small" style={{ marginTop: 8 }}>
                          <Text strong>{col}</Text>
                          <Descriptions column={1} size="small" style={{ marginTop: 8 }}>
                            {stats.uniqueCount !== undefined && (
                              <Descriptions.Item label="唯一值数量">{stats.uniqueCount}</Descriptions.Item>
                            )}
                            {stats.topValues && stats.topValues.length > 0 && (
                              <Descriptions.Item label="最频繁值">
                                <List
                                  size="small"
                                  dataSource={stats.topValues.slice(0, 5)}
                                  renderItem={(item) => (
                                    <List.Item>
                                      <Space>
                                        <Text>{String(item.value)}</Text>
                                        <Text type="secondary">({item.count} 次)</Text>
                                      </Space>
                                    </List.Item>
                                  )}
                                />
                              </Descriptions.Item>
                            )}
                          </Descriptions>
                        </Card>
                      ))}
                    </div>
                  )}
                </Panel>
              )}

              {/* 异常检测 */}
              {analysisResult.anomalies && analysisResult.anomalies.length > 0 && (
                <Panel header={`异常检测 (${analysisResult.anomalies.length})`} key="anomalies">
                  <List
                    dataSource={analysisResult.anomalies}
                    renderItem={(item) => {
                      const typeColor = item.type === 'OUTLIER' ? 'red' : item.type === 'MISSING' ? 'orange' : 'blue';
                      return (
                        <List.Item>
                          <Alert
                            message={
                              <Space>
                                <Tag color={typeColor}>{item.type}</Tag>
                                <Text strong>{item.column}</Text>
                                {item.rowIndex !== undefined && (
                                  <Text type="secondary">(行 {item.rowIndex + 1})</Text>
                                )}
                              </Space>
                            }
                            description={item.description}
                            type={item.type === 'OUTLIER' ? 'error' : item.type === 'MISSING' ? 'warning' : 'info'}
                            showIcon
                          />
                        </List.Item>
                      );
                    }}
                  />
                </Panel>
              )}

              {/* 可视化建议 */}
              {analysisResult.visualizationSuggestions && analysisResult.visualizationSuggestions.length > 0 && (
                <Panel header={`可视化建议 (${analysisResult.visualizationSuggestions.length})`} key="visualization">
                  <List
                    dataSource={analysisResult.visualizationSuggestions}
                    renderItem={(item) => {
                      const typeMap: Record<string, string> = {
                        'LINE_CHART': '折线图',
                        'BAR_CHART': '柱状图',
                        'PIE_CHART': '饼图',
                        'SCATTER_PLOT': '散点图',
                      };
                      return (
                        <List.Item>
                          <Card size="small" style={{ width: '100%' }}>
                            <Space direction="vertical" style={{ width: '100%' }}>
                              <Space>
                                <Tag color="blue">{typeMap[item.type] || item.type}</Tag>
                                <Text strong>{item.title}</Text>
                              </Space>
                              <Text type="secondary">{item.description}</Text>
                              {(item.xAxis || item.yAxis || item.category) && (
                                <Descriptions column={1} size="small">
                                  {item.xAxis && <Descriptions.Item label="X轴">{item.xAxis}</Descriptions.Item>}
                                  {item.yAxis && <Descriptions.Item label="Y轴">{item.yAxis}</Descriptions.Item>}
                                  {item.category && <Descriptions.Item label="分类">{item.category}</Descriptions.Item>}
                                </Descriptions>
                              )}
                            </Space>
                          </Card>
                        </List.Item>
                      );
                    }}
                  />
                </Panel>
              )}

              {/* 数据洞察 */}
              {analysisResult.insights && analysisResult.insights.length > 0 && (
                <Panel header={`数据洞察 (${analysisResult.insights.length})`} key="insights">
                  <List
                    dataSource={analysisResult.insights}
                    renderItem={(item, index) => (
                      <List.Item>
                        <Alert
                          message={`洞察 ${index + 1}`}
                          description={item}
                          type="info"
                          showIcon
                        />
                      </List.Item>
                    )}
                  />
                </Panel>
              )}
            </Collapse>

            {!analysisResult.statistics && 
             (!analysisResult.anomalies || analysisResult.anomalies.length === 0) &&
             (!analysisResult.visualizationSuggestions || analysisResult.visualizationSuggestions.length === 0) &&
             (!analysisResult.insights || analysisResult.insights.length === 0) && (
              <Alert
                message="暂无分析结果"
                description="无法对当前查询结果进行分析。"
                type="warning"
                showIcon
              />
            )}
          </div>
        ) : analysisError ? (
          <Result
            status="error"
            title="查询结果分析失败"
            subTitle={analysisError}
            extra={[
              <Button
                key="retry"
                type="primary"
                disabled={!lastAnalysisPayload}
                loading={analysisLoading}
                onClick={() => lastAnalysisPayload && executeAnalysis(lastAnalysisPayload)}
              >
                重试
              </Button>,
            ]}
          />
        ) : (
          <Result
            status="info"
            title="等待分析"
            subTitle="执行SQL查询后点击“数据分析”按钮即可生成洞察。"
          />
        )}
      </Modal>

      {/* 导出对话框 */}
      <Modal
        title="导出设置"
        open={exportModalVisible}
        onOk={handleExportConfirm}
        confirmLoading={exportLoading}
        onCancel={() => {
          setExportModalVisible(false);
          setExportFormat('');
          setExportTableName('');
          exportForm.resetFields();
        }}
        okText="确定"
        cancelText="取消"
      >
        <Form form={exportForm} layout="vertical">
          <Form.Item
            label="导出范围"
            name="exportScope"
            initialValue={exportScope}
          >
            <Select value={exportScope} onChange={(value) => setExportScope(value)}>
              <Select.Option value="CURRENT_PAGE">当前页</Select.Option>
              <Select.Option value="ALL">所有数据（分片导出，避免内存溢出）</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item
            label="表名"
            name="tableName"
            rules={[{ required: true, message: '请输入表名' }]}
            help={exportFormat === 'UPDATE' ? 'UPDATE语句需要表名和主键信息' : 'INSERT语句需要表名'}
          >
            <Input placeholder="请输入表名（支持schema.table格式）" />
          </Form.Item>
        </Form>
      </Modal>

      {/* 列信息对话框 */}
      <Modal
        title="列信息"
        open={columnInfoModalVisible}
        onCancel={() => {
          setColumnInfoModalVisible(false);
          setColumnInfo(null);
        }}
        footer={[
          <Button key="close" onClick={() => {
            setColumnInfoModalVisible(false);
            setColumnInfo(null);
          }}>
            关闭
          </Button>,
        ]}
        width={600}
      >
        <Spin spinning={columnInfoLoading}>
          {columnInfo && (
            <Descriptions column={1} bordered>
              <Descriptions.Item label="列名">
                <Text strong>{columnInfo.columnName}</Text>
              </Descriptions.Item>
              {columnInfo.typeName && (
                <Descriptions.Item label="数据类型">
                  {columnInfo.typeName}
                </Descriptions.Item>
              )}
              {columnInfo.columnSize !== undefined && columnInfo.columnSize !== null && columnInfo.columnSize > 0 && (
                <Descriptions.Item label="长度">
                  {columnInfo.columnSize}
                </Descriptions.Item>
              )}
              {columnInfo.nullable !== undefined && (
                <Descriptions.Item label="可空">
                  {columnInfo.nullable === 1 ? '是' : '否'}
                </Descriptions.Item>
              )}
              {columnInfo.remarks && (
                <Descriptions.Item label="注释">
                  {columnInfo.remarks}
                </Descriptions.Item>
              )}
              {columnInfo.columnDef !== undefined && columnInfo.columnDef !== null && (
                <Descriptions.Item label="默认值">
                  {columnInfo.columnDef}
                </Descriptions.Item>
              )}
            </Descriptions>
          )}
          {!columnInfoLoading && (!columnInfo || (!columnInfo.typeName && !columnInfo.remarks)) && (
            <Alert
              message="未找到列信息"
              description="无法获取该列的详细信息，可能是查询结果来自视图、函数或复杂查询。"
              type="warning"
              showIcon
              style={{ marginTop: 16 }}
            />
          )}
        </Spin>
      </Modal>

      {/* @AI-Begin p4Zh9 20261016 Claude Code */}
      {/* 连接树右键「查看连接信息」：只读展示连接配置，密码与敏感参数默认掩码 */}
      <Modal
        title="连接信息"
        open={!!connInfoRecord}
        width={640}
        onCancel={() => setConnInfoRecord(null)}
        footer={[
          <Button key="close" onClick={() => setConnInfoRecord(null)}>
            关闭
          </Button>,
        ]}
      >
        {connInfoRecord &&
          (() => {
            const conn = connInfoRecord;
            // @AI-Begin R8iK9 20261016 Claude Code
            // 环境标签颜色改用模块级 ENV_TAG_COLORS（与查询页连接信息条共用同一份映射）
            const envColorMap = ENV_TAG_COLORS;
            // @AI-End R8iK9 20261016 Claude Code
            const wp = conn.writeProtection || 'NONE';
            const groupNames = connectionGroups
              .filter((g) => g.connections?.some((ci) => ci.id === conn.id))
              .map((g) => g.name);
            const dynamicParams = parseDynamicParams(conn.dynamicParams);
            return (
              <Descriptions column={1} bordered size="small">
                <Descriptions.Item label="连接名称">{conn.name || '-'}</Descriptions.Item>
                <Descriptions.Item label="数据库类型">
                  {CONN_TYPE_LABELS[conn.databaseType] || conn.databaseType}
                </Descriptions.Item>
                <Descriptions.Item label="主机">{conn.host || '-'}</Descriptions.Item>
                <Descriptions.Item label="端口">{conn.port ?? '-'}</Descriptions.Item>
                <Descriptions.Item label="数据库">{conn.database || '-'}</Descriptions.Item>
                {conn.databaseType === 'oracle' && (
                  <Descriptions.Item label="连接方式">
                    {conn.connectType === 'SERVICE_NAME' ? '服务名 (SERVICE_NAME)' : 'SID'}
                  </Descriptions.Item>
                )}
                {conn.databaseType === 'oracle' && (
                  <Descriptions.Item label="登录身份">
                    {conn.oracleLoginRole === 'SYSDBA'
                      ? 'SYSDBA'
                      : conn.oracleLoginRole === 'SYSOPER'
                      ? 'SYSOPER'
                      : '普通用户 (DEFAULT)'}
                  </Descriptions.Item>
                )}
                <Descriptions.Item label="用户名">{conn.username || '-'}</Descriptions.Item>
                <Descriptions.Item label="密码">
                  {conn.password ? (
                    <Space size={4}>
                      <span>{connInfoShowSecrets ? conn.password : '••••••••'}</span>
                      <Tooltip title={connInfoShowSecrets ? '隐藏敏感信息' : '显示明文'}>
                        <Button
                          type="text"
                          size="small"
                          icon={
                            connInfoShowSecrets ? <EyeInvisibleOutlined /> : <EyeOutlined />
                          }
                          onClick={() => setConnInfoShowSecrets((v) => !v)}
                        />
                      </Tooltip>
                    </Space>
                  ) : (
                    '-'
                  )}
                </Descriptions.Item>
                {conn.schema && (
                  <Descriptions.Item label="Schema">{conn.schema}</Descriptions.Item>
                )}
                <Descriptions.Item label="自动提交">
                  {conn.autoCommit === false ? '否' : '是'}
                </Descriptions.Item>
                <Descriptions.Item label="环境">
                  <Tag color={envColorMap[conn.env || 'DEV'] || 'default'}>
                    {conn.env || 'DEV'}
                  </Tag>
                </Descriptions.Item>
                <Descriptions.Item label="写保护">
                  {wp === 'NONE' ? (
                    '-'
                  ) : (
                    <Tag color={wp === 'READ_ONLY' ? 'red' : 'orange'}>
                      {wp === 'READ_ONLY' ? '只读 (READ_ONLY)' : '执行确认 (CONFIRM)'}
                    </Tag>
                  )}
                </Descriptions.Item>
                <Descriptions.Item label="所属分组">
                  {groupNames.length > 0 ? groupNames.join('、') : '未分组'}
                </Descriptions.Item>
                {dynamicParams.length > 0 && (
                  <Descriptions.Item label="动态参数">
                    <Space direction="vertical" size={4} style={{ width: '100%' }}>
                      {dynamicParams.map((p, idx) => {
                        // Kafka SASL 多账号为 JSON 数组，逐账号展示并掩码其中密码
                        if (p.key === 'saslUsers') {
                          let users: Array<{
                            username?: string;
                            saslMechanism?: string;
                            password?: string;
                          }> = [];
                          try {
                            const parsed = JSON.parse(p.value);
                            if (Array.isArray(parsed)) users = parsed;
                          } catch {
                            users = [];
                          }
                          return (
                            <div key={`${p.key}-${idx}`}>
                              <Typography.Text strong>saslUsers</Typography.Text>：
                              {users.length > 0 ? (
                                <ul style={{ margin: '4px 0 0 18px', padding: 0 }}>
                                  {users.map((u, i) => (
                                    <li key={i}>
                                      {u.username || '-'}（{u.saslMechanism || '-'}）：
                                      {u.password
                                        ? connInfoShowSecrets
                                          ? u.password
                                          : '••••••••'
                                        : '-'}
                                    </li>
                                  ))}
                                </ul>
                              ) : connInfoShowSecrets ? (
                                p.value
                              ) : (
                                '••••••••'
                              )}
                            </div>
                          );
                        }
                        const secret = SECRET_PARAM_KEY_PATTERN.test(p.key);
                        return (
                          <div key={`${p.key}-${idx}`}>
                            {p.key ? (
                              <>
                                <Typography.Text strong>{p.key}</Typography.Text>
                                {'：'}
                                {secret && !connInfoShowSecrets && p.value
                                  ? '••••••••'
                                  : p.value || '-'}
                              </>
                            ) : (
                              p.value
                            )}
                          </div>
                        );
                      })}
                    </Space>
                  </Descriptions.Item>
                )}
              </Descriptions>
            );
          })()}
      </Modal>
      {/* @AI-End p4Zh9 20261016 Claude Code */}

      {/* @AI-Begin U7iO1 20261016 Claude Code */}
      {/* 编辑器内表/视图「查看DDL」：只读展示，支持复制 */}
      <Modal
        title={objectDdlTitle}
        open={objectDdlVisible}
        width={800}
        onCancel={() => setObjectDdlVisible(false)}
        footer={[
          <Button key="copy" icon={<CopyOutlined />} onClick={handleCopyObjectDdl}>
            复制
          </Button>,
          <Button key="close" type="primary" onClick={() => setObjectDdlVisible(false)}>
            关闭
          </Button>,
        ]}
      >
        <Spin spinning={objectDdlLoading} tip="加载中...">
          <pre
            style={{
              margin: 0,
              maxHeight: '60vh',
              overflow: 'auto',
              padding: 12,
              background: '#fafafa',
              border: '1px solid #f0f0f0',
              borderRadius: 4,
              whiteSpace: 'pre-wrap',
              wordBreak: 'break-word',
              fontFamily: 'monospace',
              fontSize: 13,
            }}
          >
            {objectDdlContent || (objectDdlLoading ? '' : '暂无DDL内容')}
          </pre>
        </Spin>
      </Modal>
      {/* @AI-End U7iO1 20261016 Claude Code */}


      {/* @AI-Begin Xp9fV 20260814 Claude */}
      {/* 执行计划弹窗：展示当前 SQL 的原生执行计划树，并可叠加 AI 解读 */}
      <Modal
        title="执行计划"
        open={explainModalVisible}
        onCancel={() => {
          setExplainModalVisible(false);
          setExplainTree(undefined);
          setExplainAnalysis('');
        }}
        footer={[
          <Button key="close" onClick={() => {
            setExplainModalVisible(false);
            setExplainTree(undefined);
            setExplainAnalysis('');
          }}>
            关闭
          </Button>,
        ]}
        width={900}
        style={{ top: 20 }}
      >
        <div style={{ marginBottom: 12 }}>
          <Text type="secondary">SQL:</Text>
          <pre style={{
            background: '#f5f5f5',
            padding: '8px 12px',
            borderRadius: '4px',
            fontSize: '12px',
            fontFamily: 'monospace',
            maxHeight: '120px',
            overflow: 'auto',
            wordBreak: 'break-all',
            whiteSpace: 'pre-wrap',
          }}>
            {explainSql}
          </pre>
        </div>
        {explainLoading ? (
          <div style={{ textAlign: 'center', padding: '40px' }}>
            <Spin />
            <div style={{ marginTop: 12 }}>正在获取执行计划...</div>
          </div>
        ) : (
          <>
            <ExplainPlanView tree={explainTree} />
            {explainTree?.raw && (
              <Collapse style={{ marginTop: 12 }}>
                <Panel header="原始执行计划" key="raw">
                  <pre style={{ margin: 0, whiteSpace: 'pre-wrap', wordBreak: 'break-all', fontSize: 12, fontFamily: 'monospace', maxHeight: 240, overflow: 'auto' }}>
                    {explainTree.raw}
                  </pre>
                </Panel>
              </Collapse>
            )}
            <div style={{ marginTop: 12 }}>
              <Button
                icon={<RobotOutlined />}
                loading={explainAnalyzing}
                disabled={!aiEnabled || !explainTree || !explainTree.root}
                onClick={handleExplainAnalyze}
                title={!aiEnabled ? 'AI 功能已禁用' : 'AI 解读执行计划并给出优化建议'}
              >
                AI 解读
              </Button>
            </div>
            {(explainAnalyzing || explainAnalysis) && (
              <Card size="small" style={{ marginTop: 12 }} title={<span><RobotOutlined /> AI 解读与优化建议</span>}>
                <Spin spinning={explainAnalyzing}>
                  {/* @AI-Begin Md2sL 20260814 Claude */}
                  {/* 用 Markdown 渲染 AI 解读结果，替代纯文本展示 */}
                  <div className="markdown-body">
                    <ReactMarkdown>{explainAnalysis || '正在分析…'}</ReactMarkdown>
                  </div>
                  {/* @AI-End Md2sL 20260814 Claude */}
                </Spin>
              </Card>
            )}
          </>
        )}
      </Modal>
      {/* @AI-End Xp9fV 20260814 Claude */}

      {/* @AI-Begin Qe9mM 20261015 Claude Code */}
      {/* 旧的 AI Copilot 右侧 Drawer 已删除：统一由全局可拖拽悬浮小助手提供 */}
      {/* @AI-End Qe9mM 20261015 Claude Code */}
      {/* @AI-Begin P1qR2 20260813 Claude */}
      </div>
      {/* @AI-End P1qR2 20260813 Claude */}
    </div>
  );

  return (
    <Tabs
      defaultActiveKey="sql"
      items={[
        {
          key: 'sql',
          label: 'SQL执行',
          children: sqlExecuteContent,
        },
        {
          key: 'history',
          label: <><HistoryOutlined /> 执行记录</>,
          children: <QueryHistoryComponent />,
        },
      ]}
    />
  );
  // @AI-End wN2qV 20260626 Claude
};

export default QueryEditor;

