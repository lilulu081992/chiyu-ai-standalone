import type { Id } from '../types/patient'

/**
 * 主键比较：后端雪花 ID 走字符串下发、自增 ID 走数字，两者可能同时出现在一处。
 * 统一按字符串比较，避免 19 位 ID 被 Number() 截断精度后匹配失败。
 */
export function sameId(a: Id | null | undefined, b: Id | null | undefined): boolean {
  if (a === null || a === undefined || b === null || b === undefined) {
    return false
  }
  return String(a) === String(b)
}

/** 页面 query 里的 ID 原样保留为字符串，不要做数值转换 */
export function queryId(value: string | undefined): string {
  return value ? value : ''
}

/** 判断 ID 是否有效（0、空串、'0' 都视为无效） */
export function hasId(value: Id | null | undefined): boolean {
  if (value === null || value === undefined) return false
  const text = String(value)
  return text.length > 0 && text !== '0' && text !== 'undefined' && text !== 'null'
}
