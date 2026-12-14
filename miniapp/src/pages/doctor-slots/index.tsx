import React, { useState } from 'react'
import { View, Text, ScrollView } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import SectionTitle from '../../components/SectionTitle'
import { api } from '../../services/api'
import type { Doctor, Id } from '../../types/patient'
import { dateParts, isoDate, weekdayText } from '../../utils/format'
import styles from './index.module.scss'
import { sameId } from '../../utils/id'

const DoctorSlotsPage: React.FC = () => {
  const [storeId, setStoreId] = useState<Id>(0)
  const [doctorId, setDoctorId] = useState<Id>(0)
  const [serviceItemId, setServiceItemId] = useState<Id>(0)
  const [doctor, setDoctor] = useState<Doctor | null>(null)
  const [dates, setDates] = useState<string[]>([])
  const [activeDate, setActiveDate] = useState('')
  const [slots, setSlots] = useState<string[]>([])
  const [activeSlot, setActiveSlot] = useState('')
  const [loading, setLoading] = useState(true)

  useLoad(options => {
    const sid: Id = options.storeId || 0
    const did: Id = options.doctorId || 0
    const svc: Id = options.serviceItemId || 0
    setStoreId(sid)
    setDoctorId(did)
    setServiceItemId(svc)

    const next = Array.from({ length: 7 }, (_, i) => isoDate(i))
    setDates(next)
    setActiveDate(next[0])
    init(sid, did, next[0])
  })

  const init = async (sid: Id, did: Id, date: string) => {
    if (!sid || !did) {
      setLoading(false)
      return
    }
    try {
      const overview = await api.storeOverview(sid)
      const target = overview.doctors.find(d => sameId(d.id, did)) || null
      setDoctor(target)
      await loadSlots(sid, did, date)
    } catch (e) {
      console.error('[DoctorSlots] 加载医生失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
      setLoading(false)
    }
  }

  const loadSlots = async (sid: Id, did: Id, date: string) => {
    try {
      setLoading(true)
      setSlots(await api.slots(sid, did, date))
    } catch (e) {
      console.error('[DoctorSlots] 加载号源失败', e)
      setSlots([])
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const pickDate = (date: string) => {
    setActiveDate(date)
    setActiveSlot('')
    loadSlots(storeId, doctorId, date)
  }

  const next = () => {
    if (!activeSlot) {
      Taro.showToast({ title: '请选择就诊时间', icon: 'none' })
      return
    }
    const service = serviceItemId ? `&serviceItemId=${serviceItemId}` : ''
    Taro.navigateTo({
      url: `/pages/booking-confirm/index?storeId=${storeId}&doctorId=${doctorId}&date=${activeDate}&time=${activeSlot}${service}`
    })
  }

  return (
    <View className={styles.page}>
      {doctor ? (
        <View className={styles.doctorCard}>
          <View className={styles.avatar}>
            <Text className={styles.initial}>{doctor.name.slice(0, 1)}</Text>
          </View>
          <View className={styles.doctorInfo}>
            <View className={styles.nameRow}>
              <Text className={styles.name}>{doctor.name}</Text>
              <Text className={styles.title}>{doctor.title}</Text>
            </View>
            <Text className={styles.specialty}>擅长 {doctor.specialty}</Text>
            <Text className={styles.schedule}>{weekdayText(doctor.scheduleDays)}出诊</Text>
          </View>
        </View>
      ) : null}

      <SectionTitle title="选择日期" />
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

      <SectionTitle title="可约时段" extra={activeSlot ? `已选 ${activeSlot}` : ''} />

      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在查询号源…</Text>
        </View>
      ) : null}

      {!loading && slots.length === 0 ? (
        <EmptyState title="当天暂无号源" desc="换一天看看，或者联系门店前台帮您协调" />
      ) : null}

      {!loading && slots.length > 0 ? (
        <View className={styles.slotGrid}>
          {slots.map(slot => (
            <View
              key={slot}
              className={[styles.slot, slot === activeSlot && styles.slotActive].join(' ')}
              onClick={() => setActiveSlot(slot)}
            >
              <Text className={[styles.slotText, slot === activeSlot && styles.slotTextActive].join(' ')}>
                {slot}
              </Text>
            </View>
          ))}
        </View>
      ) : null}

      <View className={styles.bottomBar}>
        <View className={styles.summary}>
          <Text className={styles.summaryLabel}>就诊时间</Text>
          <Text className={styles.summaryValue}>
            {activeSlot ? `${activeDate} ${activeSlot}` : '请选择时段'}
          </Text>
        </View>
        <View
          className={[styles.nextButton, !activeSlot && styles.nextButtonDisabled].join(' ')}
          onClick={next}
        >
          <Text className={styles.nextButtonText}>下一步</Text>
        </View>
      </View>
    </View>
  )
}

export default DoctorSlotsPage
