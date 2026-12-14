import React, { useRef, useState } from 'react'
import { View, Text, ScrollView } from '@tarojs/components'
import Taro, { useDidShow, useLoad } from '@tarojs/taro'
import DoctorCard from '../../components/DoctorCard'
import SectionTitle from '../../components/SectionTitle'
import { api, ensureLogin, setPendingRef } from '../../services/api'
import { setSelectedStoreId } from '../../services/storage'
import type { CampaignView, Doctor, Id, PatientProfile, Store, StoreOverview } from '../../types/patient'
import { priceText } from '../../utils/format'
import styles from './index.module.scss'
import { sameId } from '../../utils/id'

function entryStoreId(options: Record<string, string | undefined>): Id {
  if (options.storeId && options.storeId.trim()) {
    return options.storeId.trim()
  }
  const scene = options.scene
  if (!scene) {
    return 0
  }
  try {
    const decoded = decodeURIComponent(scene)
    const matched = decoded.match(/(?:^|[&,?])storeId=([^&,?]+)/)
    if (matched) {
      return matched[1]
    }
    return /^\d+$/.test(decoded) ? decoded : 0
  } catch (e) {
    console.warn('[Home] 无法解析小程序码 scene', scene, e)
    return 0
  }
}

/**
 * 入口推荐短码。带 refCode 的小程序码 scene 只有 r=短码（微信 scene 上限 32 字符，
 * 放不下 19 位门店 ID），门店由服务端反查；分享卡片则直接把 r 放在页面 query 里。
 */
function entryRefCode(options: Record<string, string | undefined>): string {
  const direct = options.r || options.ref
  if (direct && direct.trim()) {
    return direct.trim()
  }
  const scene = options.scene
  if (!scene) {
    return ''
  }
  try {
    const decoded = decodeURIComponent(scene)
    const matched = decoded.match(/(?:^|[&,?])r=([A-Za-z0-9]{4,16})/)
    return matched ? matched[1] : ''
  } catch (e) {
    console.warn('[Home] 无法解析分享 scene', scene, e)
    return ''
  }
}

