import React, { useRef, useState } from 'react'
import { View, Text, ScrollView } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { staffAppointments, staffCancelAppointment } from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type { StaffAppointment, StaffSession } from '../../types/patient'
import { dateParts, isoDate, statusText } from '../../utils/format'
import styles from './index.module.scss'

const StaffAppointmentsPage: React.FC = () => {
  const sessionRef = useRef<StaffSession | null>(null)
  const [dates, setDates] = useState<string[]>([])
  const [activeDate, setActiveDate] = useState('')
  const [items, setItems] = useState<StaffAppointment[]>([])
  const [loading, setLoading] = useState(true)

  useLoad(() => {
    const session = getStaffSession()
    if (!session) {
      Taro.redirectTo({ url: '/pages/staff-login/index' })
      return
    }
    sessionRef.current = session
    const next = Array.from({ length: 7 }, (_, i) => isoDate(i))
    setDates(next)
    setActiveDate(next[0])
    load(next[0])
  })

  const load = async (date: string) => {
    const session = sessionRef.current
    if (!session) {
      return
    }
    try {
      setLoading(true)
      setItems(await staffAppointments(session, date))
    } catch (e) {
      console.error('[StaffAppointments] 加载失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const pickDate = (date: string) => {
    setActiveDate(date)
    load(date)
  }

  const cancel = (item: StaffAppointment) => {
    Taro.showModal({
      title: '取消预约',
      content: `确定取消 ${item.patientName || '患者'} ${item.appointTime} 的预约吗？`,
      confirmColor: '#ef4444',
      success: async res => {
        if (!res.confirm) {
          return
        }
        const session = sessionRef.current
        if (!session) {
          return
        }
        try {
          await staffCancelAppointment(session, item.id)
          Taro.showToast({ title: '已取消', icon: 'success' })
          await load(activeDate)
        } catch (e) {
          console.error('[StaffAppointments] 取消失败', e)
          Taro.showToast({ title: (e as Error).message || '取消失败', icon: 'none' })
        }
      }
    })
  }

  return (
    <View className={styles.page}>
      <ScrollView scrollX className={styles.dateScroll}>
        <View className={styles.dateRow}>
          {dates.map(date => {
            const p = dateParts(date)
            return (
              <View
                key={date}
                className={[styles.dateItem, date === activeDate && styles.dateItemActive].join(' ')}
                onClick={() => pickDate(date)}
              >
                <Text className={[styles.dateWeek, date === activeDate && styles.dateTextActive].join(' ')}>
                  {p.week}
                </Text>
                <Text className={[styles.dateDay, date === activeDate && styles.dateTextActive].join(' ')}>
                  {p.month}/{p.day}
                </Text>
              </View>
            )
          })}
        </View>
      </ScrollView>

      <View className={styles.summaryRow}>
        <Text className={styles.summaryText}>
          {activeDate} 共 {items.length} 条预约
        </Text>
      </View>

      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载…</Text>
        </View>
      ) : null}

      {!loading && items.length === 0 ? (
        <EmptyState title="当天暂无预约" desc="换一天看看，或提醒患者在线自助预约" />
      ) : null}

      {!loading && items.length > 0 ? (
        <View className={styles.list}>
          {items.map(item => (
            <View key={item.id} className={styles.card}>
              <View className={styles.timeBox}>
                <Text className={styles.time}>{item.appointTime}</Text>
                <Text className={styles.doctor}>{item.doctorName || '医生'}</Text>
              </View>
              <View className={styles.info}>
                <Text className={styles.patient}>{item.patientName || '患者'}</Text>
                <Text className={styles.phone}>{item.patientPhoneMasked || '未留手机号'}</Text>
                <Text className={styles.service}>{item.serviceName || '到店咨询'}</Text>
                <Text className={item.status === 'CANCELLED' ? styles.statusMuted : styles.status}>
                  {statusText(item.status)}
                </Text>
              </View>
              {item.status === 'CONFIRMED' ? (
                <View className={styles.cancelButton} onClick={() => cancel(item)}>
                  <Text className={styles.cancelText}>取消</Text>
                </View>
              ) : null}
            </View>
          ))}
        </View>
      ) : null}
    </View>
  )
}

export default StaffAppointmentsPage
