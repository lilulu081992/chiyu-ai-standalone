import React, { useRef, useState } from 'react'
import { View, Text, ScrollView, Input } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import { api, ensureLogin } from '../../services/api'
import { getAiNoticeAck, getSelectedStoreId, setAiNoticeAck, setSelectedStoreId } from '../../services/storage'
import type { Id } from '../../types/patient'
import styles from './index.module.scss'

interface Message {
  id: number
  role: 'bot' | 'user'
  text: string
}

const QUICK_PROMPTS = ['种植牙多少钱', '你们在哪里', '我想预约洗牙', '转人工']

// 深度合成合规：首次进入须明确告知回复由 AI 生成
const AI_NOTICE_CONTENT =
  '本页回复由人工智能（AI）自动生成，仅供参考，不能替代医生面诊与诊断。如需确诊或治疗，请预约到店或拨打门店电话。'

const ChatPage: React.FC = () => {
  const seqRef = useRef(0)
  const [storeId, setStoreId] = useState<Id>(0)
  const [sessionId, setSessionId] = useState<Id>(0)
  const [messages, setMessages] = useState<Message[]>([])
  const [input, setInput] = useState('')
  const [sending, setSending] = useState(false)
  const [needTransfer, setNeedTransfer] = useState(false)
  const [bookedId, setBookedId] = useState<Id | null>(null)

  const showAiNotice = async () => {
    if (getAiNoticeAck()) {
      return
    }
    const res = await Taro.showModal({
      title: 'AI 生成内容说明',
      content: AI_NOTICE_CONTENT,
      showCancel: false,
      confirmText: '我知道了'
    })
    if (res.confirm) {
      setAiNoticeAck()
    }
  }

  useLoad(options => {
    const sid: Id = options.storeId || getSelectedStoreId()
    setStoreId(sid)
    showAiNotice()
    open(sid)
  })

  const push = (role: 'bot' | 'user', text: string) => {
    seqRef.current += 1
    const message: Message = { id: seqRef.current, role, text }
    setMessages(prev => [...prev, message])
  }

  const open = async (sid: Id) => {
    let target = sid
    if (!target) {
      try {
        const stores = await api.listStores()
        target = stores[0] ? stores[0].id : 0
        if (target) {
          setStoreId(target)
          setSelectedStoreId(target)
        }
      } catch (e) {
        console.warn('[Chat] 读取门店失败', e)
      }
    }
    if (!target) {
      Taro.showToast({ title: '请先选择门店', icon: 'none' })
      return
    }
    try {
      await ensureLogin()
      const result = await api.chatOpen(target)
      setSessionId(result.sessionId)
      push('bot', result.reply)
    } catch (e) {
      console.error('[Chat] 开启会话失败', e)
      Taro.showToast({ title: (e as Error).message || '咨询暂不可用', icon: 'none' })
    }
  }

  const sendText = async (raw?: string) => {
    const text = (raw === undefined ? input : raw).trim()
    if (!text || sending || !sessionId) {
      return
    }
    setInput('')
    push('user', text)
    setSending(true)
    try {
      const reply = await api.chatTurn(sessionId, storeId, text)
      push('bot', reply.reply)
      if (reply.needTransfer) {
        setNeedTransfer(true)
      }
      if (reply.appointmentId) {
        setBookedId(reply.appointmentId)
      }
    } catch (e) {
      console.error('[Chat] 发送失败', e)
      push('bot', '网络有点问题，请稍后再试，或直接拨打门店电话。')
    } finally {
      setSending(false)
    }
  }

  return (
    <View className={styles.page}>
      <View className={styles.aiNotice}>
        <Text className={styles.aiNoticeText}>本页内容由人工智能（AI）生成，仅供参考，不作为医疗诊断依据</Text>
      </View>

      {needTransfer ? (
        <View className={styles.transferBar}>
          <Text className={styles.transferText}>已为您发起转人工，请留意门店来电</Text>
        </View>
      ) : null}

      <ScrollView scrollY className={styles.messages} scrollIntoView="chat-bottom">
        <View className={styles.spacer} />
        {messages.map(message => (
          <View
            key={message.id}
            className={[styles.msgRow, message.role === 'user' && styles.msgRowUser].join(' ')}
          >
            {message.role === 'bot' ? (
              <View className={styles.botAvatar}>
                <Text className={styles.botAvatarText}>齿</Text>
              </View>
            ) : null}
            <View className={[styles.msgBody, message.role === 'user' && styles.msgBodyUser].join(' ')}>
              <View className={[styles.bubble, message.role === 'user' ? styles.bubbleUser : styles.bubbleBot].join(' ')}>
                <Text className={[styles.bubbleText, message.role === 'user' && styles.bubbleTextUser].join(' ')}>
                  {message.text}
                </Text>
              </View>
              {message.role === 'bot' ? <Text className={styles.aiTag}>AI 生成</Text> : null}
            </View>
          </View>
        ))}

        {messages.length <= 1 ? (
          <View className={styles.quickWrap}>
            {QUICK_PROMPTS.map(prompt => (
              <View key={prompt} className={styles.quickChip} onClick={() => sendText(prompt)}>
                <Text className={styles.quickText}>{prompt}</Text>
              </View>
            ))}
          </View>
        ) : null}
        {bookedId ? (
          <View
            className={styles.bookingCard}
            onClick={() => Taro.switchTab({ url: '/pages/booking/index' })}
          >
            <View className={styles.bookingIcon}>
              <Text className={styles.bookingIconText}>约</Text>
            </View>
            <View className={styles.bookingInfo}>
              <Text className={styles.bookingTitle}>预约已生成</Text>
              <Text className={styles.bookingDesc}>点击查看我的预约</Text>
            </View>
            <Text className={styles.bookingArrow}>›</Text>
          </View>
        ) : null}
        <View id="chat-bottom" className={styles.anchor} />
      </ScrollView>

      <View className={styles.inputBar}>
        <Input
          className={styles.input}
          value={input}
          placeholder="向 AI 助手提问…"
          confirmType="send"
          onInput={e => setInput(e.detail.value)}
          onConfirm={() => sendText()}
        />
        <View
          className={[styles.sendButton, (!input.trim() || sending) && styles.sendDisabled].join(' ')}
          onClick={() => sendText()}
        >
          <Text className={styles.sendText}>{sending ? '…' : '发送'}</Text>
        </View>
      </View>
    </View>
  )
}

export default ChatPage
