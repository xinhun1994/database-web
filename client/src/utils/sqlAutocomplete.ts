// SQL 自动补全服务
import api from './api';
import { ConnectionConfig, AISuggestion } from '../types';

// 数据库关键字列表
const SQL_KEYWORDS: Record<string, string[]> = {
  // 通用 SQL 关键字
  common: [
    'SELECT', 'FROM', 'WHERE', 'INSERT', 'INTO', 'VALUES', 'UPDATE', 'SET', 'DELETE',
    'CREATE', 'ALTER', 'DROP', 'TABLE', 'VIEW', 'INDEX', 'DATABASE', 'SCHEMA',
    'JOIN', 'INNER', 'LEFT', 'RIGHT', 'FULL', 'OUTER', 'ON', 'AS', 'AND', 'OR', 'NOT',
    'ORDER', 'BY', 'GROUP', 'HAVING', 'DISTINCT', 'UNION', 'ALL', 'LIMIT', 'OFFSET',
    'COUNT', 'SUM', 'AVG', 'MAX', 'MIN', 'CASE', 'WHEN', 'THEN', 'ELSE', 'END',
    'IS', 'NULL', 'LIKE', 'IN', 'EXISTS', 'BETWEEN', 'IN', 'AS',
    'ASC', 'DESC', 'PRIMARY', 'KEY', 'FOREIGN', 'REFERENCES', 'CONSTRAINT',
    'COMMIT', 'ROLLBACK', 'TRANSACTION', 'BEGIN', 'END',
  ],
  // Oracle 关键字
  oracle: [
    'ROWNUM', 'ROWID', 'DUAL', 'SYSDATE', 'SYSTIMESTAMP', 'NVL', 'DECODE',
    'CONNECT', 'BY', 'PRIOR', 'START', 'WITH', 'LEVEL', 'ROWNUM',
    'MERGE', 'USING', 'MATCHED', 'WHEN', 'THEN',
    'PARTITION', 'OVER', 'RANK', 'DENSE_RANK', 'ROW_NUMBER',
    'PIVOT', 'UNPIVOT', 'MODEL', 'KEEP', 'FIRST', 'LAST',
    'EXISTS', 'NOT', 'EXISTS', 'ANY', 'SOME', 'ALL',
  ],
  // MySQL 关键字
  mysql: [
    'AUTO_INCREMENT', 'ENGINE', 'CHARSET', 'COLLATE', 'DEFAULT',
    'IF', 'EXISTS', 'IF', 'NOT', 'EXISTS',
    'REPLACE', 'IGNORE', 'ON', 'DUPLICATE', 'KEY', 'UPDATE',
    'SHOW', 'DATABASES', 'TABLES', 'COLUMNS', 'INDEXES',
    'EXPLAIN', 'DESCRIBE', 'DESC',
    'LOCK', 'UNLOCK', 'TABLES',
    'TRUNCATE', 'TABLE',
  ],
  // DM 关键字
  dm: [
    'IDENTITY', 'CLUSTER', 'PRIMARY', 'KEY',
    'PARTITION', 'BY', 'RANGE', 'HASH', 'LIST',
    'SEQUENCE', 'NEXTVAL', 'CURRVAL',
    'SYSDATE', 'SYSTIMESTAMP', 'NVL', 'DECODE',
  ],
  // GaussDB 关键字（偏 PostgreSQL 风格，取常用子集）
  gaussdb: [
    'RETURNING', 'ILIKE',
    'WITH', 'RECURSIVE',
    'SERIAL', 'BIGSERIAL',
    'BOOLEAN', 'TRUE', 'FALSE',
    'NOW', 'CURRENT_DATE', 'CURRENT_TIMESTAMP',
    'EXPLAIN', 'ANALYZE',
  ],
};

// 获取数据库关键字
export const getKeywords = (databaseType?: string): string[] => {
  const keywords = [...SQL_KEYWORDS.common];
  if (databaseType) {
    const dbKeywords = SQL_KEYWORDS[databaseType.toLowerCase()] || [];
    keywords.push(...dbKeywords);
  }
  return Array.from(new Set(keywords)); // 去重
};

// 获取表名列表
export const getTables = async (connectionId: number, schema?: string): Promise<string[]> => {
  try {
    const params = schema ? { schema } : {};
    const result = await api.get(`/object/${connectionId}/tables`, { params });
    const tables = result.data || [];
    return tables.map((table: any) => table.tableName || table.TABLE_NAME || table.name).filter(Boolean);
  } catch (error) {
    console.error('获取表列表失败:', error);
    return [];
  }
};

