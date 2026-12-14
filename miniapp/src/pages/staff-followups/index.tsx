import React, { useRef, useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { staffFollowUps } from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type { StaffFollowUp, StaffSession } from '../../types/patient'
import styles from './index.module.scss'

interface FilterOption {
  value: string
  label: string
}

const FILTERS: FilterOption[] = [
  { value: 'PENDING', label: '待回访' },
  { value: 'DONE', label: '已完成' },
  { value: '', label: '全部' }
]

/** 任务状态中文 */
function statusText(status: string): string {
  switch (status) {
    case 'PENDING':
      return '待回访'
    case 'DONE':
      return '已完成'
    case 'CANCELLED':
      return '已取消'
    default:
      return status || '未知'
  }
}

/** 任务状态配色 */
function statusClass(status: string): string {
  if (status === 'PENDING') {
    return styles.statusPending
  }
  if (status === 'DONE') {
    return styles.statusDone
  }
  return styles.statusMuted
}

/** 回访渠道中文 */
function channelText(channel: string): string {
  switch (channel) {
    case 'PHONE':
      return '电话'
    case 'AI_CALL':
      return 'AI外呼'
    case 'WECHAT':
      return '微信'
    default:
      return channel || '—'
  }
}

const StaffFollowUpsPage: React.FC = () => {
  const sessionRef = useRef<StaffSession | null>(null)
  const [filter, setFilter] = useState('PENDING')
  const [items, setItems] = useState<StaffFollowUp[]>([])
  const [loading, setLoading] = useState(true)

  useLoad(() => {
    const session = getStaffSession()
    if (!session) {
      Taro.redirectTo({ url: '/pages/staff-login/index' })
      return
    }
    sessionRef.current = session
    load('PENDING')
  })

  const load = async (status: string) => {
    const session = sessionRef.current
    if (!session) {
      return
    }
    try {
      setLoading(true)
      setItems(await staffFollowUps(session, status || undefined))
    } catch (e) {
      console.error('[StaffFollowUps] 加载失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const pickFilter = (status: string) => {
    if (status === filter) {
      return
    }
    setFilter(status)
    load(status)
  }

  return (
    <View className={styles.page}>
      <View className={styles.filterRow}>
        {FILTERS.map(option => (
          <View
            key={option.value || 'ALL'}
            className={[styles.filterItem, option.value === filter && styles.filterItemActive].join(' ')}
            onClick={() => pickFilter(option.value)}
          >
            <Text
              className={[styles.filterText, option.value === filter && styles.filterTextActive].join(' ')}
            >
              {option.label}
            </Text>
          </View>
        ))}
      </View>

      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载…</Text>
        </View>
      ) : null}

      {!loading && items.length === 0 ? (
        <EmptyState title="暂无回访任务" desc="到店就诊后，系统会按项目自动生成回访" />
      ) : null}

      {!loading && items.length > 0 ? (
        <View className={styles.list}>
          {items.map(item => (
            <View key={item.id} className={styles.card}>
              <View className={styles.cardHead}>
                <Text className={styles.patient}>{item.patientName || '患者'}</Text>
                <Text className={[styles.statusTag, statusClass(item.status)].join(' ')}>
                  {statusText(item.status)}
                </Text>
              </View>
              <Text className={styles.phone}>{item.phoneMasked || '未留手机号'}</Text>

              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>项目</Text>
                <Text className={styles.infoValue}>{item.projectName || '—'}</Text>
              </View>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>到期日</Text>
                <Text className={styles.infoValue}>{item.dueDate || '—'}</Text>
              </View>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>渠道</Text>
                <Text className={styles.infoValue}>{channelText(item.channel)}</Text>
              </View>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>负责人</Text>
                <Text className={styles.infoValue}>{item.assignee || '—'}</Text>
              </View>
            </View>
          ))}
        </View>
      ) : null}
    </View>
  )
}

export default StaffFollowUpsPage
