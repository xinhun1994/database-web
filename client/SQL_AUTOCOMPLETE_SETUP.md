# SQL 自动补全和美化功能安装说明

## 安装依赖

SQL 自动补全功能使用了 Monaco Editor（VS Code 使用的编辑器），SQL 美化功能使用了 sql-formatter 库。需要安装以下依赖：

```bash
cd client
npm install @monaco-editor/react monaco-editor sql-formatter
```

或者使用 yarn：

```bash
cd client
yarn add @monaco-editor/react monaco-editor sql-formatter
```

## 功能说明

### SQL 自动补全功能

SQL 自动补全功能提供了以下提示：

1. **数据库关键字提示**：包括通用 SQL 关键字以及 Oracle、MySQL、DM 数据库特有的关键字
2. **表名提示**：自动获取当前连接的所有表名
3. **视图名提示**：自动获取当前连接的所有视图名
4. **字段名提示**：根据 SQL 语句中的表名，自动提示该表的字段名

### SQL 美化功能

SQL 美化功能可以将混乱的 SQL 语句格式化为规范、易读的形式：

1. **自动格式化**：根据数据库类型自动选择合适的格式化规则
2. **关键字大写**：自动将 SQL 关键字转换为大写
3. **缩进对齐**：自动添加适当的缩进，使代码结构清晰
4. **多数据库支持**：支持 MySQL、Oracle、PostgreSQL、SQL Server、SQLite 等多种数据库

## 使用方法

### SQL 自动补全

1. 在 SQL 查询编辑器中输入 SQL 语句
2. 输入时按 `Ctrl+Space`（或 `Cmd+Space`）触发自动补全
3. 或者直接输入，编辑器会自动显示相关提示
4. 使用上下箭头键选择提示项，按 `Enter` 或 `Tab` 确认

### SQL 美化

1. 在 SQL 查询编辑器中输入或粘贴 SQL 语句
2. 点击编辑器右上角的"美化"按钮
3. SQL 语句会自动格式化为规范、易读的形式
4. 格式化后的 SQL 会替换编辑器中的内容

## 注意事项

### 自动补全功能

- 自动补全功能需要先选择数据库连接
- 表名和视图名会在选择连接后自动加载（有 5 分钟缓存）
- 字段名提示会根据 SQL 语句中的表名动态获取

### 美化功能

- 美化功能会根据当前选择的数据库连接类型自动选择合适的格式化规则
- 如果没有选择数据库连接，将使用标准 SQL 格式化规则
- 格式化失败时会保留原始 SQL 语句，不会丢失数据
- 格式化后的 SQL 会保持原有的逻辑结构，只改变格式

### 依赖安装

- 如果网络连接有问题，可能需要手动安装依赖
- 确保已安装所有必需的依赖包：`@monaco-editor/react`、`monaco-editor`、`sql-formatter`

