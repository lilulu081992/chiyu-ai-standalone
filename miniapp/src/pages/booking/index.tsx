import React, { useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import AppointmentCard from '../../components/AppointmentCard'
import EmptyState from '../../components/EmptyState'
import { api, ensureLogin } from '../../services/api'
import type { AppointmentView } from '../../types/patient'
import { isoDate } from '../../utils/format'
import styles from './index.module.scss'

type TabKey = 'upcoming' | 'all'

const BookingPage: React.FC = () => {
  const [items, setItems] = useState<AppointmentView[]>([])
  const [tab, setTab] = useState<TabKey>('upcoming')
  const [loading, setLoading] = useState(true)

  useDidShow(() => {
    load()
  })

  const load = async () => {
    try {
      setLoading(true)
      await ensureLogin()
      setItems(await api.myAppointments())
    } catch (e) {
      console.error('[Booking] 加载预约失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const cancel = (id: number) => {
    Taro.showModal({
      title: '取消预约',
      content: '确定取消这次预约吗？号源会释放给其他患者。',
      confirmColor: '#ef4444',
      success: async res => {
        if (!res.confirm) {
          return
        }
        try {
          await api.cancelAppointment(id)
          Taro.showToast({ title: '已取消', icon: 'success' })
          await load()
        } catch (e) {
          console.error('[Booking] 取消失败', e)
          Taro.showToast({ title: (e as Error).message || '取消失败', icon: 'none' })
        }
      }
    })
  }

  const goBook = () => {
    Taro.navigateTo({ url: '/pages/store-detail/index' })
  }

  const visible = tab === 'upcoming'
    ? items
      .filter(item => item.status === 'CONFIRMED' && item.date >= isoDate())
      .sort((a, b) => `${a.date}${a.time}`.localeCompare(`${b.date}${b.time}`))
    : items

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <Text className={styles.title}>我的预约</Text>
        <Text className={styles.subtitle}>按时到店，医生会提前为您准备</Text>
      </View>

      <View className={styles.tabs}>
        <View
          className={[styles.tab, tab === 'upcoming' && styles.tabActive].join(' ')}
          onClick={() => setTab('upcoming')}
        >
          <Text className={[styles.tabText, tab === 'upcoming' && styles.tabTextActive].join(' ')}>
            待就诊
          </Text>
        </View>
        <View
          className={[styles.tab, tab === 'all' && styles.tabActive].join(' ')}
          onClick={() => setTab('all')}
        >
          <Text className={[styles.tabText, tab === 'all' && styles.tabTextActive].join(' ')}>
            全部记录
          </Text>
        </View>
      </View>

      <View className={styles.list}>
        {loading ? (
          <View className={styles.loading}>
            <Text className={styles.loadingText}>正在加载…</Text>
          </View>
        ) : null}

        {!loading && visible.length === 0 ? (
          <EmptyState
            title={tab === 'upcoming' ? '暂无待就诊预约' : '还没有预约记录'}
            desc="选择门店和医生，几步就能完成预约"
            actionText="去预约"
            onAction={goBook}
          />
        ) : null}

        {!loading && visible.map(item => (
          <AppointmentCard key={item.id} item={item} onCancel={cancel} />
        ))}
      </View>

      <View className={`${styles.bottomBar} app-bottom-bar`}>
        <View className={styles.bookButton} onClick={goBook}>
          <Text className={styles.bookButtonText}>预约新的就诊</Text>
        </View>
      </View>
    </View>
  )
}

export default BookingPage