// 获取视图名列表
export const getViews = async (connectionId: number, schema?: string): Promise<string[]> => {
  try {
    const params = schema ? { schema } : {};
    const result = await api.get(`/object/${connectionId}/views`, { params });
    const views = result.data || [];
    return views.map((view: any) => view.viewName || view.VIEW_NAME || view.name).filter(Boolean);
  } catch (error) {
    console.error('获取视图列表失败:', error);
    return [];
  }
};

// 获取字段名列表
export const getColumns = async (connectionId: number, tableName: string, schema?: string): Promise<string[]> => {
  try {
    const params: any = { tableName };
    if (schema) {
      params.schema = schema;
    }
    const result = await api.get(`/object/${connectionId}/table-structure`, { params });
    const columns = result.data?.columns || [];
    return columns.map((col: any) => col.columnName || col.COLUMN_NAME || col.name).filter(Boolean);
  } catch (error) {
    console.error('获取字段列表失败:', error);
    return [];
  }
};

// 从 SQL 中解析表名（用于获取字段）
export const parseTableName = (sql: string, offset: number): string | null => {
  // 获取当前位置之前的 SQL
  const beforePosition = sql.substring(0, offset);
  
  // 查找最近的 FROM 或 JOIN 关键字
  const fromMatch = beforePosition.match(/(?:FROM|JOIN)\s+([\w.]+)/gi);
  if (fromMatch && fromMatch.length > 0) {
    // 取最后一个匹配的表名
    const lastMatch = fromMatch[fromMatch.length - 1];
    const tableName = lastMatch.replace(/(?:FROM|JOIN)\s+/i, '').trim();
    // 移除可能的别名（空格后的部分）
    const spaceIndex = tableName.indexOf(' ');
    return spaceIndex > 0 ? tableName.substring(0, spaceIndex) : tableName;
  }
  
  // 查找 UPDATE 语句中的表名
  const updateMatch = beforePosition.match(/UPDATE\s+([\w.]+)/i);
  if (updateMatch) {
    return updateMatch[1].trim();
  }
  
  return null;
};

// 缓存表、视图、字段信息
const cache: Record<string, {
  tables: string[];
  views: string[];
  columns: Record<string, string[]>;
  timestamp: number;
}> = {};

const CACHE_DURATION = 5 * 60 * 1000; // 5分钟缓存

// 获取缓存键
const getCacheKey = (connectionId: number, schema?: string): string => {
  return `${connectionId}_${schema || 'default'}`;
};

// 清除缓存
export const clearCache = (connectionId: number, schema?: string): void => {
  const key = getCacheKey(connectionId, schema);
  delete cache[key];
};

// 获取所有补全项（带缓存）
export const getAllCompletions = async (
  connectionId: number,
  connection?: ConnectionConfig
): Promise<{
  keywords: string[];
  tables: string[];
  views: string[];
  getColumns: (tableName: string) => Promise<string[]>;
}> => {
  if (!connectionId) {
    return {
      keywords: getKeywords(),
      tables: [],
      views: [],
      getColumns: async () => [],
    };
  }

  const schema = connection?.schema;
  const cacheKey = getCacheKey(connectionId, schema);
  const cached = cache[cacheKey];
  const now = Date.now();

  // 如果缓存有效，直接返回
  if (cached && now - cached.timestamp < CACHE_DURATION) {
    return {
      keywords: getKeywords(connection?.databaseType),
      tables: cached.tables,
      views: cached.views,
      getColumns: async (tableName: string) => {
        if (cached.columns[tableName]) {
          return cached.columns[tableName];
        }
        // 如果缓存中没有，则获取
        const columns = await getColumns(connectionId, tableName, schema);
        cached.columns[tableName] = columns;
        return columns;
      },
    };
  }

  // 获取表名和视图名
  const [tables, views] = await Promise.all([
    getTables(connectionId, schema),
    getViews(connectionId, schema),
  ]);

  // 更新缓存
  cache[cacheKey] = {
    tables,
    views,
    columns: {},
    timestamp: now,
  };

  return {
    keywords: getKeywords(connection?.databaseType),
    tables,
    views,
    getColumns: async (tableName: string) => {
      const cached = cache[cacheKey];
      if (cached.columns[tableName]) {
        return cached.columns[tableName];
      }
      const columns = await getColumns(connectionId, tableName, schema);
      cached.columns[tableName] = columns;
      return columns;
    },
  };
};

// 获取AI智能补全建议
export const getAISuggestions = async (
  connectionId: number,
  context: string,
  position: { line: number; column: number },
  fullSql?: string
): Promise<AISuggestion[]> => {
  if (!connectionId || !context.trim()) {
    return [];
  }
  try {
    const response = await api.post('/ai/sql/autocomplete', {
      connectionId,
      context,
      position,
      fullSql,
    });
    return response.data?.suggestions || [];
  } catch (error) {
    console.error('获取AI补全建议失败:', error);
    return [];
  }
};

