import React, { useRef, useState } from 'react'
import { View, Text, Image, ScrollView, Button } from '@tarojs/components'
import Taro, { useDidShow, useLoad, useShareAppMessage } from '@tarojs/taro'
import { api, ensureLogin } from '../../services/api'
import { getSelectedStoreId } from '../../services/storage'
import type { Id, ShareLinkView, Store } from '../../types/patient'
import { IS_WEAPP } from '../../utils/platform'
import styles from './index.module.scss'

/**
 * 分享得积分：三件套 = 转发小程序卡片 / 复制邀请短链 / 保存带推荐参数的小程序码。
 * 三条路径都携带同一个短码（scene=r=xxx 或 query r=xxx），好友首次登录时
 * 由后端给推荐人发放积分，同一好友同一门店只奖励一次。
 */
const SettingsPage: React.FC = () => {
  const storeIdRef = useRef<Id>(0)
  const linkRef = useRef<ShareLinkView | null>(null)
  const [link, setLink] = useState<ShareLinkView | null>(null)
  const [stores, setStores] = useState<Store[]>([])
  const [storeId, setStoreId] = useState<Id>(0)
  const [qrPath, setQrPath] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useLoad(options => {
    const id = (options && options.storeId) || getSelectedStoreId() || 0
    storeIdRef.current = id
    setStoreId(id)
  })

  useDidShow(() => {
    load()
  })

  const updateLink = (value: ShareLinkView | null) => {
    linkRef.current = value
    setLink(value)
  }

  /** 把后端返回的 base64 码图写成小程序本地文件：Image 与保存相册共用同一路径 */
  const writeQrFile = async (view: ShareLinkView): Promise<string> => {
    if (!IS_WEAPP || !view.qrImageBase64) {
      return ''
    }
    const filePath = `${Taro.env.USER_DATA_PATH}/share-qr-${view.code}.png`
    await new Promise<void>((resolve, reject) => {
      Taro.getFileSystemManager().writeFile({
        filePath,
        data: view.qrImageBase64,
        encoding: 'base64',
        success: () => resolve(),
        fail: err => reject(new Error(err.errMsg || '码图写入失败'))
      })
    })
    return filePath
  }

  const load = async () => {
    try {
      setLoading(true)
      setError('')
      await ensureLogin()
      const list = await api.listStores().catch(() => [] as Store[])
      setStores(list)
      const current = storeIdRef.current || getSelectedStoreId() || (list[0] ? list[0].id : 0)
      storeIdRef.current = current
      setStoreId(current)
      if (!current) {
        setError('暂无可选门店，请稍后再试')
        updateLink(null)
        setQrPath('')
        return
      }
      const view = await api.myShareLink(current)
      updateLink(view)
      setQrPath(await writeQrFile(view).catch(() => ''))
    } catch (e) {
      const message = (e as Error).message || '加载失败，请稍后重试'
      setError(message)
      console.error('[Settings] 分享信息加载失败', e)
    } finally {
      setLoading(false)
    }
  }

  const switchStore = async (id: Id) => {
    if (id === storeId) {
      return
    }
    storeIdRef.current = id
    setStoreId(id)
    try {
      setLoading(true)
      setError('')
      const view = await api.myShareLink(id)
      updateLink(view)
      setQrPath(await writeQrFile(view).catch(() => ''))
    } catch (e) {
      const message = (e as Error).message || '该门店暂不能分享'
      setError(message)
      updateLink(null)
      setQrPath('')
    } finally {
      setLoading(false)
    }
  }

  /** 转发卡片：好友点开首页后由 entryRefCode 解析 r，首次登录时透传给后端 */
  useShareAppMessage(() => {
    const current = linkRef.current
    const query = current
      ? `?r=${encodeURIComponent(current.code)}&storeId=${encodeURIComponent(String(current.storeId))}`
      : `?storeId=${encodeURIComponent(String(storeIdRef.current || 0))}`
    return {
      title: current
        ? `${current.storeName} · 到店有礼，一起领积分`
        : '齿语口腔 · 在线预约与到店福利',
      path: `/pages/home/index${query}`
    }
  })

  const copyLink = async () => {
    if (!link) {
      return
    }
    try {
      await Taro.setClipboardData({ data: link.shortUrl })
      Taro.showToast({ title: '链接已复制', icon: 'success' })
    } catch (e) {
      Taro.showToast({ title: '复制失败，请长按链接手动复制', icon: 'none' })
    }
  }

  const saveQr = async () => {
    if (!link || !link.qrImageBase64) {
      Taro.showToast({ title: link?.qrError || '小程序码暂不可用', icon: 'none' })
      return
    }
    if (!IS_WEAPP) {
      Taro.showToast({ title: '请用微信开发者工具保存到相册', icon: 'none' })
      return
    }
    try {
      setSaving(true)
      const path = qrPath || (await writeQrFile(link))
      if (!path) {
        throw new Error('码图写入失败')
      }
      await Taro.saveImageToPhotosAlbum({ filePath: path })
      Taro.showToast({ title: '已保存到相册', icon: 'success' })
    } catch (e) {
      const message = (e as Error).message || ''
      if (message.includes('auth') || message.includes('deny') || message.includes('permission')) {
        Taro.showModal({
          title: '需要相册权限',
          content: '请在设置中允许「保存到相册」后重试',
          confirmText: '去设置',
          success: res => {
            if (res.confirm) {
              Taro.openSetting()
            }
          }
        })
      } else {
        Taro.showToast({ title: message || '保存失败', icon: 'none' })
      }
    } finally {
      setSaving(false)
    }
  }

  const goPointsTxns = () => {
    Taro.navigateTo({ url: '/pages/points-txns/index' })
  }

  const qrSrc = qrPath
    || (link?.qrImageBase64
      ? `data:${link.qrMimeType || 'image/png'};base64,${link.qrImageBase64}`
      : '')

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <Text className={styles.headerTitle}>分享给好友，一起得积分</Text>
        <Text className={styles.headerDesc}>
          好友通过你的分享首次进入小程序，你可获得 {link ? link.rewardPoints : '--'} 积分
        </Text>
      </View>

      <View className={styles.body}>
        {stores.length > 1 ? (
          <View className={styles.storePicker}>
            <Text className={styles.pickerLabel}>选择门店</Text>
            <ScrollView scrollX className={styles.storeScroll}>
              {stores.map(store => (
                <View
                  key={String(store.id)}
                  className={String(store.id) === String(storeId) ? styles.storeChipActive : styles.storeChip}
                  onClick={() => switchStore(store.id)}
                >
                  <Text className={String(store.id) === String(storeId) ? styles.storeChipTextActive : styles.storeChipText}>
                    {store.name}
                  </Text>
                </View>
              ))}
            </ScrollView>
          </View>
        ) : null}

        {loading ? (
          <View className={styles.card}>
            <Text className={styles.loadingText}>正在生成专属分享信息…</Text>
          </View>
        ) : null}

        {!loading && error ? (
          <View className={styles.card}>
            <Text className={styles.errorTitle}>暂时无法生成分享信息</Text>
            <Text className={styles.errorText}>{error}</Text>
            <View className={styles.retryButton} onClick={load}>
              <Text className={styles.retryText}>重新加载</Text>
            </View>
          </View>
        ) : null}

        {!loading && !error && link ? (
          <>
            <View className={styles.card}>
              <View className={styles.cardHead}>
                <Text className={styles.cardTitle}>专属小程序码</Text>
                <Text className={styles.badge}>{link.storeName}</Text>
              </View>
              <Text className={styles.cardDesc}>
                带你的邀请标记，好友长按识别或扫码进入即可关联
              </Text>
              <View className={styles.qrBox}>
                {qrSrc ? (
                  <Image className={styles.qrImage} src={qrSrc} mode="aspectFit" />
                ) : (
                  <View className={styles.qrEmpty}>
                    <Text className={styles.qrEmptyText}>{link.qrError || '小程序码暂不可用'}</Text>
                    <Text className={styles.qrEmptyHint}>短链与转发卡片仍可正常使用</Text>
                  </View>
                )}
              </View>
              <View className={styles.qrActions}>
                <View className={styles.secondaryButton} onClick={saveQr}>
                  <Text className={styles.secondaryText}>{saving ? '保存中…' : '保存到相册'}</Text>
                </View>
                <View className={styles.secondaryButton} onClick={goPointsTxns}>
                  <Text className={styles.secondaryText}>查看积分明细</Text>
                </View>
              </View>
            </View>

            <View className={styles.card}>
              <View className={styles.cardHead}>
                <Text className={styles.cardTitle}>邀请短链</Text>
                <Text className={styles.badge}>微信内可直接打开</Text>
              </View>
              <Text className={styles.cardDesc}>
                复制链接发给好友或发到微信群，打开后展示门店小程序码
              </Text>
              <View className={styles.linkBox}>
                <Text className={styles.linkText}>{link.shortUrl}</Text>
              </View>
              <View className={styles.copyButton} onClick={copyLink}>
                <Text className={styles.copyText}>复制邀请链接</Text>
              </View>
            </View>

            <View className={styles.card}>
              <Text className={styles.cardTitle}>直接分享给微信好友</Text>
              <Text className={styles.cardDesc}>
                点下方按钮选择好友或群聊，好友打开卡片即算邀请成功
              </Text>
              <Button className={styles.shareButton} openType="share">
                <Text className={styles.shareButtonText}>分享小程序给好友</Text>
              </Button>
            </View>
          </>
        ) : null}

        <View className={styles.rules}>
          <Text className={styles.rulesTitle}>奖励规则</Text>
          <Text className={styles.ruleItem}>· 好友首次进入小程序，推荐人获得 {link ? link.rewardPoints : '--'} 积分</Text>
          <Text className={styles.ruleItem}>· 同一好友在同一门店只奖励一次，自己扫自己的码不计入</Text>
          <Text className={styles.ruleItem}>· 积分归属分享时选择的门店，收费开单时可抵扣现金</Text>
          <Text className={styles.ruleItem}>· 门店需开通营销模块，未开通时分享入口不可用</Text>
        </View>
      </View>
    </View>
  )
}

export default SettingsPage
