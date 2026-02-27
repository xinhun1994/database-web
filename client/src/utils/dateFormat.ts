/**
 * 统一日期时间展示格式：yyyy-MM-dd hh24:mi:ss
 * 对 Date / ISO 字符串 / 时间戳做尽量宽容的解析，失败则返回 null。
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
  if (value instanceof Date) {
    return isNaN(value.getTime()) ? null : value;
  }

  if (typeof value === 'number') {
    // 支持毫秒或秒级时间戳
    const ts = value > 1e12 ? value : value * 1000;
    const d = new Date(ts);
    return isNaN(d.getTime()) ? null : d;
  }

  if (typeof value === 'string') {
    const s = value.trim();
    if (!s) return null;

    // 先尝试直接解析（ISO 字符串）
    let d = new Date(s);
    if (!isNaN(d.getTime())) return d;

    // 再尝试将 'yyyy-MM-dd HH:mm:ss' 转为 ISO 格式
    // 替换第一个空格为 'T'
    const replaced = s.replace(' ', 'T');
    d = new Date(replaced);
    if (!isNaN(d.getTime())) return d;
  }

  return null;
};

