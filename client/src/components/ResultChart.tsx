// @AI-Begin Rc1Ev 20260625 Claude
import React, { useEffect, useRef } from 'react';
import * as echarts from 'echarts';

export type ChartType = 'bar' | 'line' | 'pie' | 'area';

interface ResultChartProps {
  /** 行数据：列名 -> 值 */
  data: Array<Record<string, any>>;
  chartType: ChartType;
  /** 维度字段（X 轴 / 饼图类目） */
  xField?: string;
  /** 度量字段（可多列；饼图取第一列） */
  yFields?: string[];
  height?: number;
  title?: string;
}

/**
 * 基于 ECharts 的结果可视化组件，支持柱/折线/饼/面积图。
 */
const ResultChart: React.FC<ResultChartProps> = ({
  data,
  chartType,
  xField,
  yFields,
  height = 320,
  title,
}) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const chartRef = useRef<echarts.ECharts | null>(null);

  useEffect(() => {
    if (!containerRef.current) {
      return;
    }
    if (!chartRef.current) {
      chartRef.current = echarts.init(containerRef.current);
    }
    chartRef.current.setOption(buildOption(data, chartType, xField, yFields, title), true);
    // @AI-Begin kL9vR 20260626 Claude
    // init 时容器 width:100% 可能尚未解析为具体像素，用 rAF 延迟一帧再 resize
    const frame = requestAnimationFrame(() => {
      chartRef.current?.resize();
    });
    return () => cancelAnimationFrame(frame);
    // @AI-End kL9vR 20260626 Claude
  }, [data, chartType, xField, yFields, title]);

  // 容器尺寸变化时自适应
  // @AI-Begin mP3qT 20260626 Claude
  useEffect(() => {
    const handle = () => chartRef.current?.resize();
    window.addEventListener('resize', handle);
    if (containerRef.current && typeof ResizeObserver !== 'undefined') {
      const ro = new ResizeObserver(() => chartRef.current?.resize());
      ro.observe(containerRef.current);
      return () => {
        window.removeEventListener('resize', handle);
        ro.disconnect();
      };
    }
    return () => window.removeEventListener('resize', handle);
  }, []);
  // @AI-End mP3qT 20260626 Claude

  // 卸载时释放
  useEffect(() => {
    return () => {
      chartRef.current?.dispose();
      chartRef.current = null;
    };
  }, []);

  return <div ref={containerRef} style={{ width: '100%', height }} />;
};

// @AI-Begin pX2wK 20260626 Claude
/**
 * 大小写不敏感地从行数据中取值（Oracle/DM 返回大写列名，配置可能填小写）。
 */
function getFieldValue(row: Record<string, any>, field: string): any {
  if (field in row) return row[field];
  const lower = field.toLowerCase();
  const upper = field.toUpperCase();
  if (lower in row) return row[lower];
  if (upper in row) return row[upper];
  const key = Object.keys(row).find((k) => k.toLowerCase() === lower);
  return key !== undefined ? row[key] : undefined;
}

/**
 * 大小写不敏感地将配置字段名解析为实际列名（以便 categories/series 显示正确列名）。
 */
function resolveField(columns: string[], field: string): string {
  if (columns.includes(field)) return field;
  const lower = field.toLowerCase();
  return columns.find((c) => c.toLowerCase() === lower) ?? field;
}
// @AI-End pX2wK 20260626 Claude

/**
 * 由数据与配置构建 ECharts option。
 */
function buildOption(
  data: Array<Record<string, any>>,
  chartType: ChartType,
  xField?: string,
  yFields?: string[],
  title?: string
): echarts.EChartsCoreOption {
  const rows = Array.isArray(data) ? data : [];
  const columns = rows.length > 0 ? Object.keys(rows[0]) : [];
  // @AI-Begin qN7cF 20260626 Claude
  const x = xField ? resolveField(columns, xField) : (columns[0] ?? '');
  const ys = (yFields && yFields.length > 0
    ? yFields.map((f) => resolveField(columns, f))
    : columns.filter((c) => c !== x)
  ).filter(Boolean);
  // @AI-End qN7cF 20260626 Claude

  const baseTitle = title ? { title: { text: title, textStyle: { fontSize: 14 } } } : {};

  if (chartType === 'pie') {
    const valueField = ys[0];
    return {
      ...baseTitle,
      tooltip: { trigger: 'item' },
      legend: { type: 'scroll', bottom: 0 },
      series: [
        {
          type: 'pie',
          radius: ['35%', '65%'],
          // @AI-Begin rT5mJ 20260626 Claude
          data: rows.map((r) => ({ name: String(getFieldValue(r, x)), value: toNumber(getFieldValue(r, valueField)) })),
          // @AI-End rT5mJ 20260626 Claude
        },
      ],
    };
  }

  // @AI-Begin hB8nQ 20260626 Claude
  const categories = rows.map((r) => String(getFieldValue(r, x)));
  // @AI-End hB8nQ 20260626 Claude
  const isArea = chartType === 'area';
  const seriesType = chartType === 'bar' ? 'bar' : 'line';
  const series = ys.map((field) => ({
    name: field,
    type: seriesType,
    // @AI-Begin vG6sD 20260626 Claude
    data: rows.map((r) => toNumber(getFieldValue(r, field))),
    // @AI-End vG6sD 20260626 Claude
    ...(isArea ? { areaStyle: {} } : {}),
    smooth: seriesType === 'line',
  }));

  return {
    ...baseTitle,
    tooltip: { trigger: 'axis' },
    legend: { type: 'scroll', bottom: 0, data: ys },
    grid: { left: 50, right: 20, top: title ? 40 : 20, bottom: 40 },
    xAxis: { type: 'category', data: categories },
    yAxis: { type: 'value' },
    series,
  };
}

function toNumber(value: any): number | null {
  if (value === null || value === undefined || value === '') {
    return null;
  }
  const n = Number(value);
  return Number.isNaN(n) ? null : n;
}

export default ResultChart;
// @AI-End Rc1Ev 20260625 Claude
