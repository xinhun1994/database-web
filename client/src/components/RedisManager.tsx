import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  Card,
  Select,
  Button,
  Input,
  Table,
  Space,
  message,
  Modal,
  Form,
  InputNumber,
  Popconfirm,
  Typography,
  Tag,
  Divider,
  Row,
  Col,
  Descriptions,
  List,
  Tooltip,
  Tree,
  Badge,
  Switch,
} from 'antd';
import {
  ReloadOutlined,
  DeleteOutlined,
  EditOutlined,
  SearchOutlined,
  ClearOutlined,
  PlusOutlined,
  CopyOutlined,
  DownOutlined,
  RightOutlined,
} from '@ant-design/icons';
import api, {
  getRedisKeys,
  getRedisValue,
  updateRedisValue,
  deleteRedisKeys,
  flushRedisDatabase,
  getRedisDatabaseKeyCount,
  updateRedisHashField,
  deleteRedisHashField,
  deserializeRedisValue,
} from '../utils/api';
import { copyToClipboard } from '../utils/copyToClipboard';
import type {
  ConnectionConfig,
  RedisKey,
  RedisValue,
  RedisKeyListRequest,
  RedisValueUpdateRequest,
  RedisDeleteRequest,
  RedisFlushRequest,
  RedisZSetItem,
  Result,
} from '../types';

const { TextArea } = Input;
const { Text, Title } = Typography;

// 键树节点接口
interface KeyTreeNode {
  key: string;
  title: React.ReactNode;
  isLeaf: boolean;
  children?: KeyTreeNode[];
  keyData?: RedisKey;
  count?: number;
}

// 格式化字节大小
const formatSize = (bytes: number): string => {
  if (bytes < 1024) return `${bytes}B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(2)}KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)}MB`;
};

// 判断是否为有效JSON
const isValidJSON = (str: string): boolean => {
  try {
    JSON.parse(str);
    return true;
  } catch {
    return false;
  }
};

// 字符串转十六进制
const stringToHex = (str: string): string => {
  let hex = '';
  for (let i = 0; i < str.length; i++) {
    const charCode = str.charCodeAt(i);
    hex += charCode.toString(16).padStart(2, '0').toUpperCase() + ' ';
  }
  return hex.trim();
};

// 十六进制转字符串
const hexToString = (hex: string): string => {
  try {
    const hexClean = hex.replace(/\s+/g, '');
    let str = '';
    for (let i = 0; i < hexClean.length; i += 2) {
      const hexByte = hexClean.substr(i, 2);
      const charCode = parseInt(hexByte, 16);
      if (!isNaN(charCode)) {
        str += String.fromCharCode(charCode);
      }
    }
    return str;
  } catch {
    return hex;
  }
};

// 字符串转二进制
const stringToBinary = (str: string): string => {
  let binary = '';
  for (let i = 0; i < str.length; i++) {
    const charCode = str.charCodeAt(i);
    binary += charCode.toString(2).padStart(8, '0') + ' ';
  }
  return binary.trim();
};

// 格式化值根据类型
const formatValueByType = (
  value: string,
  format: 'text' | 'hex' | 'json' | 'binary' | 'msgpack' | 'phpserialize' | 'javaserialize' | 'pickle'
): string => {
  switch (format) {
    case 'hex':
      return stringToHex(value);
    case 'binary':
      return stringToBinary(value);
    case 'json':
      try {
        const parsed = JSON.parse(value);
        return JSON.stringify(parsed, null, 2);
      } catch {
        return value;
      }
    case 'msgpack':
    case 'phpserialize':
    case 'javaserialize':
    case 'pickle':
      // 这些格式需要特殊的解析库，暂时显示为十六进制
      return stringToHex(value);
    case 'text':
    default:
      return value;
  }
};

// JSON树组件
const JSONTree: React.FC<{
  data: any;
  level?: number;
  onCopy?: (value: string) => void;
  defaultExpanded?: boolean;
}> = ({ data, level = 0, onCopy, defaultExpanded = true }) => {
  const [expanded, setExpanded] = useState<Set<string>>(() => {
    // 默认展开第一层
    if (defaultExpanded) {
      const initialExpanded = new Set<string>();
      if (Array.isArray(data) || (typeof data === 'object' && data !== null)) {
        initialExpanded.add('root');
      }
      return initialExpanded;
    }
    return new Set();
  });

  const toggleExpand = (path: string) => {
    const newExpanded = new Set(expanded);
    if (newExpanded.has(path)) {
      newExpanded.delete(path);
    } else {
      newExpanded.add(path);
    }
    setExpanded(newExpanded);
  };

  const collapseAll = () => {
    setExpanded(new Set());
  };

  // 收集所有可展开的路径
  const getAllExpandablePaths = (value: any, path: string, paths: Set<string>) => {
    if (Array.isArray(value) && value.length > 0) {
      paths.add(path);
      value.forEach((item, index) => {
        getAllExpandablePaths(item, `${path}[${index}]`, paths);
      });
    } else if (typeof value === 'object' && value !== null && Object.keys(value).length > 0) {
      paths.add(path);
      Object.keys(value).forEach((key) => {
        getAllExpandablePaths(value[key], `${path}.${key}`, paths);
      });
    }
  };

  const expandAll = () => {
    const allPaths = new Set<string>();
    getAllExpandablePaths(data, 'root', allPaths);
    setExpanded(allPaths);
  };

  const renderValue = (value: any, path: string): React.ReactNode => {
    if (value === null) {
      return <span style={{ color: '#808080' }}>null</span>;
    }
    if (value === undefined) {
      return <span style={{ color: '#808080' }}>undefined</span>;
    }
    if (typeof value === 'string') {
      // 检查是否是Java类型字符串（如"java.util.ArrayList"）
      if (value.startsWith('java.')) {
        return <span style={{ color: '#4ec9b0' }}>"{value}"</span>;
      }
      return <span style={{ color: '#ce9178' }}>"{value}"</span>;
    }
    if (typeof value === 'number') {
      return <span style={{ color: '#b5cea8' }}>{value}</span>;
    }
    if (typeof value === 'boolean') {
      return <span style={{ color: '#569cd6' }}>{String(value)}</span>;
    }
    if (Array.isArray(value)) {
      const isExpanded = expanded.has(path);
      if (value.length === 0) {
        return <span style={{ color: '#569cd6' }}>[]</span>;
      }
      return (
        <div style={{ lineHeight: '1.6' }}>
          <span
            onClick={() => toggleExpand(path)}
            style={{ cursor: 'pointer', userSelect: 'none', marginRight: 4, color: '#808080' }}
          >
            {isExpanded ? <DownOutlined /> : <RightOutlined />}
          </span>
          <span style={{ color: '#569cd6' }}>[</span>
          {!isExpanded && <span style={{ color: '#808080' }}> {value.length} </span>}
          <span style={{ color: '#569cd6' }}>]</span>
          {isExpanded && (
            <div style={{ marginLeft: 20, marginTop: 4 }}>
              {value.map((item, index) => (
                <div key={index} style={{ marginBottom: 2, paddingLeft: 4 }}>
                  <span style={{ color: '#808080' }}>[{index}]:</span>{' '}
                  {renderValue(item, `${path}[${index}]`)}
                </div>
              ))}
            </div>
          )}
        </div>
      );
    }
    if (typeof value === 'object' && value !== null) {
      const isExpanded = expanded.has(path);
      const keys = Object.keys(value);
      if (keys.length === 0) {
        return <span style={{ color: '#569cd6' }}>{'{}'}</span>;
      }
      return (
        <div style={{ lineHeight: '1.6' }}>
          <span
            onClick={() => toggleExpand(path)}
            style={{ cursor: 'pointer', userSelect: 'none', marginRight: 4, color: '#808080' }}
          >
            {isExpanded ? <DownOutlined /> : <RightOutlined />}
          </span>
          <span style={{ color: '#569cd6' }}>{'{'}</span>
          {!isExpanded && <span style={{ color: '#808080' }}> {keys.length} </span>}
          <span style={{ color: '#569cd6' }}>{'}'}</span>
          {isExpanded && (
            <div style={{ marginLeft: 20, marginTop: 4 }}>
              {keys.map((key) => (
                <div key={key} style={{ marginBottom: 2, paddingLeft: 4 }}>
                  <span style={{ color: '#9cdcfe' }}>"{key}"</span>
                  <span style={{ color: '#d4d4d4' }}>: </span>
                  {renderValue(value[key], `${path}.${key}`)}
                  {','}
                </div>
              ))}
            </div>
          )}
        </div>
      );
    }
    return <span>{String(value)}</span>;
  };

  // 收集所有可展开的路径（用于判断是否有可展开内容）
  const allPaths = new Set<string>();
  getAllExpandablePaths(data, 'root', allPaths);
  const hasExpandable = allPaths.size > 0;

  return (
    <div style={{ fontFamily: 'Consolas, Monaco, "Courier New", monospace', fontSize: 13, color: '#d4d4d4' }}>
      {hasExpandable && (
        <div style={{ marginBottom: 8, textAlign: 'right' }}>
          <Space>
            <Button size="small" type="link" onClick={expandAll} style={{ color: '#569cd6', padding: 0 }}>
              展开全部
            </Button>
            <Button size="small" type="link" onClick={collapseAll} style={{ color: '#569cd6', padding: 0 }}>
              折叠全部
            </Button>
          </Space>
        </div>
      )}
      <div style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
        {renderValue(data, 'root')}
      </div>
    </div>
  );
};

