import React, { useState } from 'react'
import { View, Text, Input, Button } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import { api, ensureLogin, refreshProfile } from '../../services/api'
import { getSelectedStoreId, getStaffSession } from '../../services/storage'
import type { PatientProfile, StaffSession, StorePoints } from '../../types/patient'
import { IS_WEAPP } from '../../utils/platform'
import styles from './index.module.scss'

const MinePage: React.FC = () => {
  const [profile, setProfile] = useState<PatientProfile | null>(null)
  const [phone, setPhone] = useState('')
  const [binding, setBinding] = useState(false)
  const [staff, setStaff] = useState<StaffSession | null>(null)
  const [points, setPoints] = useState(0)

  useDidShow(() => {
    load()
  })

  const load = async () => {
    try {
      const patient = await ensureLogin()
      setProfile(patient)
      setStaff(getStaffSession())
      // 以实时余额为准；预览或接口不可用时回退登录态带出的合计
      const list = await api.myPoints().catch((): StorePoints[] => [])
      setPoints(list.length
        ? list.reduce<number>((sum, item) => sum + (item.balance || 0), 0)
        : (patient.totalPoints || 0))
    } catch (e) {
      console.error('[Mine] 加载资料失败', e)
    }
  }

  const bindPhone = async () => {
    const value = phone.trim()
    if (!/^1[3-9]\d{9}$/.test(value)) {
      Taro.showToast({ title: '请输入正确的手机号', icon: 'none' })
      return
    }
    await submitBind({ phone: value })
  }

  /** 微信 getPhoneNumber 回调：code 交给后端换手机号，前端不接触明文 */
  const bindWxPhone = async (code?: string) => {
    if (!code) {
      Taro.showToast({ title: '已取消手机号授权', icon: 'none' })
      return
    }
    await submitBind({ code })
  }

  const submitBind = async (payload: { code?: string; phone?: string }) => {
    try {
      setBinding(true)
      const updated = await api.bindPhone(payload)
      setProfile(updated)
      refreshProfile(updated)
      setPhone('')
      Taro.showToast({ title: '绑定成功', icon: 'success' })
    } catch (e) {
      console.error('[Mine] 绑定手机号失败', e)
      Taro.showToast({ title: (e as Error).message || '绑定失败', icon: 'none' })
    } finally {
      setBinding(false)
    }
  }

  const goBooking = () => {
    Taro.switchTab({ url: '/pages/booking/index' })
  }

  const goRecords = () => {
    Taro.navigateTo({ url: '/pages/campaign-records/index' })
  }

  const goPointsTxns = () => {
    Taro.navigateTo({ url: '/pages/points-txns/index' })
  }

  const goShareSettings = () => {
    const storeId = getSelectedStoreId()
    Taro.navigateTo({
      url: storeId ? `/pages/settings/index?storeId=${storeId}` : '/pages/settings/index'
    })
  }

  const goStore = () => {
    Taro.navigateTo({ url: '/pages/store-detail/index' })
  }

  const goChat = () => {
    const storeId = getSelectedStoreId()
    Taro.navigateTo({ url: `/pages/chat/index?storeId=${storeId || ''}` })
  }

  const goStaff = () => {
    Taro.navigateTo({ url: staff ? '/pages/staff-workbench/index' : '/pages/staff-login/index' })
  }

  const about = () => {
    Taro.showModal({
      title: '关于齿语',
      content: '齿语口腔智能服务平台\n在线预约 · AI 咨询 · 门店服务',
      showCancel: false,
      confirmText: '知道了'
    })
  }

  const initial = profile && profile.nickname ? profile.nickname.slice(0, 1) : '患'

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <View className={styles.avatar}>
          <Text className={styles.avatarText}>{initial}</Text>
        </View>
        <View className={styles.profile}>
          <Text className={styles.nickname}>{profile ? profile.nickname : '微信用户'}</Text>
          <Text className={styles.phone}>
            {profile && profile.phoneBound ? profile.phoneMasked : '未绑定手机号'}
          </Text>
        </View>
        <View className={styles.pointsBox} onClick={goPointsTxns}>
          <Text className={styles.pointsValue}>{points}</Text>
          <Text className={styles.pointsLabel}>积分 ›</Text>
        </View>
      </View>

      {profile && !profile.phoneBound ? (
        <View className={styles.bindCard}>
          <Text className={styles.bindTitle}>绑定手机号</Text>
          <Text className={styles.bindDesc}>预约成功后，门店需要通过手机号与您联系</Text>
          {IS_WEAPP ? (
            <Button
              className={styles.wechatButton}
              openType="getPhoneNumber"
              onGetPhoneNumber={e => bindWxPhone(e.detail.code)}
            >
              微信一键绑定
            </Button>
          ) : null}
          {IS_WEAPP ? <Text className={styles.orText}>或手动输入手机号</Text> : null}
          <View className={styles.bindRow}>
            <Input
              className={styles.bindInput}
              type="number"
              maxlength={11}
              value={phone}
              placeholder="请输入手机号"
              onInput={e => setPhone(e.detail.value)}
            />
            <View
              className={[styles.bindButton, binding && styles.bindButtonDisabled].join(' ')}
              onClick={binding ? undefined : bindPhone}
            >
              <Text className={styles.bindButtonText}>{binding ? '绑定中' : '立即绑定'}</Text>
            </View>
          </View>
        </View>
      ) : null}

      <View className={styles.menu}>
        <View className={styles.menuItem} onClick={goBooking}>
          <View className={[styles.menuIcon, styles.menuIconBooking].join(' ')} />
          <Text className={styles.menuText}>我的预约</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goRecords}>
          <View className={[styles.menuIcon, styles.menuIconBenefit].join(' ')} />
          <Text className={styles.menuText}>我的福利</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goPointsTxns}>
          <View className={[styles.menuIcon, styles.menuIconPoints].join(' ')} />
          <Text className={styles.menuText}>积分明细</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goShareSettings}>
          <View className={[styles.menuIcon, styles.menuIconShare].join(' ')} />
          <Text className={styles.menuText}>分享得积分</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goStore}>
          <View className={[styles.menuIcon, styles.menuIconStore].join(' ')} />
          <Text className={styles.menuText}>门店与医生</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goChat}>
          <View className={[styles.menuIcon, styles.menuIconChat].join(' ')} />
          <Text className={styles.menuText}>在线咨询</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={goStaff}>
          <View className={[styles.menuIcon, styles.menuIconStaff].join(' ')} />
          <Text className={styles.menuText}>门店员工入口</Text>
          <Text className={styles.menuValue}>{staff ? staff.tenantName : '未登录'}</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
        <View className={styles.menuItem} onClick={about}>
          <View className={[styles.menuIcon, styles.menuIconAbout].join(' ')} />
          <Text className={styles.menuText}>关于齿语</Text>
          <Text className={styles.menuArrow}>›</Text>
        </View>
      </View>

      <Text className={styles.version}>齿语口腔 · 患者服务小程序 v1.0</Text>
    </View>
  )
}

export default MinePage
