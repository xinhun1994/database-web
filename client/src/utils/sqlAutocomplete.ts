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
  // @AI-Begin PgFa1 20260721 Claude
  // PostgreSQL 关键字（与 GaussDB 同为 Postgres 系，复用同一关键字集）
  postgresql: [
    'RETURNING', 'ILIKE',
    'WITH', 'RECURSIVE',
    'SERIAL', 'BIGSERIAL',
    'BOOLEAN', 'TRUE', 'FALSE',
    'NOW', 'CURRENT_DATE', 'CURRENT_TIMESTAMP',
    'EXPLAIN', 'ANALYZE',
  ],
  // @AI-End PgFa1 20260721 Claude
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
    console.log(`[getColumns] 调用API: /object/${connectionId}/table-structure`, { params });
    const result = await api.get(`/object/${connectionId}/table-structure`, { params });
    console.log(`[getColumns] API响应:`, result.data);
    
    // 检查响应数据
    if (!result.data) {
      console.warn(`[getColumns] API响应数据为空`);
      return [];
    }
    
    const columns = result.data.columns || [];
    console.log(`[getColumns] 原始字段数据:`, columns);
    
    if (columns.length === 0) {
      console.warn(`[getColumns] 字段数组为空，表名: ${tableName}, schema: ${schema}`);
    }
    
    const columnNames = columns.map((col: any) => {
      // 尝试多种可能的字段名格式
      return col.columnName || col.COLUMN_NAME || col.name || col.column_name || col.COLUMN_NAME_ || col.NAME;
    }).filter(Boolean);
    
    console.log(`[getColumns] 提取的字段名 (${columnNames.length}个):`, columnNames);
    return columnNames;
  } catch (error: any) {
    console.error('[getColumns] 获取字段列表失败:', error);
    console.error('[getColumns] 错误详情:', {
      message: error?.message,
      response: error?.response?.data,
      status: error?.response?.status,
      tableName,
      schema,
    });
    return [];
  }
};

// 解析SQL中的表别名映射关系（别名 -> 表名）
export const parseTableAliasMap = (sql: string, offset: number): Map<string, string> => {
  const aliasMap = new Map<string, string>();
  // 获取当前位置之前的 SQL
  const beforePosition = sql.substring(0, offset);
  
  // 匹配 FROM table_name alias 或 FROM table_name AS alias 格式
  // 也匹配 JOIN table_name alias 或 JOIN table_name AS alias 格式
  // 支持 schema.table_name 格式
  // 表名和别名都支持下划线等字符
  
  // 使用更简单直接的正则表达式
  // 匹配模式1: FROM table_name alias (无AS，别名紧跟在表名后)
  // 匹配模式2: FROM table_name AS alias (有AS)
  const patterns = [
    // 匹配 FROM/JOIN table_name alias (无AS)
    // 表名和别名之间至少有一个空格，别名后面可能是空格、逗号、WHERE等关键字
    /\b(?:FROM|JOIN|INNER\s+JOIN|LEFT\s+JOIN|RIGHT\s+JOIN|FULL\s+JOIN|OUTER\s+JOIN)\s+([a-zA-Z_][\w.]*?)\s+([a-zA-Z_][\w]*)(?=\s|$|,|WHERE|JOIN|ON|GROUP|ORDER|HAVING|LIMIT)/gi,
    // 匹配 FROM/JOIN table_name AS alias (有AS)
    /\b(?:FROM|JOIN|INNER\s+JOIN|LEFT\s+JOIN|RIGHT\s+JOIN|FULL\s+JOIN|OUTER\s+JOIN)\s+([a-zA-Z_][\w.]*?)\s+AS\s+([a-zA-Z_][\w]*)(?=\s|$|,|WHERE|JOIN|ON|GROUP|ORDER|HAVING|LIMIT)/gi,
  ];
  
  patterns.forEach((pattern, index) => {
    // 重置正则表达式的 lastIndex
    pattern.lastIndex = 0;
    let match;
    while ((match = pattern.exec(beforePosition)) !== null) {
      const tableName = match[1] ? match[1].trim() : null;
      const alias = match[2] ? match[2].trim() : null;
      
      if (alias && tableName) {
        // 移除表名中的schema部分（如果有），只保留表名
        const pureTableName = tableName.includes('.') 
          ? tableName.split('.').pop() || tableName 
          : tableName;
        aliasMap.set(alias.toLowerCase(), pureTableName);
        // 调试日志
        console.log(`[别名解析] 找到别名映射: ${alias} -> ${pureTableName} (原始表名: ${tableName}, 模式: ${index + 1})`);
      }
    }
  });
  
  console.log(`[别名解析] 最终别名映射:`, Array.from(aliasMap.entries()));
  return aliasMap;
};