const RedisManager: React.FC = () => {
  // 连接和database相关状态
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [selectedConnection, setSelectedConnection] = useState<ConnectionConfig | undefined>();
  const [selectedDatabase, setSelectedDatabase] = useState<number>(0);
  const [keyCount, setKeyCount] = useState<number>(0);
  const [databaseKeyCounts, setDatabaseKeyCounts] = useState<Record<number, number>>({});

  // Key列表相关状态
  const [keys, setKeys] = useState<RedisKey[]>([]);
  const [keysLoading, setKeysLoading] = useState(false);
  const [searchPattern, setSearchPattern] = useState<string>('');
  const [pagination, setPagination] = useState({ current: 1, pageSize: 100, total: 0 });
  const [selectedKeys, setSelectedKeys] = useState<React.Key[]>([]);
  const [viewMode, setViewMode] = useState<'table' | 'tree'>('tree');
  const [expandedTreeKeys, setExpandedTreeKeys] = useState<React.Key[]>([]);
  const [selectedTreeKeys, setSelectedTreeKeys] = useState<React.Key[]>([]);

  // 值展示相关状态
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const [keyValue, setKeyValue] = useState<RedisValue | null>(null);
  const [valueLoading, setValueLoading] = useState(false);
  const [valueViewMode, setValueViewMode] = useState<'formatted' | 'raw' | 'code'>('formatted');
  const [valueFormat, setValueFormat] = useState<'text' | 'hex' | 'json' | 'binary' | 'msgpack' | 'phpserialize' | 'javaserialize' | 'pickle' | 'auto'>('auto');
  // Hash类型每行的格式
  const [hashValueFormats, setHashValueFormats] = useState<Record<string, 'text' | 'hex' | 'json' | 'binary' | 'msgpack' | 'phpserialize' | 'javaserialize' | 'pickle'>>({});
  // Hash类型搜索
  const [hashSearchKeyword, setHashSearchKeyword] = useState<string>('');
  // Hash反序列化后的值
  const [hashDeserializedValues, setHashDeserializedValues] = useState<Record<string, any>>({});
  // Hash反序列化状态
  const [hashDeserializing, setHashDeserializing] = useState<Record<string, boolean>>({});

  // 编辑弹窗相关状态
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [newKeyModalVisible, setNewKeyModalVisible] = useState(false);
  const [hashFieldEditModalVisible, setHashFieldEditModalVisible] = useState(false);
  const [editingHashField, setEditingHashField] = useState<{ key: string; field: string; value: string } | null>(null);
  const [hashFieldEditFormat, setHashFieldEditFormat] = useState<'text' | 'hex' | 'json' | 'binary' | 'msgpack' | 'phpserialize' | 'javaserialize' | 'pickle'>('text');
  const [hashFieldEditValue, setHashFieldEditValue] = useState<string>('');
  const [hashFieldDeserializedValue, setHashFieldDeserializedValue] = useState<any>(null);
  const [hashFieldDeserializing, setHashFieldDeserializing] = useState(false);
  const [editForm] = Form.useForm();
  const [newKeyForm] = Form.useForm();

  // 加载连接列表
  useEffect(() => {
    loadConnections();
  }, []);

  // 当连接改变时，加载所有database的key总数
  useEffect(() => {
    if (selectedConnectionId !== undefined) {
      loadAllDatabaseKeyCounts();
      const conn = connections.find((c) => c.id === selectedConnectionId);
      setSelectedConnection(conn);
    }
  }, [selectedConnectionId, connections]);

  // 当连接或database改变时，重新加载key列表
  useEffect(() => {
    if (selectedConnectionId !== undefined) {
      loadKeyCount();
      setPagination({ ...pagination, current: 1 });
      loadKeys();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedConnectionId, selectedDatabase]);

  // 当选中key改变时，加载值
  useEffect(() => {
    if (selectedKey && selectedConnectionId !== undefined) {
      loadValue();
    } else {
      setKeyValue(null);
    }
  }, [selectedKey, selectedConnectionId, selectedDatabase]);

  // 自动检测值格式
  useEffect(() => {
    if (keyValue && valueFormat === 'auto') {
      if (keyValue.type === 'string') {
        const strValue = String(keyValue.value || '');
        if (isValidJSON(strValue)) {
          setValueFormat('json');
        } else {
          setValueFormat('text');
        }
      } else {
        setValueFormat('text');
      }
    }
  }, [keyValue, valueFormat]);

  // 当key改变时，重置Hash格式
  useEffect(() => {
    if (keyValue?.type === 'hash') {
      setHashValueFormats({});
      setHashSearchKeyword('');
      setHashDeserializedValues({});
      setHashDeserializing({});
    }
  }, [selectedKey]);

  // String类型的Java序列化反序列化
  const [stringDeserializedValue, setStringDeserializedValue] = useState<any>(null);
  const [stringDeserializing, setStringDeserializing] = useState(false);

  useEffect(() => {
    if (keyValue?.type === 'string' && valueFormat === 'javaserialize' && selectedConnectionId !== undefined) {
      setStringDeserializing(true);
      deserializeRedisValue({
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: selectedKey!,
        format: 'javaserialize',
      })
        .then((result) => {
          setStringDeserializedValue(result.data);
        })
        .catch((error: any) => {
          message.error('反序列化失败: ' + error.message);
          setStringDeserializedValue(null);
        })
        .finally(() => {
          setStringDeserializing(false);
        });
    } else {
      setStringDeserializedValue(null);
    }
  }, [keyValue, valueFormat, selectedConnectionId, selectedDatabase, selectedKey]);

  const loadConnections = async () => {
    try {
      const result = await api.get<ConnectionConfig[]>('/connection');
      const redisConnections = (result.data || []).filter(
        (conn: ConnectionConfig) => conn.databaseType === 'redis'
      );
      setConnections(redisConnections);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  const loadKeyCount = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const result = await getRedisDatabaseKeyCount(selectedConnectionId, selectedDatabase);
      setKeyCount(result.data || 0);
    } catch (error: any) {
      message.error('加载key总数失败: ' + error.message);
    }
  };

  const loadAllDatabaseKeyCounts = async () => {
    if (selectedConnectionId === undefined) return;
    const counts: Record<number, number> = {};
    // @AI-Begin k8Wn5 20260929 Claude Code
    // 记录计数加载失败的 DB，避免用 0 掩盖故障
    const failedDbs: number[] = [];
    // @AI-End k8Wn5 20260929 Claude Code
    const promises = Array.from({ length: 16 }, (_, i) =>
      getRedisDatabaseKeyCount(selectedConnectionId, i)
        .then((result) => {
          counts[i] = result.data || 0;
        })
        .catch(() => {
          // @AI-Begin m9Lq2 20260929 Claude Code
          // 失败不能置 0：0 表示“已确认为空”，空 catch 置 0 会把节点故障伪装成真实空库
          failedDbs.push(i);
          // @AI-End m9Lq2 20260929 Claude Code
        })
    );
    await Promise.all(promises);
    setDatabaseKeyCounts(counts);
    // @AI-Begin w5Kp7 20260929 Claude Code
    // 显式告知哪些 DB 计数未知，与后端失败闭合契约保持一致
    if (failedDbs.length > 0) {
      message.error(`DB ${failedDbs.join(',')} 的 key 数加载失败，下拉框显示 ?，请勿当成 0`);
    }
    // @AI-End w5Kp7 20260929 Claude Code
    if (counts[selectedDatabase] !== undefined) {
      setKeyCount(counts[selectedDatabase]);
    }
  };

  const loadKeys = async () => {
    await loadKeysWithPagination(pagination.current, pagination.pageSize);
  };

  const loadKeysWithPagination = async (page: number, pageSize: number) => {
    if (selectedConnectionId === undefined) return;
    setKeysLoading(true);
    try {
      const request: RedisKeyListRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        pattern: searchPattern || undefined,
        page,
        size: pageSize,
      };
      const result = await getRedisKeys(request);
      setKeys(result.data?.keys || []);
      setPagination({
        current: page,
        pageSize,
        total: result.data?.total || 0,
      });
    } catch (error: any) {
      message.error('加载key列表失败: ' + error.message);
    } finally {
      setKeysLoading(false);
    }
  };

  const loadValue = async () => {
    if (!selectedKey || selectedConnectionId === undefined) return;
    setValueLoading(true);
    try {
      const result = await getRedisValue({
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: selectedKey,
      });
      setKeyValue(result.data || null);
      setValueFormat('auto');
    } catch (error: any) {
      message.error('加载值失败: ' + error.message);
      setKeyValue(null);
    } finally {
      setValueLoading(false);
    }
  };

  // 构建键树结构
  const keyTree = useMemo(() => {
    if (viewMode !== 'tree' || keys.length === 0) return [];

    const treeMap = new Map<string, KeyTreeNode>();
    const rootNodes: KeyTreeNode[] = [];

    keys.forEach((keyData) => {
      const key = keyData.key;
      const parts = key.split(':');
      let currentPath = '';

      parts.forEach((part, index) => {
        const isLeaf = index === parts.length - 1;
        const path = currentPath ? `${currentPath}:${part}` : part;

        if (!treeMap.has(path)) {
          const node: KeyTreeNode = {
            key: path,
            title: part as React.ReactNode,
            isLeaf,
            children: [],
          };

          if (isLeaf) {
            node.keyData = keyData;
          } else {
            node.count = 0;
          }

          treeMap.set(path, node);

          if (currentPath === '') {
            rootNodes.push(node);
          } else {
            const parent = treeMap.get(currentPath);
            if (parent && !parent.children?.some((c) => c.key === path)) {
              parent.children?.push(node);
            }
          }
        } else {
          const node = treeMap.get(path)!;
          if (!isLeaf && node.count !== undefined) {
            node.count = (node.count || 0) + 1;
          }
        }

        currentPath = path;
      });
    });

    // 计算每个节点的子节点数量
    const calculateCount = (node: KeyTreeNode): number => {
      if (node.isLeaf) return 1;
      if (node.children && node.children.length > 0) {
        const count = node.children.reduce((sum, child) => sum + calculateCount(child), 0);
        node.count = count;
        return count;
      }
      return 0;
    };

    rootNodes.forEach((node) => calculateCount(node));

    return rootNodes;
  }, [keys, viewMode]);

  // 获取类型颜色
  const getTypeColor = (type: string): string => {
    const colors: Record<string, string> = {
      string: 'blue',
      list: 'green',
      set: 'orange',
      hash: 'purple',
      zset: 'cyan',
    };
    return colors[type] || 'default';
  };

  // 转换树节点为DataNode格式
  const convertToTreeData = (nodes: KeyTreeNode[]): any[] => {
    return nodes.map((node) => {
      const title = node.isLeaf && node.keyData ? (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            width: '100%',
          }}
        >
          <span>{node.title}</span>
          <Space size="small">
            <Tag color={getTypeColor(node.keyData.type)}>
              {node.keyData.type.toUpperCase()}
            </Tag>
            {node.keyData.ttl > 0 && (
              <Text type="secondary" style={{ fontSize: 12 }}>
                TTL: {node.keyData.ttl}s
              </Text>
            )}
          </Space>
        </div>
      ) : (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            width: '100%',
          }}
        >
          <span>{node.title}</span>
          {node.count !== undefined && (
            <Badge count={node.count} style={{ backgroundColor: '#52c41a' }} />
          )}
        </div>
      );

      return {
        key: node.key,
        title,
        isLeaf: node.isLeaf,
        children: node.children ? convertToTreeData(node.children) : undefined,
      };
    });
  };

  const treeData = useMemo(() => convertToTreeData(keyTree), [keyTree]);

  const handleSearch = () => {
    setPagination({ ...pagination, current: 1 });
    loadKeys();
  };

  const handleRefresh = () => {
    loadKeyCount();
    loadKeys();
    if (selectedKey) {
      loadValue();
    }
  };

  const handleKeySelect = (key: string) => {
    setSelectedKey(key);
    setSelectedTreeKeys([key]);
  };

  const handleTreeExpand = (expandedKeys: React.Key[]) => {
    setExpandedTreeKeys(expandedKeys);
  };

  const handleTreeSelect = (selectedKeys: React.Key[]) => {
    setSelectedTreeKeys(selectedKeys);
    if (selectedKeys.length > 0) {
      const key = String(selectedKeys[0]);
      // 找到对应的完整key
      const findFullKey = (nodes: KeyTreeNode[], target: string): string | null => {
        for (const node of nodes) {
          if (node.key === target && node.isLeaf && node.keyData) {
            return node.keyData.key;
          }
          if (node.children) {
            const found = findFullKey(node.children, target);
            if (found) return found;
          }
        }
        return null;
      };

      const fullKey = findFullKey(keyTree, key);
      if (fullKey) {
        handleKeySelect(fullKey);
      } else {
        // 如果找不到完整key，可能是选中了分组节点，尝试查找该分组下的第一个叶子节点
        const findFirstLeaf = (nodes: KeyTreeNode[], target: string): string | null => {
          for (const node of nodes) {
            if (node.key === target) {
              if (node.isLeaf && node.keyData) {
                return node.keyData.key;
              }
              if (node.children && node.children.length > 0) {
                return findFirstLeaf(node.children, node.children[0].key);
              }
            }
            if (node.children) {
              const found = findFirstLeaf(node.children, target);
              if (found) return found;
            }
          }
          return null;
        };
        const firstLeaf = findFirstLeaf(keyTree, key);
        if (firstLeaf) {
          handleKeySelect(firstLeaf);
        }
      }
    }
  };

  const handleDeleteKeys = async (keysToDelete: string[]) => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisDeleteRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        keys: keysToDelete,
      };
      await deleteRedisKeys(request);
      message.success(`成功删除 ${keysToDelete.length} 个key`);
      setSelectedKeys([]);
      setSelectedTreeKeys([]);
      if (keysToDelete.includes(selectedKey || '')) {
        setSelectedKey(null);
        setKeyValue(null);
      }
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('删除key失败: ' + error.message);
    }
  };

  const handleFlushDatabase = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisFlushRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
      };
      await flushRedisDatabase(request);
      message.success('成功清空database');
      setSelectedKey(null);
      setKeyValue(null);
      setSelectedKeys([]);
      setSelectedTreeKeys([]);
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('清空database失败: ' + error.message);
    }
  };

  const handleFlushAll = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisFlushRequest = {
        connectionId: selectedConnectionId,
      };
      await flushRedisDatabase(request);
      message.success('成功清空所有database');
      setSelectedKey(null);
      setKeyValue(null);
      setSelectedKeys([]);
      setSelectedTreeKeys([]);
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('清空所有database失败: ' + error.message);
    }
  };

  const handleEdit = () => {
    if (!keyValue) return;
    editForm.setFieldsValue({
      type: keyValue.type,
      value: formatValueForEdit(keyValue),
      ttl: keyValue.ttl > 0 ? keyValue.ttl : undefined,
    });
    setEditModalVisible(true);
  };

  const handleEditSave = async () => {
    if (!selectedKey || selectedConnectionId === undefined) return;
    try {
      const values = await editForm.validateFields();
      const request: RedisValueUpdateRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: selectedKey,
        type: values.type,
        value: formatValueForSave(values.type, values.value),
        ttl: values.ttl,
      };
      await updateRedisValue(request);
      message.success('更新成功');
      setEditModalVisible(false);
      loadKeyCount();
      loadKeys();
      loadValue();
    } catch (error: any) {
      message.error('更新失败: ' + error.message);
    }
  };

  const handleNewKey = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const values = await newKeyForm.validateFields();
      const request: RedisValueUpdateRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: values.key,
        type: values.type,
        value: formatValueForSave(values.type, values.value),
        ttl: values.ttl,
      };
      await updateRedisValue(request);
      message.success('创建成功');
      setNewKeyModalVisible(false);
      newKeyForm.resetFields();
      loadKeyCount();
      loadKeys();
      handleKeySelect(values.key);
    } catch (error: any) {
      message.error('创建失败: ' + error.message);
    }
  };

  const handleCopyValue = async () => {
    if (!keyValue) return;
    let textToCopy = '';
    if (valueFormat === 'json' && typeof keyValue.value === 'string') {
      try {
        const parsed = JSON.parse(keyValue.value);
        textToCopy = JSON.stringify(parsed, null, 2);
      } catch {
        textToCopy = String(keyValue.value);
      }
    } else {
      textToCopy = JSON.stringify(keyValue.value, null, 2);
    }
    const success = await copyToClipboard(textToCopy);
    if (success) {
      message.success('已复制到剪贴板');
    } else {
      message.error('复制失败');
    }
  };

  const formatValueForEdit = (value: RedisValue): any => {
    switch (value.type) {
      case 'string':
        return value.value;
      case 'list':
      case 'set':
        return Array.isArray(value.value) ? value.value : [];
      case 'hash':
        return value.value && typeof value.value === 'object'
          ? Object.entries(value.value).map(([k, v]) => ({ key: k, value: v }))
          : [];
      case 'zset':
        return Array.isArray(value.value) ? value.value : [];
      default:
        return value.value;
    }
  };

  const formatValueForSave = (type: string, value: any): any => {
    switch (type) {
      case 'string':
        return value;
      case 'list':
      case 'set':
        return Array.isArray(value) ? value : [];
      case 'hash':
        if (Array.isArray(value)) {
          const hash: Record<string, string> = {};
          value.forEach((item: { key: string; value: string }) => {
            if (item.key) {
              hash[item.key] = item.value || '';
            }
          });
          return hash;
        }
        return value;
      case 'zset':
        return Array.isArray(value) ? value : [];
      default:
        return value;
    }
  };

  const renderValueDisplay = () => {
    if (!keyValue) {
      return <Text type="secondary">请选择一个key查看其值</Text>;
    }

    return (
      <div>
        {/* 顶部信息栏 */}
        <div style={{ marginBottom: 16, padding: 12, background: '#f5f5f5', borderRadius: 4 }}>
          <Row gutter={16} align="middle">
            <Col flex="auto">
              <Space direction="vertical" size="small" style={{ width: '100%' }}>
                <div>
                  <Text strong>Key: </Text>
                  <Text code>{keyValue.key}</Text>
                </div>
                <Space>
                  <Tag color={getTypeColor(keyValue.type)}>{keyValue.type.toUpperCase()}</Tag>
                  <Text type="secondary">Size: {formatSize(keyValue.size)}</Text>
                  <Text type="secondary">
                    TTL: {keyValue.ttl === -1 ? '永不过期' : `${keyValue.ttl} 秒`}
                  </Text>
                </Space>
              </Space>
            </Col>
            <Col>
              <Space>
                <Button icon={<CopyOutlined />} size="small" onClick={handleCopyValue}>
                  复制
                </Button>
                <Button icon={<ReloadOutlined />} size="small" onClick={loadValue}>
                  刷新
                </Button>
                <Button icon={<EditOutlined />} size="small" onClick={handleEdit}>
                  编辑
                </Button>
                <Popconfirm
                  title="确定要删除这个key吗？"
                  onConfirm={() => handleDeleteKeys([selectedKey!])}
                  okText="确定"
                  cancelText="取消"
                >
                  <Button danger icon={<DeleteOutlined />} size="small">
                    删除
                  </Button>
                </Popconfirm>
              </Space>
            </Col>
          </Row>
        </div>

        {/* 格式切换 */}
        {keyValue.type === 'string' && (
          <div style={{ marginBottom: 12 }}>
            <Space>
              <span>显示格式:</span>
              <Select
                value={valueFormat}
                onChange={setValueFormat}
                style={{ width: 150 }}
                size="small"
              >
                <Select.Option value="auto">自动</Select.Option>
                <Select.Option value="text">Text</Select.Option>
                <Select.Option value="hex">Hex</Select.Option>
                <Select.Option value="json">JSON</Select.Option>
                <Select.Option value="binary">Binary</Select.Option>
                <Select.Option value="msgpack">Msgpack</Select.Option>
                <Select.Option value="phpserialize">PHPSerialize</Select.Option>
                <Select.Option value="javaserialize">JavaSerialize</Select.Option>
                <Select.Option value="pickle">Pickle</Select.Option>
              </Select>
              <span>视图:</span>
              <Select
                value={valueViewMode}
                onChange={setValueViewMode}
                style={{ width: 120 }}
                size="small"
              >
                <Select.Option value="formatted">格式化</Select.Option>
                <Select.Option value="raw">原始</Select.Option>
                <Select.Option value="code">代码</Select.Option>
              </Select>
            </Space>
          </div>
        )}

        <Divider style={{ margin: '12px 0' }} />

        {/* 值内容 */}
        {renderValueContent()}
      </div>
    );
  };

  const renderValueContent = () => {
    if (!keyValue) return null;

    if (keyValue.type === 'string') {
      const strValue = String(keyValue.value || '');
      let displayValue: any = strValue;
      let finalFormat = valueFormat;

      // 自动检测格式
      if (finalFormat === 'auto') {
        if (isValidJSON(strValue)) {
          finalFormat = 'json';
        } else {
          finalFormat = 'text';
        }
      }

      // 根据格式转换值
      if (finalFormat === 'json' && isValidJSON(strValue)) {
        try {
          displayValue = JSON.parse(strValue);
        } catch {
          displayValue = strValue;
        }
      } else if (finalFormat === 'hex') {
        displayValue = stringToHex(strValue);
      } else if (finalFormat === 'binary') {
        displayValue = stringToBinary(strValue);
      } else if (finalFormat === 'javaserialize') {
        // Java序列化：调用后端API反序列化
        // 这里需要异步处理，暂时先显示为十六进制，实际显示会在useEffect中处理
        displayValue = stringToHex(strValue);
      } else if (finalFormat === 'msgpack' || finalFormat === 'phpserialize' || finalFormat === 'pickle') {
        // 这些格式显示为十六进制
        displayValue = stringToHex(strValue);
      }

      if (valueViewMode === 'code') {
        return (
          <TextArea
            value={typeof displayValue === 'string' ? displayValue : JSON.stringify(displayValue, null, 2)}
            readOnly
            autoSize={{ minRows: 10, maxRows: 30 }}
            style={{
              fontFamily: 'Consolas, Monaco, "Courier New", monospace',
              fontSize: 13,
            }}
          />
        );
      }

      if (stringDeserializing) {
        return (
          <div style={{ textAlign: 'center', padding: 40 }}>
            <Text type="secondary">正在反序列化...</Text>
          </div>
        );
      }

      if (finalFormat === 'javaserialize' && stringDeserializedValue) {
        return (
          <div style={{ maxHeight: 500, overflow: 'auto', padding: 12, background: '#1e1e1e', borderRadius: 4 }}>
            <JSONTree data={stringDeserializedValue} onCopy={handleCopyValue} defaultExpanded={true} />
          </div>
        );
      }

      if (finalFormat === 'json' && typeof displayValue === 'object') {
        return (
          <div style={{ maxHeight: 500, overflow: 'auto', padding: 12, background: '#1e1e1e', borderRadius: 4 }}>
            <JSONTree data={displayValue} onCopy={handleCopyValue} defaultExpanded={true} />
          </div>
        );
      }

      return (
        <TextArea
          value={typeof displayValue === 'string' ? displayValue : JSON.stringify(displayValue, null, 2)}
          readOnly
          autoSize={{ minRows: 10, maxRows: 30 }}
          style={{
            fontFamily: 'Consolas, Monaco, "Courier New", monospace',
            fontSize: 13,
            ...(finalFormat === 'hex' || finalFormat === 'binary' ? { background: '#f5f5f5' } : {}),
          }}
        />
      );
    }

    // 其他类型的值展示
    switch (keyValue.type) {
      case 'list':
        const listValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={listValue}
            renderItem={(item: string, index: number) => (
              <List.Item>
                <Text strong>[{index}]</Text> {item}
              </List.Item>
            )}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      case 'set':
        const setValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={setValue}
            renderItem={(item: string) => <List.Item>{item}</List.Item>}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      case 'hash':
        const hashValue =
          keyValue.value && typeof keyValue.value === 'object' && !Array.isArray(keyValue.value)
            ? Object.entries(keyValue.value as Record<string, string>)
            : [];
        
        // 过滤Hash值
        const filteredHashValue = hashSearchKeyword
          ? hashValue.filter(
              ([key, value]) =>
                key.toLowerCase().includes(hashSearchKeyword.toLowerCase()) ||
                String(value).toLowerCase().includes(hashSearchKeyword.toLowerCase())
            )
          : hashValue;

        const handleHashFormatChange = async (hashKey: string, format: 'text' | 'hex' | 'json' | 'binary' | 'msgpack' | 'phpserialize' | 'javaserialize' | 'pickle') => {
          setHashValueFormats({ ...hashValueFormats, [hashKey]: format });
          
          // 如果是Java序列化，调用后端API反序列化
          if (format === 'javaserialize' && selectedConnectionId !== undefined) {
            setHashDeserializing({ ...hashDeserializing, [hashKey]: true });
            try {
              const result = await deserializeRedisValue({
                connectionId: selectedConnectionId,
                database: selectedDatabase,
                key: selectedKey!,
                field: hashKey,
                format: 'javaserialize',
              });
              setHashDeserializedValues({ ...hashDeserializedValues, [hashKey]: result.data });
            } catch (error: any) {
              message.error('反序列化失败: ' + error.message);
            } finally {
              setHashDeserializing({ ...hashDeserializing, [hashKey]: false });
            }
          } else {
            // 清除反序列化数据
            const newDeserialized = { ...hashDeserializedValues };
            delete newDeserialized[hashKey];
            setHashDeserializedValues(newDeserialized);
          }
        };

        const getHashValueDisplay = (hashKey: string, value: string): string => {
          const format = hashValueFormats[hashKey] || 'text';
          return formatValueByType(value, format);
        };

        return (
          <div>
            <div style={{ marginBottom: 12 }}>
              <Space>
                <Button
                  type="primary"
                  icon={<PlusOutlined />}
                  onClick={() => {
                    // TODO: 添加新行功能
                    message.info('添加新行功能待实现');
                  }}
                >
                  添加新行
                </Button>
                <Input
                  placeholder="关键字搜索"
                  prefix={<SearchOutlined />}
                  value={hashSearchKeyword}
                  onChange={(e) => setHashSearchKeyword(e.target.value)}
                  style={{ width: 200 }}
                  allowClear
                />
                <Text type="secondary">Total: {hashValue.length}</Text>
              </Space>
            </div>
            <Table
              dataSource={filteredHashValue.map(([key, value], index) => ({
                id: index + 1,
                key,
                value,
                originalValue: value,
              }))}
              columns={[
                {
                  title: 'ID',
                  dataIndex: 'id',
                  key: 'id',
                  width: 80,
                },
                {
                  title: 'Key',
                  dataIndex: 'key',
                  key: 'key',
                  ellipsis: true,
                },
                {
                  title: 'Value',
                  dataIndex: 'value',
                  key: 'value',
                  ellipsis: true,
                  render: (text: string, record: any) => {
                    const format = hashValueFormats[record.key] || 'text';
                    const isDeserializing = hashDeserializing[record.key];
                    const deserializedValue = hashDeserializedValues[record.key];
                    
                    if (isDeserializing) {
                      return <Text type="secondary">反序列化中...</Text>;
                    }
                    
                    if (format === 'javaserialize' && deserializedValue) {
                      // 显示反序列化后的JSON
                      return (
                        <div style={{ maxWidth: 400 }}>
                          <div
                            style={{
                              padding: 8,
                              background: '#1e1e1e',
                              borderRadius: 4,
                              maxHeight: 200,
                              overflow: 'auto',
                            }}
                          >
                            <JSONTree data={deserializedValue} defaultExpanded={false} />
                          </div>
                        </div>
                      );
                    }
                    
                    const displayValue = getHashValueDisplay(record.key, record.originalValue);
                    return (
                      <Text
                        code
                        style={{
                          fontFamily: 'Consolas, Monaco, "Courier New", monospace',
                          fontSize: 12,
                          maxWidth: 400,
                          display: 'block',
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                          whiteSpace: 'nowrap',
                        }}
                        title={displayValue}
                      >
                        {displayValue}
                      </Text>
                    );
                  },
                },
                {
                  title: '操作',
                  key: 'action',
                  width: 200,
                  render: (_: any, record: any) => (
                    <Space size="small">
                      <Tooltip title="复制值">
                        <Button
                          type="text"
                          size="small"
                          icon={<CopyOutlined />}
                          onClick={async () => {
                            const displayValue = getHashValueDisplay(record.key, record.originalValue);
                            const success = await copyToClipboard(displayValue);
                            if (success) {
                              message.success('已复制到剪贴板');
                            }
                          }}
                        />
                      </Tooltip>
                      <Tooltip title="编辑值">
                        <Button
                          type="text"
                          size="small"
                          icon={<EditOutlined />}
                          onClick={() => {
                            setEditingHashField({
                              key: selectedKey!,
                              field: record.key,
                              value: record.originalValue,
                            });
                            setHashFieldEditValue(record.originalValue);
                            setHashFieldEditFormat('text');
                            setHashFieldEditModalVisible(true);
                          }}
                        />
                      </Tooltip>
                      <Tooltip title="删除">
                        <Popconfirm
                          title="确定要删除这个字段吗？"
                          onConfirm={async () => {
                            if (selectedConnectionId === undefined) return;
                            try {
                              await deleteRedisHashField({
                                connectionId: selectedConnectionId,
                                database: selectedDatabase,
                                key: selectedKey!,
                                field: record.key,
                              });
                              message.success('删除成功');
                              loadValue();
                              loadKeys();
                            } catch (error: any) {
                              message.error('删除失败: ' + error.message);
                            }
                          }}
                        >
                          <Button type="text" size="small" danger icon={<DeleteOutlined />} />
                        </Popconfirm>
                      </Tooltip>
                      <Select
                        value={hashValueFormats[record.key] || 'text'}
                        onChange={(format) => handleHashFormatChange(record.key, format)}
                        size="small"
                        style={{ width: 120 }}
                        dropdownMatchSelectWidth={false}
                      >
                        <Select.Option value="text">Text</Select.Option>
                        <Select.Option value="hex">Hex</Select.Option>
                        <Select.Option value="json">JSON</Select.Option>
                        <Select.Option value="binary">Binary</Select.Option>
                        <Select.Option value="msgpack">Msgpack</Select.Option>
                        <Select.Option value="phpserialize">PHPSerialize</Select.Option>
                        <Select.Option value="javaserialize">JavaSerialize</Select.Option>
                        <Select.Option value="pickle">Pickle</Select.Option>
                      </Select>
                    </Space>
                  ),
                },
              ]}
              rowKey="key"
              size="small"
              pagination={{
                pageSize: 20,
                showSizeChanger: true,
                showTotal: (total) => `共 ${total} 条`,
              }}
              style={{ maxHeight: 500, overflow: 'auto' }}
            />
          </div>
        );
      case 'zset':
        const zsetValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={zsetValue}
            renderItem={(item: RedisZSetItem) => (
              <List.Item>
                <Text strong>Score: {item.score}</Text> - {item.member}
              </List.Item>
            )}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      default:
        return (
          <TextArea
            value={JSON.stringify(keyValue.value, null, 2)}
            readOnly
            autoSize={{ minRows: 10, maxRows: 30 }}
            style={{
              fontFamily: 'Consolas, Monaco, "Courier New", monospace',
              fontSize: 13,
            }}
          />
        );
    }
  };

  const renderEditForm = () => {
    const type = editForm.getFieldValue('type');
    if (!type) return null;

    switch (type) {
      case 'string':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <TextArea rows={6} />
          </Form.Item>
        );
      case 'list':
      case 'set':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <ListEditor />
          </Form.Item>
        );
      case 'hash':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <HashEditor />
          </Form.Item>
        );
      case 'zset':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <ZSetEditor />
          </Form.Item>
        );
      default:
        return null;
    }
  };

  const keyColumns = [
    {
      title: 'Key',
      dataIndex: 'key',
      key: 'key',
      ellipsis: true,
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      width: 100,
      render: (type: string) => <Tag color={getTypeColor(type)}>{type.toUpperCase()}</Tag>,
    },
    {
      title: 'TTL',
      dataIndex: 'ttl',
      key: 'ttl',
      width: 120,
      render: (ttl: number) => (ttl === -1 ? '永不过期' : `${ttl} 秒`),
    },
    {
      title: '大小',
      dataIndex: 'size',
      key: 'size',
      width: 100,
      render: (size: number) => formatSize(size),
    },
  ];

  return (
    <div style={{ padding: 24, height: '100%', display: 'flex', flexDirection: 'column' }}>
      {/* 顶部工具栏 */}
      <Card size="small" style={{ marginBottom: 16 }}>
        <Row gutter={16} align="middle">
          <Col>
            <Space>
              {selectedConnection && (
                <Text type="secondary">
                  {selectedConnection.host}:{selectedConnection.port}
                </Text>
              )}
              <Select
                style={{ width: 200 }}
                placeholder="选择Redis连接"
                value={selectedConnectionId}
                onChange={(value) => {
                  setSelectedConnectionId(value);
                  setSelectedKey(null);
                  setKeyValue(null);
                  setSelectedKeys([]);
                  setSelectedTreeKeys([]);
                }}
                showSearch
                filterOption={(input, option) => {
                  const conn = connections.find((c) => c.id === option?.value);
                  if (!conn) return false;
                  const searchText = input.toLowerCase();
                  return (
                    conn.name?.toLowerCase().includes(searchText) ||
                    conn.host?.toLowerCase().includes(searchText) ||
                    false
                  );
                }}
              >
                {connections.map((conn) => (
                  <Select.Option key={conn.id} value={conn.id}>
                    {conn.name}
                  </Select.Option>
                ))}
              </Select>
            </Space>
          </Col>
          <Col>
            <Space>
              <span>Database:</span>
              <Select
                style={{ width: 150 }}
                value={selectedDatabase}
                onChange={(value) => {
                  setSelectedDatabase(value);
                  setSelectedKey(null);
                  setKeyValue(null);
                  setSelectedKeys([]);
                  setSelectedTreeKeys([]);
                  if (databaseKeyCounts[value] !== undefined) {
                    setKeyCount(databaseKeyCounts[value]);
                  }
                }}
              >
                {Array.from({ length: 16 }, (_, i) => {
                  /* @AI-Begin x3Lp7 20260929 Claude Code */
                  // 计数未知（节点访问失败）时显示 ?，不再兜底成具有“空库”含义的 0
                  const count = databaseKeyCounts[i];
                  return (
                    <Select.Option key={i} value={i}>
                      {count !== undefined ? `DB${i} (${count})` : `DB${i} (?)`}
                    </Select.Option>
                  );
                  /* @AI-End x3Lp7 20260929 Claude Code */
                })}
              </Select>
            </Space>
          </Col>
          <Col flex="auto" />
          <Col>
            <Space>
              <Button icon={<PlusOutlined />} type="primary" onClick={() => setNewKeyModalVisible(true)}>
                新建键
              </Button>
              <Button icon={<ReloadOutlined />} onClick={handleRefresh}>
                刷新
              </Button>
              <Popconfirm
                title="确定要清空当前database吗？"
                onConfirm={handleFlushDatabase}
                okText="确定"
                cancelText="取消"
              >
                <Button icon={<ClearOutlined />} danger>
                  清空当前DB
                </Button>
              </Popconfirm>
            </Space>
          </Col>
        </Row>
      </Card>

      {/* 主内容区域 - 左右分栏 */}
      <Row gutter={16} style={{ flex: 1, minHeight: 0 }}>
        {/* 左侧 - Key列表 */}
        <Col span={10} style={{ display: 'flex', flexDirection: 'column' }}>
          <Card
            title={
              <Space>
                <span>Key列表</span>
                <Switch
                  checkedChildren="树"
                  unCheckedChildren="表"
                  checked={viewMode === 'tree'}
                  onChange={(checked) => setViewMode(checked ? 'tree' : 'table')}
                  size="small"
                />
              </Space>
            }
            size="small"
            style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
            bodyStyle={{ flex: 1, display: 'flex', flexDirection: 'column', padding: 12 }}
          >
            <Space style={{ marginBottom: 12 }}>
              <Input
                placeholder="Enter To Search"
                prefix={<SearchOutlined />}
                value={searchPattern}
                onChange={(e) => setSearchPattern(e.target.value)}
                onPressEnter={handleSearch}
                style={{ width: 300 }}
                suffix={
                  <Tooltip title="按Enter搜索">
                    <Button type="text" size="small" icon={<SearchOutlined />} onClick={handleSearch} />
                  </Tooltip>
                }
              />
              {selectedKeys.length > 0 && (
                <Popconfirm
                  title={`确定要删除选中的 ${selectedKeys.length} 个key吗？`}
                  onConfirm={() => handleDeleteKeys(selectedKeys as string[])}
                  okText="确定"
                  cancelText="取消"
                >
                  <Button danger icon={<DeleteOutlined />}>
                    删除选中
                  </Button>
                </Popconfirm>
              )}
            </Space>
            {viewMode === 'tree' ? (
              <div style={{ flex: 1, overflow: 'auto' }}>
                <Tree
                  showLine
                  defaultExpandAll={false}
                  expandedKeys={expandedTreeKeys}
                  selectedKeys={selectedTreeKeys}
                  onExpand={handleTreeExpand}
                  onSelect={handleTreeSelect}
                  treeData={treeData}
                />
              </div>
            ) : (
              <Table
                columns={keyColumns}
                dataSource={keys}
                loading={keysLoading}
                rowKey="key"
                size="small"
                pagination={{
                  ...pagination,
                  showSizeChanger: true,
                  showTotal: (total) => `共 ${total} 条`,
                  onChange: (page, pageSize) => {
                    const newPagination = { ...pagination, current: page, pageSize };
                    setPagination(newPagination);
                    loadKeysWithPagination(page, pageSize);
                  },
                }}
                rowSelection={{
                  selectedRowKeys: selectedKeys,
                  onChange: (keys) => setSelectedKeys(keys),
                }}
                onRow={(record) => ({
                  onClick: () => handleKeySelect(record.key),
                  style: {
                    cursor: 'pointer',
                    backgroundColor: selectedKey === record.key ? '#e6f7ff' : undefined,
                  },
                })}
                style={{ flex: 1, overflow: 'auto' }}
              />
            )}
          </Card>
        </Col>

        {/* 右侧 - 值展示 */}
        <Col span={14} style={{ display: 'flex', flexDirection: 'column' }}>
          <Card
            title={
              selectedKey ? (
                <Space>
                  <Text code>{selectedKey}</Text>
                  {keyValue && (
                    <>
                      <Tag color={getTypeColor(keyValue.type)}>{keyValue.type.toUpperCase()}</Tag>
                      {keyValue.ttl > 0 && <Text type="secondary">TTL {keyValue.ttl}</Text>}
                    </>
                  )}
                </Space>
              ) : (
                '值详情'
              )
            }
            size="small"
            style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
            bodyStyle={{ flex: 1, overflow: 'auto', padding: 12 }}
            loading={valueLoading}
          >
            {renderValueDisplay()}
          </Card>
        </Col>
      </Row>

      {/* 编辑弹窗 */}
      <Modal
        title="编辑值"
        open={editModalVisible}
        onOk={handleEditSave}
        onCancel={() => setEditModalVisible(false)}
        width={800}
        destroyOnClose
      >
        <Form form={editForm} layout="vertical">
          <Form.Item name="type" label="类型">
            <Select disabled>
              <Select.Option value="string">STRING</Select.Option>
              <Select.Option value="list">LIST</Select.Option>
              <Select.Option value="set">SET</Select.Option>
              <Select.Option value="hash">HASH</Select.Option>
              <Select.Option value="zset">ZSET</Select.Option>
            </Select>
          </Form.Item>
          {renderEditForm()}
          <Form.Item name="ttl" label="TTL (秒，留空表示不设置)">
            <InputNumber min={-1} style={{ width: '100%' }} placeholder="留空表示不修改" />
          </Form.Item>
        </Form>
      </Modal>

      {/* 新建键弹窗 */}
      <Modal
        title="新建键"
        open={newKeyModalVisible}
        onOk={handleNewKey}
        onCancel={() => {
          setNewKeyModalVisible(false);
          newKeyForm.resetFields();
        }}
        width={800}
        destroyOnClose
      >
        <Form form={newKeyForm} layout="vertical">
          <Form.Item name="key" label="Key" rules={[{ required: true, message: '请输入key名称' }]}>
            <Input placeholder="例如: user:123" />
          </Form.Item>
          <Form.Item name="type" label="类型" initialValue="string" rules={[{ required: true }]}>
            <Select>
              <Select.Option value="string">STRING</Select.Option>
              <Select.Option value="list">LIST</Select.Option>
              <Select.Option value="set">SET</Select.Option>
              <Select.Option value="hash">HASH</Select.Option>
              <Select.Option value="zset">ZSET</Select.Option>
            </Select>
          </Form.Item>
          {(() => {
            const type = newKeyForm.getFieldValue('type');
            switch (type) {
              case 'string':
                return (
                  <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
                    <TextArea rows={6} />
                  </Form.Item>
                );
              case 'list':
              case 'set':
                return (
                  <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
                    <ListEditor />
                  </Form.Item>
                );
              case 'hash':
                return (
                  <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
                    <HashEditor />
                  </Form.Item>
                );
              case 'zset':
                return (
                  <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
                    <ZSetEditor />
                  </Form.Item>
                );
              default:
                return null;
            }
          })()}
          <Form.Item name="ttl" label="TTL (秒，留空表示不设置)">
            <InputNumber min={-1} style={{ width: '100%' }} placeholder="留空表示永不过期" />
          </Form.Item>
        </Form>
      </Modal>

      {/* Hash字段编辑模态框 */}
      <Modal
        title="Edit Line"
        open={hashFieldEditModalVisible}
        onCancel={() => {
          setHashFieldEditModalVisible(false);
          setEditingHashField(null);
          setHashFieldEditValue('');
        }}
        onOk={async () => {
          if (!editingHashField || selectedConnectionId === undefined) return;
          try {
            // 根据格式转换值
            let finalValue = hashFieldEditValue;
            if (hashFieldEditFormat === 'hex') {
              // 从十六进制转换回字符串
              finalValue = hexToString(hashFieldEditValue);
            } else if (hashFieldEditFormat === 'binary') {
              // 二进制格式需要特殊处理，这里简化处理
              message.warning('二进制格式编辑暂不支持，请使用Text格式');
              return;
            } else if (hashFieldEditFormat === 'msgpack' || hashFieldEditFormat === 'phpserialize' || hashFieldEditFormat === 'javaserialize' || hashFieldEditFormat === 'pickle') {
              // 这些格式从十六进制转换回字符串
              finalValue = hexToString(hashFieldEditValue);
            }

            await updateRedisHashField({
              connectionId: selectedConnectionId,
              database: selectedDatabase,
              key: editingHashField.key,
              field: editingHashField.field,
              value: finalValue,
            });
            message.success('更新成功');
            setHashFieldEditModalVisible(false);
            setEditingHashField(null);
            setHashFieldEditValue('');
            loadValue();
            loadKeys();
          } catch (error: any) {
            message.error('更新失败: ' + error.message);
          }
        }}
        width={900}
        destroyOnClose
        okText="OK"
        cancelText="Cancel"
      >
        {editingHashField && (
          <div>
            <Form layout="vertical">
              <Form.Item label="Field">
                <Input value={editingHashField.field} readOnly />
              </Form.Item>
              <Form.Item label="Value">
                <div>
                  <div style={{ marginBottom: 12 }}>
                    <Space>
                      <Select
                        value={hashFieldEditFormat}
                        onChange={async (format) => {
                          setHashFieldEditFormat(format);
                          // 根据格式转换显示值
                          if (format === 'hex') {
                            setHashFieldEditValue(stringToHex(editingHashField.value));
                            setHashFieldDeserializedValue(null);
                          } else if (format === 'binary') {
                            setHashFieldEditValue(stringToBinary(editingHashField.value));
                            setHashFieldDeserializedValue(null);
                          } else if (format === 'json') {
                            try {
                              const parsed = JSON.parse(editingHashField.value);
                              setHashFieldEditValue(JSON.stringify(parsed, null, 2));
                              setHashFieldDeserializedValue(parsed);
                            } catch {
                              setHashFieldEditValue(editingHashField.value);
                              setHashFieldDeserializedValue(null);
                            }
                          } else if (format === 'javaserialize') {
                            // Java序列化：调用后端API反序列化
                            setHashFieldDeserializing(true);
                            try {
                              const result = await deserializeRedisValue({
                                connectionId: selectedConnectionId!,
                                database: selectedDatabase,
                                key: editingHashField.key,
                                field: editingHashField.field,
                                format: 'javaserialize',
                              });
                              const deserialized = result.data;
                              setHashFieldDeserializedValue(deserialized);
                              setHashFieldEditValue(JSON.stringify(deserialized, null, 2));
                            } catch (error: any) {
                              message.error('反序列化失败: ' + error.message);
                              setHashFieldEditValue(stringToHex(editingHashField.value));
                              setHashFieldDeserializedValue(null);
                            } finally {
                              setHashFieldDeserializing(false);
                            }
                          } else if (format === 'msgpack' || format === 'phpserialize' || format === 'pickle') {
                            // 这些格式暂时显示为十六进制
                            setHashFieldEditValue(stringToHex(editingHashField.value));
                            setHashFieldDeserializedValue(null);
                          } else {
                            setHashFieldEditValue(editingHashField.value);
                            setHashFieldDeserializedValue(null);
                          }
                        }}
                        style={{ width: 150 }}
                        loading={hashFieldDeserializing}
                      >
                        <Select.Option value="text">Text</Select.Option>
                        <Select.Option value="hex">Hex</Select.Option>
                        <Select.Option value="json">JSON</Select.Option>
                        <Select.Option value="binary">Binary</Select.Option>
                        <Select.Option value="msgpack">Msgpack</Select.Option>
                        <Select.Option value="phpserialize">PHPSerialize</Select.Option>
                        <Select.Option value="javaserialize">JavaSerialize</Select.Option>
                        <Select.Option value="pickle">Pickle</Select.Option>
                      </Select>
                      <Text type="secondary">
                        Size: {formatSize(new Blob([hashFieldEditValue]).size)}
                      </Text>
                      <Button
                        size="small"
                        icon={<CopyOutlined />}
                        onClick={async () => {
                          const success = await copyToClipboard(hashFieldEditValue);
                          if (success) {
                            message.success('已复制到剪贴板');
                          }
                        }}
                      >
                        Copy
                      </Button>
                    </Space>
                  </div>
                  {hashFieldDeserializing ? (
                    <div style={{ textAlign: 'center', padding: 40 }}>
                      <Text type="secondary">正在反序列化...</Text>
                    </div>
                  ) : (hashFieldEditFormat === 'json' && hashFieldDeserializedValue) || (hashFieldEditFormat === 'javaserialize' && hashFieldDeserializedValue) ? (
                    <div
                      style={{
                        maxHeight: 400,
                        overflow: 'auto',
                        padding: 12,
                        background: '#1e1e1e',
                        borderRadius: 4,
                        marginBottom: 12,
                      }}
                    >
                      <JSONTree
                        data={hashFieldDeserializedValue}
                        defaultExpanded={true}
                      />
                    </div>
                  ) : (
                    <TextArea
                      value={hashFieldEditValue}
                      onChange={(e) => setHashFieldEditValue(e.target.value)}
                      rows={12}
                      style={{
                        fontFamily: 'Consolas, Monaco, "Courier New", monospace',
                        fontSize: 13,
                      }}
                    />
                  )}
                </div>
              </Form.Item>
            </Form>
          </div>
        )}
      </Modal>
    </div>
  );
};

