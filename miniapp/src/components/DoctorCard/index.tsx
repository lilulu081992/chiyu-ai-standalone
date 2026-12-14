import React from 'react'
import { View, Text } from '@tarojs/components'
import type { Doctor } from '../../types/patient'
import { weekdayText } from '../../utils/format'
import styles from './index.module.scss'

interface DoctorCardProps {
  doctor: Doctor
  onClick?: (doctor: Doctor) => void
}

const DoctorCard: React.FC<DoctorCardProps> = ({ doctor, onClick }) => (
  <View className={styles.card} onClick={() => onClick && onClick(doctor)}>
    <View className={styles.avatar}>
      <Text className={styles.initial}>{doctor.name.slice(0, 1)}</Text>
    </View>
    <View className={styles.info}>
      <View className={styles.nameRow}>
        <Text className={styles.name}>{doctor.name}</Text>
        <Text className={styles.title}>{doctor.title}</Text>
      </View>
      <Text className={styles.specialty}>{doctor.specialty}</Text>
      <Text className={styles.schedule}>{weekdayText(doctor.scheduleDays)}</Text>
    </View>
    <View className={styles.action}>
      <Text className={styles.actionText}>预约</Text>
    </View>
  </View>
)

export default DoctorCard
