import { format } from 'sql-formatter';
import { ConnectionConfig } from '../types';

/**
 * 手动格式化单行 SQL（作为后备方案）
 * 在 sql-formatter 无法正确格式化时使用
 */
const manualFormatSql = (sql: string): string => {
  let formatted = sql.trim();
  
  // 在主要关键字前添加换行（使用单词边界确保准确匹配）
  const keywordPatterns = [
    /\b(UNION ALL)\b/gi,
    /\b(INNER JOIN|LEFT JOIN|RIGHT JOIN|FULL JOIN|OUTER JOIN)\b/gi,
    /\b(GROUP BY|ORDER BY)\b/gi,
    /\b(INSERT INTO|DELETE FROM)\b/gi,
    /\b(SELECT|FROM|WHERE|JOIN|ON|AND|OR|HAVING|UNION|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|EXEC|EXECUTE)\b/gi,
  ];
  
  // 按顺序处理，先处理长的关键字组合
  for (const pattern of keywordPatterns) {
    formatted = formatted.replace(pattern, (match, keyword) => {
      // 如果不在行首，在前面添加换行
      return `\n${keyword}`;
    });
  }
  
  // 在逗号后添加换行（用于字段列表，但不在字符串内）
  formatted = formatted.replace(/,\s+/g, ',\n  ');
  
  // 清理：移除行首的换行，然后重新整理
  formatted = formatted.replace(/^\n+/, '').replace(/\n{3,}/g, '\n\n');
  
  // 添加适当的缩进
  const lines = formatted.split('\n');
  const result: string[] = [];
  let indentLevel = 0;
  const indentSize = 2;
  
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line) {
      result.push('');
      continue;
    }
    
    // 确定当前行的缩进级别
    if (/^(FROM|WHERE|GROUP BY|ORDER BY|HAVING|UNION|UNION ALL|INSERT INTO|UPDATE|DELETE FROM|CREATE|ALTER|DROP)/i.test(line)) {
      indentLevel = 0;
    } else if (/^(JOIN|INNER JOIN|LEFT JOIN|RIGHT JOIN|FULL JOIN|OUTER JOIN|ON)/i.test(line)) {
      indentLevel = 1;
    } else if (/^(AND|OR)/i.test(line)) {
      indentLevel = 1;
    } else if (/^SELECT/i.test(line)) {
      indentLevel = 0;
    } else if (i > 0 && /^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)?/i.test(line)) {
      // 字段名或表名，保持当前缩进
    }
    
    const indent = ' '.repeat(indentLevel * indentSize);
    result.push(indent + line);
    
    // 调整下一行的缩进级别
    if (/^SELECT/i.test(line)) {
      indentLevel = 1;
    } else if (/^(FROM|WHERE|JOIN|INNER JOIN|LEFT JOIN|RIGHT JOIN|FULL JOIN|OUTER JOIN)/i.test(line)) {
      indentLevel = 1;
    }
  }
  
  return result.join('\n');
};

/**
 * 根据数据库类型获取 SQL 格式化语言
 */
const getFormatterLanguage = (databaseType?: string): string => {
  switch (databaseType?.toLowerCase()) {
    case 'mysql':
      return 'mysql';
    case 'oracle':
      return 'oracle';
    case 'postgresql':
    case 'postgres':
      return 'postgresql';
    case 'sqlite':
      return 'sqlite';
    case 'sqlserver':
    case 'mssql':
      return 'sql';
    case 'db2':
      return 'db2';
    case 'redshift':
      return 'redshift';
    case 'spark':
      return 'spark';
    case 'n1ql':
      return 'n1ql';
    default:
      return 'sql'; // 默认使用标准 SQL
  }
};

/**
 * 格式化 SQL 语句
 * @param sql 原始 SQL 语句
 * @param connection 连接配置（可选，用于确定数据库类型）
 * @param options 格式化选项（可选）
 */
export const formatSql = (
  sql: string,
  connection?: ConnectionConfig,
  options?: {
    indent?: string;
    uppercase?: boolean;
    linesBetweenQueries?: number;
    keywordCase?: 'upper' | 'lower' | 'preserve';
  }
): string => {
  if (!sql || !sql.trim()) {
    return sql;
  }

  try {
    const language = getFormatterLanguage(connection?.databaseType);
    
    // 使用 sql-formatter 支持的配置选项
    const defaultOptions: any = {
      language,
      tabWidth: 2, // Tab 宽度
      useTabs: false, // 不使用 Tab，使用空格
      keywordCase: options?.keywordCase || 'upper', // 关键字大小写：upper, lower, preserve
      linesBetweenQueries: options?.linesBetweenQueries ?? 2, // 查询之间的空行数
      indentStyle: 'standard', // 缩进样式：standard, tabularLeft, tabularRight
      denseOperators: false, // 操作符周围保留空格
      newlineBeforeSemicolon: false, // 分号前不换行
      logicalOperatorNewline: 'before', // 逻辑运算符前换行，确保 AND/OR 等操作符前换行
      expressionWidth: 50, // 表达式宽度，超过此宽度会换行（默认值通常较大，这里设置较小值以强制拆分）
    };

    // 格式化 SQL - sql-formatter 会自动识别 SQL 结构并将单行 SQL 格式化成多行
    const trimmedSql = sql.trim();
    let formatted: string;
    
    try {
      formatted = format(trimmedSql, defaultOptions);
      
      // 如果格式化后仍然是单行且SQL较长，使用手动格式化作为后备方案
      if ((formatted === trimmedSql || !formatted.includes('\n')) && trimmedSql.length > 50) {
        console.warn('sql-formatter未能拆分单行SQL，使用手动格式化后备方案');
        formatted = manualFormatSql(trimmedSql);
      }
    } catch (formatError) {
      // 如果格式化失败，尝试手动格式化
      console.warn('sql-formatter格式化失败，使用手动格式化后备方案:', formatError);
      formatted = manualFormatSql(trimmedSql);
    }
    
    return formatted;
  } catch (error) {
    console.error('SQL 格式化失败:', error);
    // 如果格式化失败，返回原始 SQL
    return sql;
  }
};

/**
 * 美化 SQL 语句（格式化 + 清理）
 */
export const beautifySql = (
  sql: string,
  connection?: ConnectionConfig
): string => {
  if (!sql || !sql.trim()) {
    return sql;
  }

  // 先格式化
  let formatted = formatSql(sql, connection);

  // 清理多余的空行（保留最多 2 个连续空行）
  formatted = formatted.replace(/\n{3,}/g, '\n\n');

  // 移除行尾空格
  formatted = formatted
    .split('\n')
    .map((line) => line.trimEnd())
    .join('\n');

  return formatted;
};

