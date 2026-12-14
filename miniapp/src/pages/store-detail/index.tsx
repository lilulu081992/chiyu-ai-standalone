import React, { useRef, useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useDidShow, useLoad } from '@tarojs/taro'
import DoctorCard from '../../components/DoctorCard'
import SectionTitle from '../../components/SectionTitle'
import { api } from '../../services/api'
import { getSelectedStoreId, setSelectedStoreId } from '../../services/storage'
import type { Doctor, Id, StoreOverview } from '../../types/patient'
import { priceText } from '../../utils/format'
import styles from './index.module.scss'
import { sameId } from '../../utils/id'

const StoreDetailPage: React.FC = () => {
  const storeIdRef = useRef<Id>(0)
  const [storeId, setStoreId] = useState<Id>(0)
  const [overview, setOverview] = useState<StoreOverview | null>(null)
  const [selectedService, setSelectedService] = useState<Id | undefined>(undefined)
  const [loading, setLoading] = useState(true)

  useLoad(options => {
    const id: Id = options.storeId || 0
    storeIdRef.current = id
    setStoreId(id)
  })

  useDidShow(() => {
    load()
  })

  const load = async () => {
    try {
      setLoading(true)
      let id = storeIdRef.current
      if (!id) {
        const stores = await api.listStores()
        const saved = getSelectedStoreId()
        id = stores.some(s => sameId(s.id, saved)) ? saved : (stores[0] ? stores[0].id : 0)
        storeIdRef.current = id
        setStoreId(id)
        if (id) {
          setSelectedStoreId(id)
        }
      }
      if (id) {
        setOverview(await api.storeOverview(id))
      }
    } catch (e) {
      console.error('[StoreDetail] 加载门店失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const toggleService = (id: Id) => {
    setSelectedService(prev => (sameId(prev as Id, id) ? undefined : id))
  }

  const goDoctor = (doctor: Doctor) => {
    if (!storeId) {
      return
    }
    const service = selectedService ? `&serviceItemId=${selectedService}` : ''
    Taro.navigateTo({
      url: `/pages/doctor-slots/index?storeId=${storeId}&doctorId=${doctor.id}${service}`
    })
  }

  const scrollToDoctors = () => {
    Taro.pageScrollTo({ selector: '#doctor-list', duration: 300 })
  }

  const callStore = () => {
    if (overview) {
      Taro.makePhoneCall({ phoneNumber: overview.store.publicPhone.replace(/[^\d]/g, '') })
    }
  }

  const selectedName = overview && selectedService
    ? (overview.services.find(s => sameId(s.id, selectedService)) || { name: '' }).name
    : ''

  return (
    <View className={styles.page}>
      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载…</Text>
        </View>
      ) : null}

      {overview ? (
        <View>
          <View className={styles.hero}>
            <Text className={styles.heroName}>{overview.store.name}</Text>
            <Text className={styles.heroLine}>{overview.store.address}</Text>
            <Text className={styles.heroLine}>{overview.store.businessHours}</Text>
            <View className={styles.heroPhone} onClick={callStore}>
              <Text className={styles.heroPhoneText}>拨打门店电话 {overview.store.publicPhone}</Text>
            </View>
          </View>

          <View className={styles.body}>
            <SectionTitle title="诊疗项目" extra="点选后可预约" />
            <View className={styles.serviceGrid}>
              {overview.services.map(service => (
                <View
                  key={service.id}
                  className={[
                    styles.serviceCard,
                    selectedService === service.id && styles.serviceCardActive
                  ].join(' ')}
                  onClick={() => toggleService(service.id)}
                >
                  <View className={styles.serviceHead}>
                    <Text className={styles.serviceName}>{service.name}</Text>
                    <Text className={styles.serviceTag}>{service.category}</Text>
                  </View>
                  <Text className={styles.servicePrice}>
                    {priceText(service.priceMin, service.priceMax, service.priceUnit)}
                  </Text>
                  {selectedService === service.id ? (
                    <Text className={styles.selectedMark}>已选择</Text>
                  ) : null}
                </View>
              ))}
            </View>

            <View id="doctor-list">
              <SectionTitle title="医生团队" extra="点击医生选时间" />
              {overview.doctors.map(doctor => (
                <DoctorCard key={doctor.id} doctor={doctor} onClick={goDoctor} />
              ))}
            </View>

            <View className={styles.parkingCard}>
              <Text className={styles.parkingTitle}>停车与到店</Text>
              <Text className={styles.parkingText}>{overview.store.parking}</Text>
            </View>
          </View>

          <View className={styles.bottomBar}>
            <View className={styles.selectedInfo}>
              <Text className={styles.selectedLabel}>当前项目</Text>
              <Text className={styles.selectedValue}>{selectedName || '未选择（可到店咨询）'}</Text>
            </View>
            <View className={styles.selectButton} onClick={scrollToDoctors}>
              <Text className={styles.selectButtonText}>选择医生</Text>
            </View>
          </View>
        </View>
      ) : null}
    </View>
  )
}

export default StoreDetailPage
