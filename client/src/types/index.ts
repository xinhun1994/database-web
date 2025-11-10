export interface ConnectionConfig {
  id?: number;
  name: string;
  databaseType: 'oracle' | 'mysql' | 'dm' | 'redis';
  host: string;
  port: number;
  database: string;
  username: string;
  password: string;
  schema?: string;
  autoCommit?: boolean;
}

export interface SystemUser {
  id?: number;
  username: string;
  password?: string;
  role: 'ADMIN' | 'EXECUTE' | 'QUERY';
  enabled?: boolean;
}

export interface QueryResult {
  records: Record<string, any>[];
  total: number;
  current: number;
  size: number;
}

export interface DatabaseObject {
  tableName?: string;
  viewName?: string;
  indexName?: string;
  synonymName?: string;
  procedureName?: string;
  triggerName?: string;
  [key: string]: any;
}

export interface TableStructure {
  tableName: string;
  columns: ColumnInfo[];
  primaryKeys: string[];
}

export interface ColumnInfo {
  columnName: string;
  dataType: number;
  typeName: string;
  columnSize: number;
  decimalDigits: number;
  nullable: number;
  remarks?: string;
  columnDef?: string;
}

export interface Result<T = any> {
  code: number;
  message: string;
  data: T;
}

export interface SqlScript {
  id?: number;
  name: string;
  content: string;
  description?: string;
  createTime?: string;
  updateTime?: string;
}

export interface QueryHistory {
  id?: number;
  connectionId: number;
  connectionName?: string;
  username?: string;
  sql: string;
  sqlType?: string;
  executionStatus?: 'SUCCESS' | 'FAILED';
  errorMessage?: string;
  affectedRows?: number;
  executionTimeMs?: number;
  createTime?: string;
}

