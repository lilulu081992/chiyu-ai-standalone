import React, { useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { api, ensureLogin } from '../../services/api'
import { getSelectedStoreId } from '../../services/storage'
import type { CampaignClaim, StorePoints } from '../../types/patient'
import styles from './index.module.scss'

const CampaignRecordsPage: React.FC = () => {
  const [claims, setClaims] = useState<CampaignClaim[]>([])
  const [points, setPoints] = useState<StorePoints[]>([])
  const [loading, setLoading] = useState(true)

  useDidShow(() => {
    load()
  })

  const load = async () => {
    try {
      setLoading(true)
      await ensureLogin()
      const [claimList, pointList] = await Promise.all([
        api.myCampaignClaims(),
        api.myPoints().catch(() => [])
      ])
      setClaims(claimList)
      setPoints(pointList)
    } catch (e) {
      console.error('[CampaignRecords] 加载领取记录失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const goCampaign = () => {
    const storeId = getSelectedStoreId()
    Taro.navigateTo({
      url: storeId ? `/pages/campaign/index?storeId=${storeId}&source=STORE` : '/pages/campaign/index'
    })
  }

  const statusText = (status: string) => {
    if (status === 'USED') return '已使用'
    if (status === 'LOCKED') return '结算中'
    if (status === 'VOID') return '已失效'
    return '可使用'
  }

  const sourceText = (source: string) => {
    if (source === 'SHARE') {
      return '好友分享'
    }
    if (source === 'STORE') {
      return '到店领取'
    }
    return '活动领取'
  }

  const timeText = (value: string) => (value ? value.replace('T', ' ').slice(0, 16) : '')

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <Text className={styles.headerTitle}>我的福利</Text>
        <Text className={styles.headerDesc}>
          {claims.length > 0 ? `共 ${claims.length} 份奖励，到店出示权益码即可核销` : '参与门店活动，领取积分与代金券'}
        </Text>
      </View>

      <View className={styles.body}>
        {points.length > 0 ? (
          <View className={styles.card}>
            <View className={styles.cardHead}>
              <Text className={styles.cardTitle}>门店积分</Text>
              <Text className={styles.status}>收费可抵扣</Text>
            </View>
            {points.map(p => (
              <View className={styles.pointsRow} key={p.storeId}>
                <Text className={styles.pointsStore}>{p.storeName}</Text>
                <Text className={styles.pointsValue}>{p.balance} 分</Text>
                <Text className={styles.pointsRate}>{p.pointsPerYuan} 分 = 1 元</Text>
              </View>
            ))}
          </View>
        ) : null}

        {loading ? (
          <View className={styles.loading}>
            <Text className={styles.loadingText}>正在加载…</Text>
          </View>
        ) : null}

        {!loading && claims.length === 0 ? (
          <EmptyState
            title="还没有领取记录"
            desc="去活动页填写资料，即可领取到店礼"
            actionText="去参与活动"
            onAction={goCampaign}
          />
        ) : null}

        {!loading && claims.map(claim => (
          <View className={styles.card} key={claim.id}>
            <View className={styles.cardHead}>
              <Text className={styles.cardTitle}>{claim.campaignTitle}</Text>
              <Text className={styles.status}>{statusText(claim.status)}</Text>
            </View>

            <View className={styles.rewardRow}>
              <Text className={styles.rewardValue}>
                {claim.rewardUnit === '积分' ? `+${claim.rewardValue}` : `¥${claim.rewardValue}`}
              </Text>
              <Text className={styles.rewardUnit}>{claim.rewardUnit}</Text>
              <Text className={styles.rewardName}>{claim.rewardName}</Text>
            </View>

            <View className={styles.codeBox}>
              <Text className={styles.codeLabel}>权益码</Text>
              <Text className={styles.codeValue}>{claim.rewardCode}</Text>
            </View>

            <View className={styles.metaRow}>
              <Text className={styles.metaText}>{claim.storeName}</Text>
              <Text className={styles.metaText}>{sourceText(claim.source)} · {timeText(claim.createdAt)}</Text>
            </View>
          </View>
        ))}

        {!loading && claims.length > 0 ? (
          <View className={styles.moreButton} onClick={goCampaign}>
            <Text className={styles.moreText}>再逛逛门店活动</Text>
          </View>
        ) : null}
      </View>
    </View>
  )
}

export default CampaignRecordsPage
