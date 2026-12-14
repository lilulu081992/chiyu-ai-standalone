import React, { useRef, useState } from 'react'
import { View, Text, Input, Button } from '@tarojs/components'
import Taro, { useLoad, useShareAppMessage, useShareTimeline } from '@tarojs/taro'
import { api, ensureLogin } from '../../services/api'
import { getSelectedStoreId } from '../../services/storage'
import type { CampaignClaim, CampaignView, Id, PatientProfile } from '../../types/patient'
import { IS_WEAPP } from '../../utils/platform'
import styles from './index.module.scss'

interface EntryOptions {
  campaignId: Id
  storeId: Id
  source: string
  referrer: string
}

const CampaignPage: React.FC = () => {
  const optionsRef = useRef<EntryOptions>({ campaignId: 0, storeId: 0, source: 'DIRECT', referrer: '' })
  const [campaign, setCampaign] = useState<CampaignView | null>(null)
  const [profile, setProfile] = useState<PatientProfile | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [entryLabel, setEntryLabel] = useState('活动入口')
  const [name, setName] = useState('')
  const [phone, setPhone] = useState('')
  const [consent, setConsent] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [result, setResult] = useState<CampaignClaim | null>(null)

  const load = async () => {
    try {
      setLoading(true)
      setError('')
      const patient = await ensureLogin()
      setProfile(patient)

      const opt = optionsRef.current
      let current: CampaignView
      if (opt.campaignId) {
        current = await api.campaign(opt.campaignId)
      } else {
        let storeId = opt.storeId || getSelectedStoreId()
        if (!storeId) {
          const stores = await api.listStores()
          storeId = stores[0] ? stores[0].id : 0
        }
        if (!storeId) {
          throw new Error('暂无可参与的门店')
        }
        current = await api.activeCampaign(storeId)
      }

      setCampaign(current)
      if (current.claimed && current.claim) {
        setResult(current.claim)
      } else {
        setResult(null)
        setName(prev => prev || (patient.nickname && patient.nickname !== '微信用户' ? patient.nickname : ''))
      }
    } catch (e) {
      console.error('[Campaign] 加载活动失败', e)
      setError((e as Error).message || '活动加载失败')
    } finally {
      setLoading(false)
    }
  }

  useLoad(options => {
    const source = (options.source || 'DIRECT').toUpperCase()
    optionsRef.current = {
      campaignId: options.id || 0,
      storeId: options.storeId || 0,
      source,
      referrer: options.ref || ''
    }
    setEntryLabel(
      source === 'SHARE'
        ? (options.ref ? '好友分享' : '分享有礼')
        : source === 'STORE' ? '到店专享' : '活动入口'
    )
    load()
  })

  useShareAppMessage(() => {
    const current = campaign
    return {
      title: current ? `${current.title}｜${current.rewardName}` : '齿语口腔 · 到店有礼',
      path: current
        ? `/pages/campaign/index?id=${current.id}&storeId=${current.storeId}&source=SHARE&ref=${profile ? profile.id : ''}`
        : '/pages/campaign/index'
    }
  })

  useShareTimeline(() => {
    const current = campaign
    return {
      title: current ? `${current.title}｜${current.rewardName}` : '齿语口腔 · 到店有礼',
      query: current
        ? `id=${current.id}&storeId=${current.storeId}&source=SHARE&ref=${profile ? profile.id : ''}`
        : ''
    }
  })

  const submit = async () => {
    if (!campaign || submitting) {
      return
    }
    const trimmedName = name.trim()
    if (!trimmedName) {
      Taro.showToast({ title: '请填写姓名', icon: 'none' })
      return
    }
    const cleanPhone = phone.replace(/[\s-]/g, '')
    if (!/^1[3-9]\d{9}$/.test(cleanPhone)) {
      Taro.showToast({ title: '请输入正确的手机号', icon: 'none' })
      return
    }
    if (!consent) {
      Taro.showToast({ title: '请先勾选领取须知', icon: 'none' })
      return
    }
    try {
      setSubmitting(true)
      const claim = await api.claimCampaign(campaign.id, {
        name: trimmedName,
        phone: cleanPhone,
        source: optionsRef.current.source,
        referrer: optionsRef.current.referrer
      })
      setResult(claim)
      setCampaign(prev => prev ? { ...prev, claimed: true, claim, claimedCount: prev.claimedCount + 1 } : prev)
      Taro.showToast({ title: '领取成功', icon: 'success' })
    } catch (e) {
      const message = (e as Error).message || '领取失败，请稍后重试'
      console.error('[Campaign] 领取奖励失败', e)
      Taro.showToast({ title: message, icon: 'none' })
      if (message.includes('已领取')) {
        try {
          const fresh = await api.campaign(campaign.id)
          setCampaign(fresh)
          setResult(fresh.claim)
        } catch (refreshError) {
          console.error('[Campaign] 刷新领取状态失败', refreshError)
        }
      }
    } finally {
      setSubmitting(false)
    }
  }

  const goRecords = () => {
    Taro.navigateTo({ url: '/pages/campaign-records/index' })
  }

  const goBooking = () => {
    Taro.switchTab({ url: '/pages/booking/index' })
  }

  const goStore = () => {
    if (campaign) {
      Taro.navigateTo({ url: `/pages/store-detail/index?storeId=${campaign.storeId}` })
    }
  }

  const copyAddress = () => {
    if (!campaign || !campaign.storeAddress) {
      return
    }
    Taro.setClipboardData({ data: campaign.storeAddress }).then(() => {
      Taro.showToast({ title: '地址已复制', icon: 'none' })
    })
  }

  const copyShareLink = () => {
    if (!campaign) {
      return
    }
    const path = `pages/campaign/index?id=${campaign.id}&storeId=${campaign.storeId}&source=SHARE&ref=${profile ? profile.id : ''}`
    Taro.setClipboardData({ data: path }).then(() => {
      Taro.showToast({ title: '分享路径已复制', icon: 'none' })
    })
  }

  const retry = () => {
    load()
  }

  const periodText = campaign
    ? `${(campaign.startAt || '').slice(0, 10)} 至 ${(campaign.endAt || '').slice(0, 10)}`
    : ''
  const progress = campaign && campaign.totalStock > 0
    ? Math.min(100, Math.round((campaign.claimedCount / campaign.totalStock) * 100))
    : 0

  return (
    <View className={styles.page}>
      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载活动…</Text>
        </View>
      ) : null}

      {!loading && error ? (
        <View className={styles.errorBox}>
          <Text className={styles.errorText}>{error}</Text>
          <View className={styles.retryButton} onClick={retry}>
            <Text className={styles.retryText}>重新加载</Text>
          </View>
        </View>
      ) : null}

      {!loading && campaign ? (
        <View>
          <View className={styles.hero}>
            <View className={styles.heroOrb} />
            <View className={styles.entryBadge}>
              <Text className={styles.entryBadgeText}>{entryLabel}</Text>
            </View>
            <Text className={styles.heroTitle}>{campaign.title}</Text>
            <Text className={styles.heroSubtitle}>{campaign.subtitle}</Text>
            <View className={styles.rewardBox}>
              <Text className={styles.rewardValue}>{campaign.rewardValue}</Text>
              <Text className={styles.rewardUnit}>{campaign.rewardUnit}</Text>
              <Text className={styles.rewardName}>{campaign.rewardName}</Text>
            </View>
          </View>

          <View className={styles.body}>
            <View className={styles.card}>
              <Text className={styles.cardTitle}>活动说明</Text>
              <Text className={styles.desc}>{campaign.description}</Text>
              <View className={styles.ruleRow}>
                <Text className={styles.ruleLabel}>使用门槛</Text>
                <Text className={styles.ruleValue}>{campaign.rewardThreshold}</Text>
              </View>
              <View className={styles.ruleRow}>
                <Text className={styles.ruleLabel}>活动时间</Text>
                <Text className={styles.ruleValue}>{periodText}</Text>
              </View>
              <View className={styles.progressHead}>
                <Text className={styles.progressText}>已有 {campaign.claimedCount} 人领取</Text>
                <Text className={styles.progressText}>{progress}%</Text>
              </View>
              <View className={styles.progressTrack}>
                <View className={styles.progressBar} style={{ width: `${progress}%` }} />
              </View>
            </View>

            {result ? (
              <View className={styles.successCard}>
                <View className={styles.successTop}>
                  <View className={styles.successIcon}>
                    <Text className={styles.successIconText}>✓</Text>
                  </View>
                  <View className={styles.successInfo}>
                    <Text className={styles.successTitle}>领取成功</Text>
                    <Text className={styles.successDesc}>奖励已放入「我的福利」，到店出示即可核销</Text>
                  </View>
                </View>
                <View className={styles.codeBox}>
                  <Text className={styles.codeLabel}>权益码</Text>
                  <Text className={styles.codeValue}>{result.rewardCode}</Text>
                </View>
                <View className={styles.rewardSummary}>
                  <Text className={styles.rewardSummaryName}>{result.rewardName}</Text>
                  <Text className={styles.rewardSummaryValue}>
                    {result.rewardUnit === '积分' ? `+${result.rewardValue} 积分` : `¥${result.rewardValue}`}
                  </Text>
                </View>
                <View className={styles.actionRow}>
                  <View className={styles.actionButton} onClick={goBooking}>
                    <Text className={styles.actionButtonText}>预约到店</Text>
                  </View>
                  <View className={`${styles.actionButton} ${styles.actionButtonPrimary}`} onClick={goRecords}>
                    <Text className={styles.actionButtonTextPrimary}>查看我的福利</Text>
                  </View>
                </View>
              </View>
            ) : (
              <View className={styles.formCard}>
                <Text className={styles.formTitle}>填写资料，立即领取</Text>
                <View className={styles.field}>
                  <Text className={styles.label}>姓名</Text>
                  <Input
                    className={styles.input}
                    value={name}
                    maxlength={20}
                    placeholder="请输入您的姓名"
                    onInput={e => setName(e.detail.value)}
                  />
                </View>
                <View className={styles.field}>
                  <Text className={styles.label}>手机号</Text>
                  <Input
                    className={styles.input}
                    type="number"
                    maxlength={11}
                    value={phone}
                    placeholder="用于到店核销，请填写 11 位手机号"
                    onInput={e => setPhone(e.detail.value)}
                  />
                </View>
                {profile && profile.phoneBound ? (
                  <Text className={styles.phoneHint}>已绑定 {profile.phoneMasked}，填写其他号码也可领取</Text>
                ) : null}
                <View className={styles.consentRow} onClick={() => setConsent(prev => !prev)}>
                  <View className={`${styles.checkbox} ${consent ? styles.checkboxChecked : ''}`}>
                    {consent ? <Text className={styles.checkmark}>✓</Text> : null}
                  </View>
                  <Text className={styles.consentText}>
                    同意门店使用本次登记信息，用于奖励核销与到店服务
                  </Text>
                </View>
                <Button
                  className={`${styles.submitButton} ${!consent || submitting ? styles.submitButtonDisabled : ''}`}
                  disabled={!consent || submitting}
                  onClick={submit}
                >
                  {submitting ? '领取中…' : '立即领取'}
                </Button>
                <Text className={styles.formNote}>同一活动每位用户限领一次</Text>
              </View>
            )}

            <View className={styles.storeCard}>
              <Text className={styles.cardTitle}>到店信息</Text>
              <View className={styles.storeRow}>
                <Text className={styles.storeLabel}>门店</Text>
                <Text className={styles.storeValue}>{campaign.storeName}</Text>
              </View>
              <View className={styles.storeRow} onClick={copyAddress}>
                <Text className={styles.storeLabel}>地址</Text>
                <Text className={styles.storeValue}>{campaign.storeAddress}</Text>
              </View>
              <View className={styles.storeRow}>
                <Text className={styles.storeLabel}>电话</Text>
                <Text className={styles.storeValue}>{campaign.storePhone}</Text>
              </View>
              <View className={styles.storeActions}>
                <View className={styles.storeButton} onClick={copyAddress}>
                  <Text className={styles.storeButtonText}>复制地址</Text>
                </View>
                <View className={styles.storeButton} onClick={goStore}>
                  <Text className={styles.storeButtonText}>查看门店</Text>
                </View>
              </View>
            </View>

            <View className={styles.actions}>
              {IS_WEAPP ? (
                <Button className={styles.shareButton} openType="share">
                  分享给好友
                </Button>
              ) : (
                <View className={styles.shareButton} onClick={copyShareLink}>
                  <Text className={styles.shareText}>复制分享链接</Text>
                </View>
              )}
              <View className={styles.recordsLink} onClick={goRecords}>
                <Text className={styles.recordsText}>我的福利 ›</Text>
              </View>
            </View>
            <Text className={styles.footerNote}>奖励由门店发放，如未到账请联系门店前台</Text>
          </View>
        </View>
      ) : null}
    </View>
  )
}

export default CampaignPage