// List/Set编辑器组件
const ListEditor: React.FC<{ value?: string[]; onChange?: (value: string[]) => void }> = ({
  value = [],
  onChange,
}) => {
  const [items, setItems] = useState<string[]>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, ''];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, newValue: string) => {
    const newItems = [...items];
    newItems[index] = newValue;
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }}>
          <Input
            value={item}
            onChange={(e) => handleChange(index, e.target.value)}
            placeholder={`项目 ${index + 1}`}
            style={{ flex: 1 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加项目
      </Button>
    </div>
  );
};

// Hash编辑器组件
const HashEditor: React.FC<{
  value?: Array<{ key: string; value: string }>;
  onChange?: (value: Array<{ key: string; value: string }>) => void;
}> = ({ value = [], onChange }) => {
  const [items, setItems] = useState<Array<{ key: string; value: string }>>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, { key: '', value: '' }];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, field: 'key' | 'value', newValue: string) => {
    const newItems = [...items];
    newItems[index] = { ...newItems[index], [field]: newValue };
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }} align="baseline">
          <Input
            value={item.key}
            onChange={(e) => handleChange(index, 'key', e.target.value)}
            placeholder="键"
            style={{ width: 200 }}
          />
          <Input
            value={item.value}
            onChange={(e) => handleChange(index, 'value', e.target.value)}
            placeholder="值"
            style={{ flex: 1 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加字段
      </Button>
    </div>
  );
};

// ZSet编辑器组件
const ZSetEditor: React.FC<{
  value?: RedisZSetItem[];
  onChange?: (value: RedisZSetItem[]) => void;
}> = ({ value = [], onChange }) => {
  const [items, setItems] = useState<RedisZSetItem[]>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, { member: '', score: 0 }];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, field: 'member' | 'score', newValue: string | number) => {
    const newItems = [...items];
    newItems[index] = { ...newItems[index], [field]: newValue };
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }} align="baseline">
          <Input
            value={item.member}
            onChange={(e) => handleChange(index, 'member', e.target.value)}
            placeholder="成员"
            style={{ flex: 1 }}
          />
          <InputNumber
            value={item.score}
            onChange={(val) => handleChange(index, 'score', val || 0)}
            placeholder="分数"
            style={{ width: 150 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加成员
      </Button>
    </div>
  );
};

export default RedisManager;
