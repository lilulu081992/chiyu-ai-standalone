/** 通用展示格式化 */

const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

export function priceText(min: number | null, max: number | null, unit: string | null): string {
  if (min == null && max == null) {
    return '到店咨询'
  }
  const suffix = unit ? `/${unit}` : ''
  if (min != null && max != null && min !== max) {
    return `¥${min}–${max}${suffix}`
  }
  return `¥${min != null ? min : max}${suffix}`
}

/** "1,3,5" → "周一、周三、周五" */
export function weekdayText(days: string): string {
  if (!days) {
    return '每天出诊'
  }
  const names = days
    .split(',')
    .map(d => WEEK[(Number(d) % 7 + 7) % 7])
    .filter(Boolean)
  return names.length ? names.join('、') : '每天出诊'
}

export function isoDate(offsetDays = 0): string {
  const d = new Date()
  d.setDate(d.getDate() + offsetDays)
  const month = `${d.getMonth() + 1}`.padStart(2, '0')
  const day = `${d.getDate()}`.padStart(2, '0')
  return `${d.getFullYear()}-${month}-${day}`
}

export function dateParts(date: string): { month: string; day: string; week: string } {
  if (!date) {
    return { month: '--', day: '--', week: '' }
  }
  const [y, m, d] = date.split('-').map(Number)
  const dateObj = new Date(y, (m || 1) - 1, d || 1)
  return {
    month: `${m || 0}`.padStart(2, '0'),
    day: `${d || 0}`.padStart(2, '0'),
    week: WEEK[dateObj.getDay()]
  }
}

export function shortDate(date: string): string {
  const p = dateParts(date)
  return `${p.month}-${p.day} ${p.week}`
}

export function statusText(status: string): string {
  switch (status) {
    case 'CONFIRMED':
      return '待就诊'
    case 'ARRIVED':
      return '已到店'
    case 'COMPLETED':
      return '已完成'
    case 'NO_SHOW':
      return '未到店'
    case 'RESCHEDULED':
      return '已改约'
    case 'CANCELLED':
      return '已取消'
    case 'FAILED':
      return '预约失败'
    default:
      return status || '未知'
  }
}
