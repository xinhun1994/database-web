/**
 * 统一日期时间展示格式：yyyy-MM-dd hh24:mi:ss
 *
 * 只对「明确是日期时间」的值做格式化：
 * - JS Date 实例
 * - 形如 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss / yyyy-MM-ddTHH:mm:ss 的字符串
 *
 * 避免把普通数字或普通字符串误判成日期，导致所有字段都被当成日期展示。
 */
export const formatDateTimeForDisplay = (value: any): string | null => {
  const date = toDate(value);
  if (!date) return null;

  const pad = (n: number) => (n < 10 ? `0${n}` : `${n}`);

  const year = date.getFullYear();
  const month = pad(date.getMonth() + 1);
  const day = pad(date.getDate());
  const hour = pad(date.getHours()); // 24 小时制
  const minute = pad(date.getMinutes());
  const second = pad(date.getSeconds());

  // yyyy-MM-dd hh24:mi:ss
  return `${year}-${month}-${day} ${hour}:${minute}:${second}`;
};

const toDate = (value: any): Date | null => {
  // 已经是 Date，直接使用
  if (value instanceof Date) {
    return isNaN(value.getTime()) ? null : value;
  }

  // 不再对普通数字做时间戳解析，避免所有数值字段都展示为日期
  if (typeof value === 'number') {
    return null;
  }

  if (typeof value === 'string') {
    const s = value.trim();
    if (!s) return null;

    // 仅当字符串明显是日期格式时才尝试解析
    // 支持：
    // - yyyy-MM-dd
    // - yyyy-MM-dd HH:mm:ss
    // - yyyy-MM-ddTHH:mm:ss[.SSS][Z|±HH:mm]
    const dateLikePattern =
      /^\d{4}-\d{2}-\d{2}(?:[ T]\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?(?:Z|[+-]\d{2}:?\d{2})?)?$/;
    if (!dateLikePattern.test(s)) {
      return null;
    }

    // 将 'yyyy-MM-dd HH:mm:ss' 这种空格分隔形式转换为 ISO 兼容形式
    const normalized = s.includes(' ') && !s.includes('T') ? s.replace(' ', 'T') : s;
    const d = new Date(normalized);
    return isNaN(d.getTime()) ? null : d;
  }

  return null;
};

