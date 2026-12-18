// @AI-Begin G9qL1 20261218 Claude Code
import { expect, test } from '@jest/globals';
import {
  RESULT_TABLE_SELECTION_COLUMN_WIDTH,
  calculateDefaultColumnWidth,
  calculateResultTableScrollX,
  clampResultColumnWidth,
  getResultColumnWidthScopeKey,
  resolveResultColumnWidth,
} from './queryResultColumnWidth';
// @AI-End G9qL1 20261218 Claude Code

// @AI-Begin H3wT8 20261218 Claude Code
test('默认列宽沿用原算法：按内容长度估算并限制在 70~200', () => {
  expect(calculateDefaultColumnWidth('ID', [])).toBe(70);
  expect(calculateDefaultColumnWidth('NAME', ['Alice', 'Bob'])).toBe(70);
  expect(calculateDefaultColumnWidth('ORDER_NO', ['A123456789'])).toBe(98);
  expect(calculateDefaultColumnWidth('LONG_COLUMN_NAME', [])).toBe(140);
  expect(calculateDefaultColumnWidth('k', ['x'.repeat(100)])).toBe(200);
});
// @AI-End H3wT8 20261218 Claude Code

// @AI-Begin J5rM2 20261218 Claude Code
test('拖动列宽会夹取到 60~1200，非有限值回落到最小宽度', () => {
  expect(clampResultColumnWidth(40)).toBe(60);
  expect(clampResultColumnWidth(60)).toBe(60);
  expect(clampResultColumnWidth(1200)).toBe(1200);
  expect(clampResultColumnWidth(1500)).toBe(1200);
  expect(clampResultColumnWidth(123.6)).toBe(124);
  expect(clampResultColumnWidth(Number.NaN)).toBe(60);
});
// @AI-End J5rM2 20261218 Claude Code

// @AI-Begin K8sD4 20261218 Claude Code
test('已保存列宽优先于默认列宽，无效覆盖值回落到默认值', () => {
  expect(resolveResultColumnWidth('NAME', 90)).toBe(90);
  expect(resolveResultColumnWidth('NAME', 90, {})).toBe(90);
  expect(resolveResultColumnWidth('NAME', 90, { NAME: 180 })).toBe(180);
  expect(resolveResultColumnWidth('NAME', 90, { NAME: 20 })).toBe(60);
  expect(resolveResultColumnWidth('NAME', 90, { NAME: 5000 })).toBe(1200);
  expect(resolveResultColumnWidth('NAME', 90, { NAME: Number.NaN })).toBe(90);
  expect(resolveResultColumnWidth('NAME', 90, { NAME: 0 })).toBe(90);
  expect(resolveResultColumnWidth('NAME', 90, { OTHER: 180 })).toBe(90);
});
// @AI-End K8sD4 20261218 Claude Code

// @AI-Begin L2cV6 20261218 Claude Code
test('列宽作用域由 querySessionId 与结果页签共同决定且不串用', () => {
  const base = getResultColumnWidthScopeKey('qs-a', '0');
  expect(getResultColumnWidthScopeKey('qs-a', '0')).toBe(base);
  expect(getResultColumnWidthScopeKey('qs-b', '0')).not.toBe(base);
  expect(getResultColumnWidthScopeKey('qs-a', '1')).not.toBe(base);
  expect(getResultColumnWidthScopeKey('a::b', 'c')).not.toBe(
    getResultColumnWidthScopeKey('a', 'b::c')
  );
});
// @AI-End L2cV6 20261218 Claude Code

// @AI-Begin M7pX9 20261218 Claude Code
test('表格横向滚动宽度为各列宽总和，并按需加上行选择列宽度', () => {
  expect(calculateResultTableScrollX([100, 200], false)).toBe(300);
  expect(calculateResultTableScrollX([100, 200], true)).toBe(
    300 + RESULT_TABLE_SELECTION_COLUMN_WIDTH
  );
  expect(calculateResultTableScrollX([], true)).toBe(RESULT_TABLE_SELECTION_COLUMN_WIDTH);
  expect(calculateResultTableScrollX([], false)).toBe(0);
});
// @AI-End M7pX9 20261218 Claude Code

// @AI-Begin N4fB5 20261218 Claude Code
test('表格横向滚动宽度忽略非正数与非法列宽', () => {
  expect(calculateResultTableScrollX([Number.NaN, -50, 0, 80], false)).toBe(80);
  expect(calculateResultTableScrollX([Number.POSITIVE_INFINITY, 80], true)).toBe(
    80 + RESULT_TABLE_SELECTION_COLUMN_WIDTH
  );
});
// @AI-End N4fB5 20261218 Claude Code
