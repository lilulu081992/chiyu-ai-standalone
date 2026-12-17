import React, { useRef, useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { staffCalls } from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type { StaffCall, StaffSession } from '../../types/patient'
import styles from './index.module.scss'

/** 后端 LocalDateTime 形如 2026-12-09T14:32:00，展示为 MM-DD HH:mm */
function shortDateTime(value: string): string {
  if (!value) {
    return '--'
  }
  const [date, clock] = value.replace('T', ' ').split(' ')
  if (!date) {
    return '--'
  }
  const [, month, day] = date.split('-')
  const [hour, minute] = (clock || '').split(':')
  const time = hour && minute ? `${hour}:${minute}` : ''
  return `${month || '--'}-${day || '--'}${time ? ` ${time}` : ''}`
}

/** 秒数展示为「1分23秒」 */
function durationText(sec: number | null): string {
  if (sec === null || sec === undefined || sec <= 0) {
    return '—'
  }
  const minutes = Math.floor(sec / 60)
  const seconds = sec % 60
  if (minutes <= 0) {
    return `${seconds}秒`
  }
  return `${minutes}分${seconds}秒`
}

/** 主意图中文，未知意图保留后端原值 */
function intentText(intent: string): string {
  switch (intent) {
    case 'PRICE':
      return '价格咨询'
    case 'BOOK':
      return '预约'
    case 'TRANSFER':
      return '转人工'
    default:
      return intent || '其他'
  }
}

/** L2/L3 表示通话走了降级通道，需要在列表上明确提示 */
function degraded(level: string): boolean {
  return level === 'L2' || level === 'L3'
}

const StaffCallsPage: React.FC = () => {
  const sessionRef = useRef<StaffSession | null>(null)
  const [items, setItems] = useState<StaffCall[]>([])
  const [loading, setLoading] = useState(true)

  useLoad(() => {
    const session = getStaffSession()
    if (!session) {
      Taro.redirectTo({ url: '/pages/staff-login/index' })
      return
    }
    sessionRef.current = session
    load()
  })

  const load = async () => {
    const session = sessionRef.current
    if (!session) {
      return
    }
    try {
      setLoading(true)
      setItems(await staffCalls(session))
    } catch (e) {
      console.error('[StaffCalls] 加载失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  return (
    <View className={styles.page}>
      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载…</Text>
        </View>
      ) : null}

      {!loading && items.length === 0 ? (
        <EmptyState title="暂无通话记录" desc="有患者来电后，这里会展示 AI 接听记录" />
      ) : null}

      {!loading && items.length > 0 ? (
        <View className={styles.list}>
          {items.map(item => (
            <View key={item.id} className={styles.card}>
              <View className={styles.cardHead}>
                <Text className={styles.caller}>{item.callerMasked || '未知号码'}</Text>
                <Text className={styles.time}>{shortDateTime(item.startTime)}</Text>
              </View>

              <View className={styles.metaRow}>
                <Text className={styles.intentTag}>{intentText(item.intentPrimary)}</Text>
                <Text className={styles.duration}>{durationText(item.durationSec)}</Text>
                {degraded(item.fallbackLevel) ? (
                  <Text className={styles.degradeTag}>降级 {item.fallbackLevel}</Text>
                ) : null}
              </View>

              <Text className={item.summary ? styles.summary : styles.summaryMuted}>
                {item.summary ? `AI 生成摘要：${item.summary}` : '暂无通话摘要'}
              </Text>

              {item.transferReason ? (
                <View className={styles.reasonRow}>
                  <Text className={styles.reasonLabel}>转人工</Text>
                  <Text className={styles.reasonValue}>{item.transferReason}</Text>
                </View>
              ) : null}
            </View>
          ))}
        </View>
      ) : null}
    </View>
  )
}

export default StaffCallsPage