// 从 SQL 中解析表名（用于获取字段）
// 支持根据别名解析表名
export const parseTableName = (sql: string, offset: number): string | null => {
  // 获取当前位置之前的 SQL
  const beforePosition = sql.substring(0, offset);
  
  // 检查是否在输入别名. 的情况（例如：a. 或 a.col）
  // 匹配模式：标识符后面跟点号，可能是别名.字段
  // 使用 \S+ 匹配非空白字符，支持表名和别名中的下划线等字符
  const aliasDotMatch = beforePosition.match(/([\w]+)\.([\w]*)$/);
  if (aliasDotMatch) {
    const potentialAlias = aliasDotMatch[1].trim().toLowerCase();
    console.log(`[表名解析] 检测到别名点号: ${potentialAlias}.`);
    console.log(`[表名解析] 当前SQL片段:`, beforePosition.substring(Math.max(0, beforePosition.length - 100)));
    
    // 解析别名映射（只解析一次）
    const aliasMap = parseTableAliasMap(sql, offset);
    
    // 调试日志
    console.log(`[表名解析] 别名映射结果:`, Array.from(aliasMap.entries()));
    
    // 如果找到别名对应的表名，返回表名
    if (aliasMap.has(potentialAlias)) {
      const tableName = aliasMap.get(potentialAlias) || null;
      console.log(`[表名解析] 找到表名: ${tableName} (通过别名: ${potentialAlias})`);
      return tableName;
    } else {
      console.log(`[表名解析] 未找到别名 ${potentialAlias} 对应的表名`);
      console.log(`[表名解析] 可用的别名:`, Array.from(aliasMap.keys()));
    }
  }
  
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
        // 如果缓存中有且不为空，直接返回
        if (cached.columns[tableName] && cached.columns[tableName].length > 0) {
          console.log(`[getColumns缓存] 使用缓存: ${tableName} -> ${cached.columns[tableName].length} 个字段`);
          return cached.columns[tableName];
        }
        // 如果缓存中没有该表名，或者缓存为空数组（可能是之前的查询失败），则重新获取
        const hasCachedEmpty = cached.columns.hasOwnProperty(tableName) && cached.columns[tableName].length === 0;
        if (hasCachedEmpty) {
          console.log(`[getColumns缓存] 缓存为空数组，重新查询: ${tableName}`);
        } else {
          console.log(`[getColumns缓存] 缓存未命中，重新获取: ${tableName}`);
        }
        console.log(`[getColumns缓存] 调用API: connectionId=${connectionId}, schema=${schema}, tableName=${tableName}`);
        const columns = await getColumns(connectionId, tableName, schema);
        // 更新缓存
        cached.columns[tableName] = columns;
        if (columns.length > 0) {
          console.log(`[getColumns缓存] 更新缓存: ${tableName} -> ${columns.length} 个字段`);
        } else {
          console.warn(`[getColumns缓存] 获取到的字段为空，已更新缓存: ${tableName}`);
        }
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
      // 如果缓存中有且不为空，直接返回
      if (cached.columns[tableName] && cached.columns[tableName].length > 0) {
        console.log(`[getColumns缓存] 使用缓存: ${tableName} -> ${cached.columns[tableName].length} 个字段`);
        return cached.columns[tableName];
      }
      // 如果缓存中没有该表名，或者缓存为空数组（可能是之前的查询失败），则重新获取
      const hasCachedEmpty = cached.columns.hasOwnProperty(tableName) && cached.columns[tableName].length === 0;
      if (hasCachedEmpty) {
        console.log(`[getColumns缓存] 缓存为空数组，重新查询: ${tableName}`);
      } else {
        console.log(`[getColumns缓存] 缓存未命中，重新获取: ${tableName}`);
      }
      console.log(`[getColumns缓存] 调用API: connectionId=${connectionId}, schema=${schema}, tableName=${tableName}`);
      const columns = await getColumns(connectionId, tableName, schema);
      // 更新缓存
      cached.columns[tableName] = columns;
      if (columns.length > 0) {
        console.log(`[getColumns缓存] 更新缓存: ${tableName} -> ${columns.length} 个字段`);
      } else {
        console.warn(`[getColumns缓存] 获取到的字段为空，已更新缓存: ${tableName}`);
      }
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

