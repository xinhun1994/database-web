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
 * 4. 处理注释（单行注释和块注释）- 注释不包含在SQL语句中
 * 5. PL/SQL块处理（BEGIN...END /）
 * 6. 存储过程、函数、触发器等的处理
 * 
 * 注意：此函数与后端SqlScriptParser的逻辑保持一致，注释内容不会包含在SQL语句中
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
  let blockDepth = 0; // PL/SQL块嵌套深度
  
  const len = normalizedScript.length;
  
  for (let i = 0; i < len; i++) {
    const char = normalizedScript[i];
    const nextChar = i < len - 1 ? normalizedScript[i + 1] : '\0';
    const prevChar = i > 0 ? normalizedScript[i - 1] : '\0';
    
    // 处理单行注释
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === '-' && nextChar === '-') {
      inLineComment = true;
      // 不添加注释符号到语句中，直接跳过
      i++; // 跳过第二个 '-'
      continue;
    }
    
    if (inLineComment) {
      // 注释内容不添加到语句中
      if (char === '\n') {
        inLineComment = false;
        // 换行符保留，用于保持语句结构
        currentStatement += char;
      }
      // 其他注释内容直接忽略
      continue;
    }
    
    // 处理块注释
    if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && 
        char === '/' && nextChar === '*') {
      inBlockComment = true;
      // 不添加注释符号到语句中，直接跳过
      i++; // 跳过 '*'
      continue;
    }
    
    if (inBlockComment) {
      // 注释内容不添加到语句中
      if (char === '*' && nextChar === '/') {
        inBlockComment = false;
        i++; // 跳过 '/'
      }
      // 其他注释内容直接忽略
      continue;
    }
    
    // 处理单引号字符串
    if (!inDoubleQuote && char === "'") {
      // 检查是否是转义的单引号（Oracle使用两个单引号表示转义）
      if (inSingleQuote && nextChar === "'") {
        currentStatement += char;
        currentStatement += nextChar;
        i++; // 跳过下一个字符
        continue;
      }
      inSingleQuote = !inSingleQuote;
      currentStatement += char;
      continue;
    }
    
    // 处理双引号字符串
    if (!inSingleQuote && char === '"') {
      inDoubleQuote = !inDoubleQuote;
      currentStatement += char;
      continue;
    }
    
    // 在字符串中，直接添加字符
    if (inSingleQuote || inDoubleQuote) {
      currentStatement += char;
      continue;
    }
    
    // 处理PL/SQL块（DECLARE...BEGIN...END）和存储过程/函数等
    // 只在非注释、非字符串状态下检测关键字
    if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote) {
      // 检查当前位置是否在单词边界
      const isWordBoundary = i === 0 || !/[A-Za-z0-9_]/.test(normalizedScript[i - 1]);
      
      if (isWordBoundary) {
        const remaining = normalizedScript.substring(i);
        const upperRemaining = remaining.toUpperCase();
        
        // 检测CREATE OR REPLACE PROCEDURE/FUNCTION/TRIGGER/PACKAGE/TYPE等（存储过程、函数等）
        if ((upperRemaining.startsWith('CREATE OR REPLACE PROCEDURE') && 
             (remaining.length === 27 || !/[A-Za-z0-9_]/.test(remaining[27]))) ||
            (upperRemaining.startsWith('CREATE PROCEDURE') && 
             (remaining.length === 16 || !/[A-Za-z0-9_]/.test(remaining[16]))) ||
            (upperRemaining.startsWith('CREATE OR REPLACE FUNCTION') && 
             (remaining.length === 26 || !/[A-Za-z0-9_]/.test(remaining[26]))) ||
            (upperRemaining.startsWith('CREATE FUNCTION') && 
             (remaining.length === 15 || !/[A-Za-z0-9_]/.test(remaining[15]))) ||
            (upperRemaining.startsWith('CREATE OR REPLACE TRIGGER') && 
             (remaining.length === 25 || !/[A-Za-z0-9_]/.test(remaining[25]))) ||
            (upperRemaining.startsWith('CREATE TRIGGER') && 
             (remaining.length === 14 || !/[A-Za-z0-9_]/.test(remaining[14]))) ||
            (upperRemaining.startsWith('CREATE OR REPLACE PACKAGE') && 
             (remaining.length === 25 || !/[A-Za-z0-9_]/.test(remaining[25]))) ||
            (upperRemaining.startsWith('CREATE PACKAGE') && 
             (remaining.length === 14 || !/[A-Za-z0-9_]/.test(remaining[14]))) ||
            (upperRemaining.startsWith('CREATE OR REPLACE TYPE') && 
             (remaining.length === 22 || !/[A-Za-z0-9_]/.test(remaining[22]))) ||
            (upperRemaining.startsWith('CREATE TYPE') && 
             (remaining.length === 11 || !/[A-Za-z0-9_]/.test(remaining[11])))) {
          if (!inPlSqlBlock) {
            inPlSqlBlock = true;
            blockDepth = 0; // 存储过程/函数等从0开始，遇到BEGIN时深度变为1
          }
        }
        // 检测DECLARE关键字（单词边界）
        else if (upperRemaining.startsWith('DECLARE') && 
                 (remaining.length === 7 || !/[A-Za-z0-9_]/.test(remaining[7]))) {
          if (!inPlSqlBlock) {
            inPlSqlBlock = true;
            blockDepth = 0; // DECLARE时深度为0，遇到BEGIN时深度变为1
          }
        }
        // 检测BEGIN关键字（单词边界）
        else if (upperRemaining.startsWith('BEGIN') && 
                 (remaining.length === 5 || !/[A-Za-z0-9_]/.test(remaining[5]))) {
          if (!inPlSqlBlock) {
            inPlSqlBlock = true;
            blockDepth = 1;
          } else {
            blockDepth++;
          }
        }
        // 检测END关键字
        else if (inPlSqlBlock && upperRemaining.startsWith('END') &&
                 (remaining.length === 3 || !/[A-Za-z0-9_]/.test(remaining[3]))) {
          // 检查是否是END IF, END LOOP等嵌套结构
          if (upperRemaining.startsWith('END IF') || 
              upperRemaining.startsWith('END LOOP') || 
              upperRemaining.startsWith('END CASE') || 
              upperRemaining.startsWith('END WHILE') ||
              upperRemaining.startsWith('END FOR')) {
            // 这是嵌套的END，减少深度但不结束PL/SQL块
            if (blockDepth > 0) {
              blockDepth--;
            }
          } else {
            // 这是PL/SQL块的END（最外层的END）
            if (blockDepth > 0) {
              blockDepth--;
            }
            // blockDepth为0时，表示最外层END，但块还未结束，需要等待 / 分隔符
          }
        }
        // 检测嵌套的IF, LOOP等
        else if (inPlSqlBlock && (
          upperRemaining.startsWith('IF ') ||
          upperRemaining.startsWith('LOOP ') ||
          upperRemaining.startsWith('CASE ') ||
          upperRemaining.startsWith('WHILE ') ||
          upperRemaining.startsWith('FOR '))) {
          blockDepth++;
        }
      }
    }
    
    // 先添加字符到当前语句（注释内容不会到达这里）
    currentStatement += char;
    
    // 检查语句结束
    let isStatementEnd = false;
    
    // Oracle的 / 分隔符（单独一行，前后可能有空白）
    // 注意：必须在非注释、非字符串状态下检测
    // 对于PL/SQL块，/ 是必需的执行分隔符，表示块结束
    if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote &&
        char === '/' && (i === 0 || normalizedScript[i - 1] === '\n' || 
        /\s/.test(normalizedScript[i - 1]))) {
      // 检查后面是否是换行或文件结束
      let j = i + 1;
      let foundNewline = false;
      while (j < len && /\s/.test(normalizedScript[j])) {
        if (normalizedScript[j] === '\n') {
          foundNewline = true;
          break;
        }
        j++;
      }
      // 如果 / 后面是换行或文件结束
      if (foundNewline || j >= len) {
        // / 总是表示语句结束（无论是PL/SQL块还是普通SQL）
        isStatementEnd = true;
      }
    }
    
    // 分号结束（但不在PL/SQL块中，也不在注释中）
    // 注意：PL/SQL块中的分号（如END;）不应该结束整个块，只有块外的分号才结束
    if (!inLineComment && !inBlockComment && char === ';' && !inPlSqlBlock) {
      isStatementEnd = true;
    }
    
    // 文件结束
    if (i === len - 1) {
      isStatementEnd = true;
    }
    
    if (isStatementEnd) {
      let statement = currentStatement.trim();
      
      // 判断是否为PL/SQL块
      const isPlSqlBlock = isBlockStatement(statement);
      
      // 对于PL/SQL块：只移除末尾的 /，保留END;中的分号（Oracle需要）
      // 对于普通SQL：移除末尾的 / 或 ;
      if (isPlSqlBlock) {
        // PL/SQL块：只移除末尾的 /，保留分号
        if (statement.endsWith('/')) {
          statement = statement.substring(0, statement.length - 1).trim();
        }
        // 保留END;中的分号，不移除
      } else {
        // 普通SQL语句：移除末尾的 / 或 ;
        if (statement.endsWith('/')) {
          statement = statement.substring(0, statement.length - 1).trim();
        } else if (statement.endsWith(';')) {
          statement = statement.substring(0, statement.length - 1).trim();
        }
      }
      
      if (statement) {
        statements.push({
          index: statements.length,
          sql: statement,
        });
      }
      
      currentStatement = '';
      inPlSqlBlock = false;
      blockDepth = 0;
    }
  }
  
  // 处理最后一个未完成的语句
  let lastStatement = currentStatement.trim();
  if (lastStatement) {
    // 判断是否为PL/SQL块
    const isPlSqlBlock = isBlockStatement(lastStatement);
    
    // 对于PL/SQL块：只移除末尾的 /，保留END;中的分号
    // 对于普通SQL：移除末尾的 / 或 ;
    if (isPlSqlBlock) {
      // PL/SQL块：只移除末尾的 /，保留分号
      if (lastStatement.endsWith('/')) {
        lastStatement = lastStatement.substring(0, lastStatement.length - 1).trim();
      }
      // 保留END;中的分号，不移除
    } else {
      // 普通SQL语句：移除末尾的 / 或 ;
      if (lastStatement.endsWith('/')) {
        lastStatement = lastStatement.substring(0, lastStatement.length - 1).trim();
      } else if (lastStatement.endsWith(';')) {
        lastStatement = lastStatement.substring(0, lastStatement.length - 1).trim();
      }
    }
    if (lastStatement) {
      statements.push({
        index: statements.length,
        sql: lastStatement,
      });
    }
  }
  
  return statements;
};

/**
 * 判断是否为块级语句（存储过程、函数、PL/SQL块等）
 */
function isBlockStatement(sql: string): boolean {
  const upperSql = sql.toUpperCase().trim();
  return upperSql.startsWith('CREATE PROCEDURE') ||
         upperSql.startsWith('CREATE OR REPLACE PROCEDURE') ||
         upperSql.startsWith('CREATE FUNCTION') ||
         upperSql.startsWith('CREATE OR REPLACE FUNCTION') ||
         upperSql.startsWith('CREATE TRIGGER') ||
         upperSql.startsWith('CREATE OR REPLACE TRIGGER') ||
         upperSql.startsWith('CREATE PACKAGE') ||
         upperSql.startsWith('CREATE OR REPLACE PACKAGE') ||
         upperSql.startsWith('CREATE TYPE') ||
         upperSql.startsWith('CREATE OR REPLACE TYPE') ||
         (upperSql.includes('BEGIN') && upperSql.includes('END')) ||
         upperSql.startsWith('DECLARE');
}