const HomePage: React.FC = () => {
  const entryStoreIdRef = useRef<Id>(0)
  const entryRefRef = useRef<string>('')
  const activeStoreIdRef = useRef<Id>(0)
  const [profile, setProfile] = useState<PatientProfile | null>(null)
  const [stores, setStores] = useState<Store[]>([])
  const [storeId, setStoreId] = useState<Id>(0)
  const [overview, setOverview] = useState<StoreOverview | null>(null)
  const [campaigns, setCampaigns] = useState<CampaignView[]>([])
  const [loading, setLoading] = useState(true)

  const storeCampaign = campaigns.find(c => c.rewardType === 'COUPON') || campaigns[0] || null
  const activeStore = stores.find(store => sameId(store.id, storeId)) || null

  useLoad(options => {
    entryStoreIdRef.current = entryStoreId(options)
    const ref = entryRefCode(options)
    entryRefRef.current = ref
    // 先记下短码：ensureLogin 会在首次登录时把它透传给后端发放推荐人积分
    if (ref) {
      setPendingRef(ref)
    }
  })

  useDidShow(() => {
    load()
  })

  const updateStore = (id: Id) => {
    activeStoreIdRef.current = id
    setStoreId(id)
  }

  const updateTitle = (id: Id, list: Store[]) => {
    const selected = list.find(store => sameId(store.id, id))
    Taro.setNavigationBarTitle({ title: selected ? selected.name : '齿语口腔' })
  }

  const loadStoreData = async (id: Id) => {
    setOverview(await api.storeOverview(id))
    try {
      setCampaigns(await api.activeCampaigns(id))
    } catch (e) {
      console.warn('[Home] 营销活动加载失败', e)
      setCampaigns([])
    }
  }

  const load = async () => {
    try {
      setLoading(true)
      const refCode = entryRefRef.current
      entryRefRef.current = ''
      const storedStoreId = entryStoreIdRef.current
      entryStoreIdRef.current = 0
      const [patient, list, resolved] = await Promise.all([
        ensureLogin(),
        api.listStores(),
        // 带短码的小程序码 scene 里没有门店 ID，公开解析一次拿到归属门店
        refCode && !storedStoreId
          ? api.resolveShareLink(refCode).catch(e => {
              console.warn('[Home] 分享短码解析失败', e)
              return null
            })
          : Promise.resolve(null)
      ])
      setProfile(patient)
      setStores(list)

      const requested = storedStoreId || (resolved ? resolved.storeId : 0)
      const candidate = requested || activeStoreIdRef.current
      const active = candidate && list.some(store => sameId(store.id, candidate)) ? candidate : 0
      if (candidate && !active) {
        Taro.showToast({ title: '门店不存在或已停用', icon: 'none' })
      }
      updateStore(active)
      updateTitle(active, list)
      if (active) {
        setSelectedStoreId(active)
        await loadStoreData(active)
      } else {
        setOverview(null)
        setCampaigns([])
      }
    } catch (e) {
      console.error('[Home] 加载首页失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const switchStore = async (id: Id) => {
    if (sameId(id, storeId)) {
      return
    }
    updateStore(id)
    setSelectedStoreId(id)
    updateTitle(id, stores)
    setOverview(null)
    setCampaigns([])
    try {
      setLoading(true)
      await loadStoreData(id)
    } catch (e) {
      console.error('[Home] 切换门店失败', e)
      Taro.showToast({ title: (e as Error).message || '切换失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const showDefault = () => {
    updateStore(0)
    setSelectedStoreId(0)
    setOverview(null)
    setCampaigns([])
    Taro.setNavigationBarTitle({ title: '齿语口腔' })
  }

  const requireStore = (): boolean => {
    if (storeId) {
      return true
    }
    Taro.showToast({ title: '请先选择门店', icon: 'none' })
    return false
  }

  const goStoreDetail = () => {
    if (!requireStore()) {
      return
    }
    Taro.navigateTo({ url: `/pages/store-detail/index?storeId=${storeId}` })
  }

  const goDoctor = (doctor: Doctor) => {
    if (!requireStore()) {
      return
    }
    Taro.navigateTo({ url: `/pages/doctor-slots/index?storeId=${storeId}&doctorId=${doctor.id}` })
  }

  const goChat = () => {
    if (!requireStore()) {
      return
    }
    Taro.navigateTo({ url: `/pages/chat/index?storeId=${storeId}` })
  }

  const callStore = () => {
    const phone = overview && overview.store.publicPhone
    if (phone) {
      Taro.makePhoneCall({ phoneNumber: phone.replace(/[^\d]/g, '') })
    }
  }

  const goCampaignStore = () => {
    if (!requireStore()) {
      return
    }
    const query = storeCampaign
      ? `?id=${storeCampaign.id}&storeId=${storeId}&source=STORE`
      : `?storeId=${storeId}&source=STORE`
    Taro.navigateTo({ url: `/pages/campaign/index${query}` })
  }

  const goShare = () => {
    if (!requireStore()) {
      return
    }
    Taro.navigateTo({ url: `/pages/settings/index?storeId=${storeId}` })
  }

  const goRecords = () => {
    Taro.navigateTo({ url: '/pages/campaign-records/index' })
  }

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <View className={styles.headerTop}>
          <View className={styles.brandMark}>
            <View className={styles.brandTooth} />
          </View>
          <Text className={styles.brandName}>齿语口腔</Text>
          <Text className={styles.hello}>您好{profile ? `，${profile.nickname}` : ''}</Text>
        </View>
        <View className={styles.brandRow}>
          <Text className={styles.brand}>{activeStore ? activeStore.name : '请选择门店'}</Text>
          {activeStore ? (
            <View className={styles.openBadge}>
              <View className={styles.openDot} />
              <Text className={styles.openText}>营业中</Text>
            </View>
          ) : null}
        </View>
        <Text className={styles.slogan}>
          {activeStore
            ? activeStore.address
            : `共 ${stores.length || 3} 家门店 · 就近选择`}
        </Text>
        <View className={styles.headerArc} />
      </View>

      <View className={styles.body}>
        <ScrollView scrollX className={styles.storeScroll}>
          <View className={styles.storeRow}>
            <View
              className={[styles.storeChip, !storeId && styles.storeChipActive].join(' ')}
              onClick={showDefault}
            >
              <Text className={styles.storeChipText}>平台首页</Text>
            </View>
            {stores.map(store => (
              <View
                key={store.id}
                className={[styles.storeChip, sameId(store.id, storeId) && styles.storeChipActive].join(' ')}
                onClick={() => switchStore(store.id)}
              >
                <Text className={styles.storeChipText}>{store.name}</Text>
              </View>
            ))}
          </View>
        </ScrollView>

        <View className={styles.quickRow}>
          <View className={styles.quickCard} onClick={goStoreDetail}>
            <View className={[styles.quickIcon, styles.quickIconCalendar].join(' ')} />
            <View className={styles.quickInfo}>
              <Text className={styles.quickTitle}>在线预约</Text>
              <Text className={styles.quickDesc}>选医生 · 选时间</Text>
            </View>
          </View>
          <View className={styles.quickCardAlt} onClick={goChat}>
            <View className={[styles.quickIconAlt, styles.quickIconChat].join(' ')} />
            <View className={styles.quickInfo}>
              <Text className={styles.quickTitle}>在线咨询</Text>
              <Text className={styles.quickDesc}>价格 · 排班 · 地址</Text>
            </View>
          </View>
        </View>

        {storeId ? (
          <View>
            <View className={styles.marketingCard} onClick={goCampaignStore}>
              <View className={styles.marketingMain}>
                <Text className={styles.marketingTag}>到店有礼</Text>
                <Text className={styles.marketingTitle}>
                  {storeCampaign
                    ? `${storeCampaign.title} · ${storeCampaign.rewardName}`
                    : '新客到店 · 领 50 元代金券'}
                </Text>
                <Text className={styles.marketingDesc}>
                  {storeCampaign
                    ? (storeCampaign.subtitle || storeCampaign.description)
                    : '填写资料即可领取，到店消费直接抵扣'}
                </Text>
              </View>
              <View className={styles.marketingCta}>
                <Text className={styles.marketingCtaText}>
                  {storeCampaign && storeCampaign.claimed ? '已领取' : '立即领取'}
                </Text>
              </View>
            </View>

            <View className={styles.marketingRow}>
              <View className={styles.marketingMini} onClick={goShare}>
                <Text className={styles.marketingMiniTitle}>分享得积分</Text>
                <Text className={styles.marketingMiniDesc}>生成门店码 · 分享给好友</Text>
              </View>
              <View className={styles.marketingMini} onClick={goRecords}>
                <Text className={styles.marketingMiniTitle}>我的福利</Text>
                <Text className={styles.marketingMiniDesc}>积分 · 代金券</Text>
              </View>
            </View>
          </View>
        ) : null}

        {loading ? (
          <View className={styles.loading}>
            <Text className={styles.loadingText}>正在加载门店信息…</Text>
          </View>
        ) : null}

        {!loading && !storeId ? (
          <View className={styles.defaultCard}>
            <Text className={styles.defaultTitle}>欢迎来到齿语口腔</Text>
            <Text className={styles.defaultDesc}>选择一家门店，即可查看门店地址、电话、医生排班与到店福利。</Text>
            <View className={styles.defaultStoreList}>
              {stores.map(store => (
                <View key={store.id} className={styles.defaultStoreItem} onClick={() => switchStore(store.id)}>
                  <View className={styles.defaultStoreInfo}>
                    <Text className={styles.defaultStoreName}>{store.name}</Text>
                    <Text className={styles.defaultStoreText}>{store.address}</Text>
                    <Text className={styles.defaultStoreText}>{store.businessHours}</Text>
                  </View>
                  <Text className={styles.defaultStoreAction}>进入</Text>
                </View>
              ))}
            </View>
          </View>
        ) : null}

        {overview ? (
          <View>
            <SectionTitle title="诊疗项目" extra="价格透明" />
            <View className={styles.serviceGrid}>
              {overview.services.map(service => (
                <View key={service.id} className={styles.serviceCard} onClick={goStoreDetail}>
                  <View className={styles.serviceHead}>
                    <Text className={styles.serviceName}>{service.name}</Text>
                    <Text className={styles.serviceTag}>{service.category}</Text>
                  </View>
                  <Text className={styles.servicePrice}>
                    {priceText(service.priceMin, service.priceMax, service.priceUnit)}
                  </Text>
                </View>
              ))}
            </View>

            <SectionTitle title="医生团队" extra="查看全部" onExtra={goStoreDetail} />
            {overview.doctors.map(doctor => (
              <DoctorCard key={doctor.id} doctor={doctor} onClick={goDoctor} />
            ))}

            <SectionTitle title="门店信息" />
            <View className={styles.storeCard}>
              <Text className={styles.storeName}>{overview.store.name}</Text>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>地址</Text>
                <Text className={styles.infoValue}>{overview.store.address}</Text>
              </View>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>营业</Text>
                <Text className={styles.infoValue}>{overview.store.businessHours}</Text>
              </View>
              <View className={styles.infoRow}>
                <Text className={styles.infoLabel}>停车</Text>
                <Text className={styles.infoValue}>{overview.store.parking}</Text>
              </View>
              <View className={styles.phoneRow} onClick={callStore}>
                <Text className={styles.phoneLabel}>门店电话</Text>
                <Text className={styles.phoneValue}>{overview.store.publicPhone}</Text>
              </View>
            </View>
          </View>
        ) : null}
      </View>
    </View>
  )
}

export default HomePage
