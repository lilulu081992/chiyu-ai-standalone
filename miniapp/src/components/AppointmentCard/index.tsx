import React from 'react'
import { View, Text } from '@tarojs/components'
import type { AppointmentView, Id } from '../../types/patient'
import { dateParts, statusText } from '../../utils/format'
import styles from './index.module.scss'

interface AppointmentCardProps {
  item: AppointmentView
  onCancel?: (id: Id) => void
}

const AppointmentCard: React.FC<AppointmentCardProps> = ({ item, onCancel }) => {
  const d = dateParts(item.date)
  const cancelled = item.status === 'CANCELLED'

  return (
    <View className={styles.card}>
      <View className={[styles.dateBox, cancelled && styles.dateBoxMuted].join(' ')}>
        <Text className={styles.month}>{d.month} 月</Text>
        <Text className={styles.day}>{d.day}</Text>
        <Text className={styles.week}>{d.week}</Text>
      </View>

      <View className={styles.content}>
        <View className={styles.headRow}>
          <Text className={styles.store}>{item.storeName || '门店'}</Text>
          <Text className={[styles.status, cancelled && styles.statusMuted].join(' ')}>
            {statusText(item.status)}
          </Text>
        </View>
        <Text className={styles.line}>
          {item.doctorName || '医生'} · {item.serviceName || '到店咨询'}
        </Text>
        <View className={styles.timeRow}>
          <Text className={styles.time}>{item.time}</Text>
          {!cancelled && onCancel ? (
            <Text className={styles.cancel} onClick={() => onCancel(item.id)}>
              取消预约
            </Text>
          ) : null}
        </View>
      </View>
    </View>
  )
}

export default AppointmentCard
