import React from 'react'
import { View, Text } from '@tarojs/components'
import styles from './index.module.scss'

interface SectionTitleProps {
  title: string
  extra?: string
  onExtra?: () => void
}

const SectionTitle: React.FC<SectionTitleProps> = ({ title, extra, onExtra }) => (
  <View className={styles.row}>
    <View className={styles.left}>
      <View className={styles.bar} />
      <Text className={styles.title}>{title}</Text>
    </View>
    {extra ? (
      <Text className={styles.extra} onClick={onExtra}>
        {extra}
      </Text>
    ) : null}
  </View>
)

export default SectionTitle
