import React, { useState } from 'react'
import { View, Text, Input, Button } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import { api, ensureLogin, refreshProfile } from '../../services/api'
import type { AppointmentView, Id, PatientProfile } from '../../types/patient'
import { dateParts } from '../../utils/format'
import { IS_WEAPP } from '../../utils/platform'
import styles from './index.module.scss'
import { sameId } from '../../utils/id'

const BookingConfirmPage: React.FC = () => {
  const [storeId, setStoreId] = useState<Id>(0)
  const [doctorId, setDoctorId] = useState<Id>(0)
  const [serviceItemId, setServiceItemId] = useState<Id>(0)
  const [date, setDate] = useState('')
  const [time, setTime] = useState('')
  const [storeName, setStoreName] = useState('')
  const [doctorName, setDoctorName] = useState('')
  const [serviceName, setServiceName] = useState('到店咨询')
  const [profile, setProfile] = useState<PatientProfile | null>(null)
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [result, setResult] = useState<AppointmentView | null>(null)

  useLoad(options => {
    const sid: Id = options.storeId || 0
    const did: Id = options.doctorId || 0
    const svc: Id = options.serviceItemId || 0
    const day = options.date || ''
    const slot = options.time || ''
    setStoreId(sid)
    setDoctorId(did)
    setServiceItemId(svc)
    setDate(day)
    setTime(slot)
    init(sid, did, svc)
  })

  const init = async (sid: Id, did: Id, svc: Id) => {
    try {
      const patient = await ensureLogin()
      setProfile(patient)
      setName(patient.nickname || '')
    } catch (e) {
      console.error('[BookingConfirm] 登录失败', e)
    }
    try {
      const overview = await api.storeOverview(sid)
      setStoreName(overview.store.name)
      const doctor = overview.doctors.find(d => sameId(d.id, did))
      setDoctorName(doctor ? doctor.name : '')
      const service = svc ? overview.services.find(s => sameId(s.id, svc)) : undefined
      if (service) {
        setServiceName(service.name)
      }
    } catch (e) {
      console.warn('[BookingConfirm] 门店信息读取失败', e)
    }
  }

  const bindWxPhone = async (code?: string) => {
    if (!code) {
      Taro.showToast({ title: '已取消手机号授权', icon: 'none' })
      return
    }
    try {
      const updated = await api.bindPhone({ code })
      setProfile(updated)
      refreshProfile(updated)
      Taro.showToast({ title: '绑定成功', icon: 'success' })
    } catch (e) {
      console.error('[BookingConfirm] 微信手机号绑定失败', e)
      Taro.showToast({ title: (e as Error).message || '绑定失败', icon: 'none' })
    }
  }

  const submit = async () => {
    if (!name.trim()) {
      Taro.showToast({ title: '请填写就诊人姓名', icon: 'none' })
      return
    }
    try {
      setSubmitting(true)
      let current = profile
      if (!current) {
        current = await ensureLogin()
        setProfile(current)
      }
      if (!current.phoneBound) {
        if (!/^1[3-9]\d{9}$/.test(phone.trim())) {
          Taro.showToast({ title: '请填写正确的手机号', icon: 'none' })
          return
        }
        current = await api.bindPhone({ phone: phone.trim() })
        setProfile(current)
        refreshProfile(current)
      }
      const appointment = await api.book({
        storeId,
        doctorId,
        serviceItemId: serviceItemId || undefined,
        date,
        time,
        patientName: name.trim()
      })
      console.log('[BookingConfirm] 预约成功', appointment.id)
      setResult(appointment)
    } catch (e) {
      console.error('[BookingConfirm] 预约失败', e)
      Taro.showToast({ title: (e as Error).message || '预约失败', icon: 'none' })
    } finally {
      setSubmitting(false)
    }
  }

  const goMine = () => {
    Taro.switchTab({ url: '/pages/booking/index' })
  }

  const goHome = () => {
    Taro.switchTab({ url: '/pages/home/index' })
  }

  const parts = dateParts(date)

  if (result) {
    return (
      <View className={styles.page}>
        <View className={styles.successCard}>
          <View className={styles.successIcon}>
            <View className={styles.checkStem} />
            <View className={styles.checkArm} />
          </View>
          <Text className={styles.successTitle}>预约成功</Text>
          <Text className={styles.successDesc}>门店会提前与您确认，请按时到店</Text>

          <View className={styles.successInfo}>
            <View className={styles.infoRow}>
              <Text className={styles.infoLabel}>门店</Text>
              <Text className={styles.infoValue}>{result.storeName || storeName}</Text>
            </View>
            <View className={styles.infoRow}>
              <Text className={styles.infoLabel}>医生</Text>
              <Text className={styles.infoValue}>{result.doctorName || doctorName}</Text>
            </View>
            <View className={styles.infoRow}>
              <Text className={styles.infoLabel}>项目</Text>
              <Text className={styles.infoValue}>{result.serviceName || serviceName}</Text>
            </View>
            <View className={styles.infoRow}>
              <Text className={styles.infoLabel}>时间</Text>
              <Text className={styles.infoValue}>{result.date} {result.time}</Text>
            </View>
          </View>

          <View className={styles.successButton} onClick={goMine}>
            <Text className={styles.successButtonText}>查看我的预约</Text>
          </View>
          <Text className={styles.backHome} onClick={goHome}>返回首页</Text>
        </View>
      </View>
    )
  }

  return (
    <View className={styles.page}>
      <View className={styles.summaryCard}>
        <View className={styles.dateBox}>
          <Text className={styles.dateMonth}>{parts.month} 月</Text>
          <Text className={styles.dateDay}>{parts.day}</Text>
          <Text className={styles.dateWeek}>{parts.week}</Text>
        </View>
        <View className={styles.summaryInfo}>
          <Text className={styles.storeName}>{storeName || '门店'}</Text>
          <Text className={styles.summaryLine}>{doctorName || '医生'} · {serviceName}</Text>
          <Text className={styles.summaryTime}>{time}</Text>
        </View>
      </View>

      <View className={styles.formCard}>
        <View className={styles.formRow}>
          <Text className={styles.formLabel}>就诊人</Text>
          <Input
            className={styles.input}
            value={name}
            maxlength={20}
            placeholder="请填写就诊人姓名"
            onInput={e => setName(e.detail.value)}
          />
        </View>

        {profile && profile.phoneBound ? (
          <View className={styles.formRow}>
            <Text className={styles.formLabel}>手机号</Text>
            <Text className={styles.phoneText}>{profile.phoneMasked}</Text>
          </View>
        ) : (
          <>
            {IS_WEAPP ? (
              <View className={styles.formRow}>
                <Text className={styles.formLabel}>微信授权</Text>
                <Button
                  className={styles.wechatButton}
                  openType="getPhoneNumber"
                  onGetPhoneNumber={e => bindWxPhone(e.detail.code)}
                >
                  一键绑定手机号
                </Button>
              </View>
            ) : null}
            <View className={styles.formRow}>
              <Text className={styles.formLabel}>手机号</Text>
              <Input
                className={styles.input}
                type="number"
                maxlength={11}
                value={phone}
                placeholder="用于门店联系您"
                onInput={e => setPhone(e.detail.value)}
              />
            </View>
          </>
        )}
      </View>

      <View className={styles.tips}>
        <Text className={styles.tipLine}>· 请提前 10 分钟到店，携带身份证与医保卡</Text>
        <Text className={styles.tipLine}>· 如需取消，请提前在「我的预约」操作，释放号源</Text>
      </View>

      <View className={styles.bottomBar}>
        <View
          className={[styles.submitButton, submitting && styles.submitDisabled].join(' ')}
          onClick={submitting ? undefined : submit}
        >
          <Text className={styles.submitText}>{submitting ? '提交中…' : '确认预约'}</Text>
        </View>
      </View>
    </View>
  )
}

export default BookingConfirmPage
