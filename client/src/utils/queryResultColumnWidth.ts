// @AI-Begin A1mR6 20261218 Claude Code
// 查询结果列宽边界：下限避免列被拖没，上限避免列宽失控
export const RESULT_COLUMN_MIN_WIDTH = 60;
export const RESULT_COLUMN_MAX_WIDTH = 1200;
// Ant Design Table 行选择列默认宽度（controlHeight）
export const RESULT_TABLE_SELECTION_COLUMN_WIDTH = 32;
// @AI-End A1mR6 20261218 Claude Code

// @AI-Begin B7tQ2 20261218 Claude Code
// 列宽按当前查询会话与结果页签隔离，避免不同页签/会话之间串用
export const getResultColumnWidthScopeKey = (querySessionId: string, tabKey: string): string =>
  JSON.stringify([querySessionId, tabKey]);
// @AI-End B7tQ2 20261218 Claude Code

// @AI-Begin C4xN9 20261218 Claude Code
// 拖动产生的列宽统一夹取为 60~1200 的整型像素值
export const clampResultColumnWidth = (width: number): number => {
  if (!Number.isFinite(width)) {
    return RESULT_COLUMN_MIN_WIDTH;
  }
  return Math.min(Math.max(Math.round(width), RESULT_COLUMN_MIN_WIDTH), RESULT_COLUMN_MAX_WIDTH);
};
// @AI-End C4xN9 20261218 Claude Code

// @AI-Begin D8kP3 20261218 Claude Code
// 默认列宽沿用原算法：取列名与前 10 行样本的最大长度估算，并限制在 70~200
export const calculateDefaultColumnWidth = (
  columnKey: string,
  sampleValues: readonly string[]
): number => {
  const maxContentLength = Math.max(
    columnKey.length,
    ...sampleValues.map((value) => value.length)
  );
  return Math.min(Math.max(maxContentLength * 7 + 28, 70), 200);
};
// @AI-End D8kP3 20261218 Claude Code

// @AI-Begin E2vS7 20261218 Claude Code
// 覆盖列宽优先于默认值；覆盖值缺失或非法时回落到默认值
export const resolveResultColumnWidth = (
  columnKey: string,
  defaultWidth: number,
  savedWidths?: Record<string, number>
): number => {
  const savedWidth =
    savedWidths && Object.prototype.hasOwnProperty.call(savedWidths, columnKey)
      ? savedWidths[columnKey]
      : undefined;
  if (typeof savedWidth === 'number' && Number.isFinite(savedWidth) && savedWidth > 0) {
    return clampResultColumnWidth(savedWidth);
  }
  return clampResultColumnWidth(defaultWidth);
};
// @AI-End E2vS7 20261218 Claude Code

// @AI-Begin F6nH4 20261218 Claude Code
// 表格总宽取当前可见列宽之和；有行选择列时补上其宽度，非法列宽不参与计算
export const calculateResultTableScrollX = (
  columnWidths: readonly number[],
  hasSelectionColumn: boolean
): number => {
  const dataWidth = columnWidths.reduce(
    (total, width) => total + (Number.isFinite(width) && width > 0 ? width : 0),
    0
  );
  return dataWidth + (hasSelectionColumn ? RESULT_TABLE_SELECTION_COLUMN_WIDTH : 0);
};
// @AI-End F6nH4 20261218 Claude Code
