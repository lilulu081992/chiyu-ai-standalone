import React, { useState } from 'react'
import { View, Text, ScrollView } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { api, ensureLogin } from '../../services/api'
import { getSelectedStoreId } from '../../services/storage'
import type { Id, PointsTxnView, StorePoints } from '../../types/patient'
import styles from './index.module.scss'

interface StoreOption {
  id: Id
  name: string
}

/** 后端 LIMIT 100，一次拉全量后前端按门店筛选，切换不再发请求 */
const PointsTxnsPage: React.FC = () => {
  const [txns, setTxns] = useState<PointsTxnView[]>([])
  const [stores, setStores] = useState<StoreOption[]>([])
  const [balance, setBalance] = useState(0)
  const [activeStore, setActiveStore] = useState<Id>(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useDidShow(() => {
    load()
  })

  const load = async () => {
    try {
      setLoading(true)
      setError('')
      await ensureLogin()
      const [list, points] = await Promise.all([
        api.myPointsTxns(),
        api.myPoints().catch((): StorePoints[] => [])
      ])
      setTxns(list)
      setBalance(points.reduce<number>((sum, item) => sum + (item.balance || 0), 0))
      const map = new Map<string, StoreOption>()
      list.forEach(item => {
        const key = String(item.storeId || '')
        if (key && !map.has(key)) {
          map.set(key, { id: item.storeId, name: item.storeName || '门店' })
        }
      })
      setStores(Array.from(map.values()))
      if (activeStore && !Array.from(map.values()).some(s => String(s.id) === String(activeStore))) {
        setActiveStore(0)
      }
    } catch (e) {
      const message = (e as Error).message || '加载失败，请稍后重试'
      setError(message)
      console.error('[PointsTxns] 积分明细加载失败', e)
    } finally {
      setLoading(false)
    }
  }

  const goShare = () => {
    const storeId = getSelectedStoreId()
    Taro.navigateTo({
      url: storeId ? `/pages/settings/index?storeId=${storeId}` : '/pages/settings/index'
    })
  }

  const visible = activeStore
    ? txns.filter(item => String(item.storeId) === String(activeStore))
    : txns
  const income = visible
    .filter(item => item.direction === 'IN')
    .reduce((sum, item) => sum + Math.abs(item.signedAmount || item.amount || 0), 0)
  const outgoing = visible
    .filter(item => item.direction === 'OUT')
    .reduce((sum, item) => sum + Math.abs(item.signedAmount || item.amount || 0), 0)
  const timeText = (value: string) => (value ? value.replace('T', ' ').slice(0, 16) : '')

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <Text className={styles.headerLabel}>当前可用积分</Text>
        <Text className={styles.headerValue}>{balance}</Text>
        <Text className={styles.headerDesc}>收费开单时可按门店比例抵扣现金</Text>
        <View className={styles.summary}>
          <View className={styles.summaryItem}>
            <Text className={styles.summaryLabel}>增加</Text>
            <Text className={styles.summaryIncome}>+{income}</Text>
          </View>
          <View className={styles.summaryDivider} />
          <View className={styles.summaryItem}>
            <Text className={styles.summaryLabel}>减少</Text>
            <Text className={styles.summaryOutgoing}>-{outgoing}</Text>
          </View>
          <View className={styles.summaryDivider} />
          <View className={styles.summaryItem}>
            <Text className={styles.summaryLabel}>笔数</Text>
            <Text className={styles.summaryCount}>{visible.length}</Text>
          </View>
        </View>
      </View>

      <View className={styles.body}>
        {stores.length > 1 ? (
          <ScrollView scrollX className={styles.storeScroll}>
            <View
              className={!activeStore ? styles.chipActive : styles.chip}
              onClick={() => setActiveStore(0)}
            >
              <Text className={!activeStore ? styles.chipTextActive : styles.chipText}>全部门店</Text>
            </View>
            {stores.map(store => (
              <View
                key={String(store.id)}
                className={String(store.id) === String(activeStore) ? styles.chipActive : styles.chip}
                onClick={() => setActiveStore(store.id)}
              >
                <Text className={String(store.id) === String(activeStore) ? styles.chipTextActive : styles.chipText}>
                  {store.name}
                </Text>
              </View>
            ))}
          </ScrollView>
        ) : null}

        {loading ? (
          <View className={styles.loading}>
            <Text className={styles.loadingText}>正在加载积分明细…</Text>
          </View>
        ) : null}

        {!loading && error ? (
          <View className={styles.errorCard}>
            <Text className={styles.errorText}>{error}</Text>
            <View className={styles.retryButton} onClick={load}>
              <Text className={styles.retryText}>重新加载</Text>
            </View>
          </View>
        ) : null}

        {!loading && !error && visible.length === 0 ? (
          <EmptyState
            title="还没有积分变动"
            desc="分享给好友或参与门店活动即可获得积分"
            actionText="去分享得积分"
            onAction={goShare}
          />
        ) : null}

        {!loading && !error && visible.length > 0 ? (
          <View className={styles.list}>
            {visible.map(item => {
              const isIn = item.direction === 'IN'
              return (
                <View className={styles.row} key={String(item.id)}>
                  <View className={styles.rowLeft}>
                    <Text className={styles.rowTitle}>{item.typeLabel || (isIn ? '积分增加' : '积分减少')}</Text>
                    {item.remark ? <Text className={styles.rowRemark}>{item.remark}</Text> : null}
                    <Text className={styles.rowMeta}>
                      {item.storeName || '门店'} · {timeText(item.createdAt)}
                    </Text>
                  </View>
                  <View className={styles.rowRight}>
                    <Text className={isIn ? styles.amountIn : styles.amountOut}>
                      {isIn ? '+' : '-'}{Math.abs(item.signedAmount || item.amount || 0)}
                    </Text>
                    <Text className={styles.rowBalance}>余额 {item.balanceAfter}</Text>
                    <Text className={isIn ? styles.directionIn : styles.directionOut}>
                      {isIn ? '增加' : '减少'}
                    </Text>
                  </View>
                </View>
              )
            })}
            <Text className={styles.listFoot}>仅展示最近 100 条积分变动</Text>
          </View>
        ) : null}
      </View>
    </View>
  )
}

export default PointsTxnsPage
