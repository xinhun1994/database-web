/**
 * SQL脚本拆分工具
 * 将SQL文件内容拆分为多个SQL语句
 */
export interface SplitSqlStatement {
  index: number;
  sql: string;
}

/**
 * 拆分SQL脚本为多个SQL语句
 * 支持：
 * 1. 分号分隔的SQL语句
 * 2. Oracle的 / 分隔符（单独一行）
 * 3. 处理字符串中的分号（单引号和双引号）
 * 4. 处理注释（单行注释和块注释）
 * 5. 基本的PL/SQL块处理（BEGIN...END /）
 */
export const splitSqlScript = (script: string): SplitSqlStatement[] => {
  if (!script || !script.trim()) {
    return [];
  }

  const statements: SplitSqlStatement[] = [];
  
  // 统一换行符
  const normalizedScript = script.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  
  let currentStatement = '';
  let inSingleQuote = false;
  let inDoubleQuote = false;
  let inLineComment = false;
  let inBlockComment = false;
  let inPlSqlBlock = false; // 是否在PL/SQL块中
  
  const len = normalizedScript.length;
  
  for (let i = 0; i < len; i++) {
    const char = normalizedScript[i];
    const nextChar = i < len - 1 ? normalizedScript[i + 1] : '\0';
    const prevChar = i > 0 ? normalizedScript[i - 1] : '\0';
    const prevPrevChar = i > 1 ? normalizedScript[i - 2] : '\0';
    
    // 处理单行注释
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === '-' && nextChar === '-') {
      inLineComment = true;
      currentStatement += char;
      i++; // 跳过下一个字符
      if (i < len) {
        currentStatement += nextChar;
      }
      continue;
    }
    
    if (inLineComment) {
      currentStatement += char;
      if (char === '\n') {
        inLineComment = false;
      }
      continue;
    }
    
    // 处理块注释
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === '/' && nextChar === '*') {
      inBlockComment = true;
      currentStatement += char;
      i++; // 跳过下一个字符
      if (i < len) {
        currentStatement += nextChar;
      }
      continue;
    }
    
    if (inBlockComment) {
      currentStatement += char;
      if (char === '*' && nextChar === '/') {
        inBlockComment = false;
        i++; // 跳过下一个字符
        if (i < len) {
          currentStatement += nextChar;
        }
      }
      continue;
    }
    
    // 处理单引号字符串
    if (char === "'" && !inDoubleQuote && prevChar !== '\\') {
      inSingleQuote = !inSingleQuote;
      currentStatement += char;
      continue;
    }
    
    // 处理双引号字符串
    if (char === '"' && !inSingleQuote && prevChar !== '\\') {
      inDoubleQuote = !inDoubleQuote;
      currentStatement += char;
      continue;
    }
    
    // 检测PL/SQL块开始（DECLARE或BEGIN关键字）
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment) {
      const remaining = normalizedScript.substring(i).toUpperCase();
      if (remaining.startsWith('DECLARE') && 
          (remaining.length === 7 || !/[A-Z0-9_]/.test(remaining[7]))) {
        inPlSqlBlock = true;
      } else if (remaining.startsWith('BEGIN') && 
                 (remaining.length === 5 || !/[A-Z0-9_]/.test(remaining[5]))) {
        inPlSqlBlock = true;
      }
    }
    
    // 检查Oracle的 / 分隔符（单独一行，前后可能有空白）
    // 必须在非字符串、非注释状态下，且前面是换行或空白，后面是换行或文件结束
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === '/' && inPlSqlBlock) {
      // 检查前面是否是换行或文件开始
      const isAfterNewline = i === 0 || prevChar === '\n' || 
                             (prevChar === ' ' && (prevPrevChar === '\n' || i === 1));
      // 检查后面是否是换行或文件结束
      const isBeforeNewline = i === len - 1 || nextChar === '\n';
      
      if (isAfterNewline && isBeforeNewline) {
        // 找到 / 分隔符，结束当前PL/SQL块
        const sql = currentStatement.trim();
        if (sql) {
          statements.push({
            index: statements.length,
            sql: sql.replace(/\/\s*$/, '').trim(), // 移除末尾可能的 /
          });
        }
        currentStatement = '';
        inPlSqlBlock = false;
        continue; // 跳过 / 字符本身
      }
    }
    
    // 添加字符到当前语句
    currentStatement += char;
    
    // 检查语句结束（分号，但不在PL/SQL块中，也不在字符串和注释中）
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === ';' && !inPlSqlBlock) {
      const sql = currentStatement.trim();
      if (sql) {
        statements.push({
          index: statements.length,
          sql: sql.replace(/;\s*$/, '').trim(), // 移除末尾的分号
        });
      }
      currentStatement = '';
      continue;
    }
  }
  
  // 处理最后一个语句（文件结束时没有分号或/的情况）
  const lastSql = currentStatement.trim();
  if (lastSql) {
    statements.push({
      index: statements.length,
      sql: lastSql.replace(/[\/;]\s*$/, '').trim(),
    });
  }
  
  return statements;
};

