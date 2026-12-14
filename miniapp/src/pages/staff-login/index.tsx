import React, { useState } from 'react'
import { View, Text, Input } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import { staffLogin } from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type { StaffSession } from '../../types/patient'
import styles from './index.module.scss'

const StaffLoginPage: React.FC = () => {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [existing, setExisting] = useState<StaffSession | null>(null)

  useDidShow(() => {
    setExisting(getStaffSession())
  })

  const submit = async () => {
    if (!username.trim() || !password) {
      Taro.showToast({ title: '请输入账号和密码', icon: 'none' })
      return
    }
    try {
      setLoading(true)
      const session = await staffLogin(username.trim(), password)
      console.log('[StaffLogin] 登录成功', session.tenantName)
      Taro.redirectTo({ url: '/pages/staff-workbench/index' })
    } catch (e) {
      console.error('[StaffLogin] 登录失败', e)
      Taro.showToast({ title: (e as Error).message || '登录失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const enter = () => {
    Taro.redirectTo({ url: '/pages/staff-workbench/index' })
  }

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <View className={styles.logo}>
          <Text className={styles.logoText}>员</Text>
        </View>
        <Text className={styles.title}>门店员工登录</Text>
        <Text className={styles.subtitle}>查看今日预约、取消预约、控制 AI 接听</Text>
      </View>

      {existing ? (
        <View className={styles.card}>
          <Text className={styles.existingLabel}>当前已登录</Text>
          <Text className={styles.existingName}>{existing.displayName}</Text>
          <Text className={styles.existingStore}>{existing.tenantName} · {existing.roleName}</Text>
          <View className={styles.button} onClick={enter}>
            <Text className={styles.buttonText}>进入工作台</Text>
          </View>
        </View>
      ) : (
        <View className={styles.card}>
          <View className={styles.field}>
            <Text className={styles.label}>账号</Text>
            <Input
              className={styles.input}
              value={username}
              placeholder="请输入员工账号"
              onInput={e => setUsername(e.detail.value)}
            />
          </View>
          <View className={styles.field}>
            <Text className={styles.label}>密码</Text>
            <Input
              className={styles.input}
              password
              value={password}
              placeholder="请输入密码"
              onInput={e => setPassword(e.detail.value)}
            />
          </View>
          <View
            className={[styles.button, loading && styles.buttonDisabled].join(' ')}
            onClick={loading ? undefined : submit}
          >
            <Text className={styles.buttonText}>{loading ? '登录中…' : '登录'}</Text>
          </View>
          <Text className={styles.hint}>演示账号：staff01 / Staff@123</Text>
        </View>
      )}

      <Text className={styles.footer}>员工入口仅限门店授权账号使用</Text>
    </View>
  )
}

export default StaffLoginPage
