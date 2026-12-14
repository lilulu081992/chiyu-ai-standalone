import React, { useState } from 'react'
import { View, Text, Switch } from '@tarojs/components'
import Taro, { useDidShow } from '@tarojs/taro'
import {
  staffAppointments,
  staffLogout,
  staffSetTransfer,
  staffStore,
  staffWorkbench
} from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type {
  StaffAppointment,
  StaffQueueItem,
  StaffSession,
  StaffStore,
  StaffWorkbench
} from '../../types/patient'
import { isoDate, statusText } from '../../utils/format'
import styles from './index.module.scss'

/** 后端 LocalDateTime 形如 2026-12-09T09:20:00，这里只取时分 */
function clockText(value: string): string {
  if (!value) {
    return '--:--'
  }
  const clock = value.replace('T', ' ').split(' ')[1] || ''
  const parts = clock.split(':')
  return parts.length >= 2 ? `${parts[0]}:${parts[1]}` : '--:--'
}

/** 候诊状态中文 */
function visitStatusText(status: string): string {
  switch (status) {
    case 'WAITING':
      return '候诊'
    case 'IN_TREATMENT':
      return '接诊中'
    case 'DONE':
      return '已完成'
    case 'CANCELLED':
      return '已取消'
    default:
      return status || '未知'
  }
}

/** 候诊状态配色 */
function queueStatusClass(status: string): string {
  if (status === 'WAITING') {
    return styles.queueStatusWaiting
  }
  if (status === 'IN_TREATMENT') {
    return styles.queueStatusTreating
  }
  return styles.queueStatusMuted
}

const StaffWorkbenchPage: React.FC = () => {
  const [session, setSession] = useState<StaffSession | null>(null)
  const [store, setStore] = useState<StaffStore | null>(null)
  const [workbench, setWorkbench] = useState<StaffWorkbench | null>(null)
  const [appointments, setAppointments] = useState<StaffAppointment[]>([])
  const [loading, setLoading] = useState(true)
  const [switching, setSwitching] = useState(false)

  useDidShow(() => {
    load()
  })

  const load = async () => {
    const current = getStaffSession()
    if (!current) {
      Taro.redirectTo({ url: '/pages/staff-login/index' })
      return
    }
    setSession(current)
    setLoading(true)
    // 三块数据互不依赖：任一失败都不影响其余内容展示
    const [storeRes, workbenchRes, appointmentRes] = await Promise.allSettled([
      staffStore(current),
      staffWorkbench(current),
      staffAppointments(current, isoDate())
    ])

    if (storeRes.status === 'fulfilled') {
      setStore(storeRes.value)
    } else {
      console.error('[StaffWorkbench] 门店信息加载失败', storeRes.reason)
    }

    if (workbenchRes.status === 'fulfilled') {
      setWorkbench(workbenchRes.value)
    } else {
      console.error('[StaffWorkbench] 工作台数据加载失败', workbenchRes.reason)
      setWorkbench(null)
    }

    if (appointmentRes.status === 'fulfilled') {
      setAppointments(appointmentRes.value)
    } else {
      console.error('[StaffWorkbench] 预约列表加载失败', appointmentRes.reason)
      setAppointments([])
    }

    if (
      storeRes.status === 'rejected' &&
      workbenchRes.status === 'rejected' &&
      appointmentRes.status === 'rejected'
    ) {
      Taro.showToast({ title: '工作台加载失败', icon: 'none' })
    }
    setLoading(false)
  }

  const toggleTransfer = async (value: boolean) => {
    if (!session || switching) {
      return
    }
    try {
      setSwitching(true)
      await staffSetTransfer(session, value)
      setStore(prev => (prev ? { ...prev, transferEnabled: value } : prev))
      Taro.showToast({ title: value ? 'AI 接听已开启' : '电话已回到门店', icon: 'none' })
    } catch (e) {
      console.error('[StaffWorkbench] 切换呼叫转移失败', e)
      Taro.showToast({ title: (e as Error).message || '操作失败', icon: 'none' })
    } finally {
      setSwitching(false)
    }
  }

  const goAppointments = () => {
    Taro.navigateTo({ url: '/pages/staff-appointments/index' })
  }

  const goPatients = () => {
    Taro.navigateTo({ url: '/pages/staff-patients/index' })
  }

  const goCalls = () => {
    Taro.navigateTo({ url: '/pages/staff-calls/index' })
  }

  const goFollowUps = () => {
    Taro.navigateTo({ url: '/pages/staff-followups/index' })
  }

  const goPatientHome = () => {
    Taro.switchTab({ url: '/pages/home/index' })
  }

  const logout = () => {
    Taro.showModal({
      title: '退出登录',
      content: '确定退出员工工作台吗？',
      success: res => {
        if (res.confirm) {
          staffLogout(session).then(() => {
            Taro.redirectTo({ url: '/pages/staff-login/index' })
          })
        }
      }
    })
  }

  const kpi = workbench ? workbench.kpi : null
  const queue: StaffQueueItem[] = (workbench ? workbench.queue : [])
    .filter(item => item.visit.status === 'WAITING' || item.visit.status === 'IN_TREATMENT')
    .slice(0, 5)

  const upcoming = appointments
    .filter(a => a.status === 'CONFIRMED')
    .sort((a, b) => a.appointTime.localeCompare(b.appointTime))
    .slice(0, 3)

  return (
    <View className={styles.page}>
      <View className={styles.header}>
        <Text className={styles.storeName}>{session ? session.tenantName : '门店工作台'}</Text>
        <Text className={styles.userLine}>
          {session ? `${session.displayName} · ${session.roleName}` : '正在加载…'}
        </Text>
      </View>

      <View className={styles.body}>
        <View className={styles.transferCard}>
          <View className={styles.transferInfo}>
            <Text className={styles.transferTitle}>AI 接听</Text>
            <Text className={styles.transferDesc}>
              {store && store.transferEnabled
                ? '患者来电将转入 AI 客服，可随时关闭'
                : '电话当前直接打到门店，开启后由 AI 接听'}
            </Text>
          </View>
          <Switch
            checked={store ? store.transferEnabled : false}
            color="#0ea5a4"
            onChange={e => toggleTransfer(e.detail.value)}
          />
        </View>

        <View className={styles.statsRow}>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{appointments.length}</Text>
            <Text className={styles.statLabel}>今日预约</Text>
          </View>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{kpi ? kpi.waiting : '—'}</Text>
            <Text className={styles.statLabel}>候诊</Text>
          </View>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{kpi ? kpi.treating : '—'}</Text>
            <Text className={styles.statLabel}>接诊中</Text>
          </View>
        </View>

        <View className={styles.sectionHead}>
          <Text className={styles.sectionTitle}>今日候诊</Text>
          <Text className={styles.sectionExtra}>{kpi ? kpi.date : ''}</Text>
        </View>

        <View className={styles.listCard}>
          {loading ? (
            <Text className={styles.emptyText}>正在加载…</Text>
          ) : null}
          {!loading && queue.length === 0 ? (
            <Text className={styles.emptyText}>
              {workbench ? '当前没有候诊患者' : '候诊数据加载失败'}
            </Text>
          ) : null}
          {!loading && queue.map(item => (
            <View key={item.visit.id} className={styles.queueRow}>
              <Text className={styles.queueTime}>{clockText(item.visit.checkInAt)}</Text>
              <View className={styles.queueInfo}>
                <Text className={styles.queuePatient}>{item.patientName || '患者'}</Text>
                <Text className={styles.queueMeta}>
                  {item.visit.doctorName || '医生'}
                  {item.visit.room ? ` · ${item.visit.room}` : ''}
                </Text>
              </View>
              <Text className={[styles.queueStatus, queueStatusClass(item.visit.status)].join(' ')}>
                {visitStatusText(item.visit.status)}
              </Text>
            </View>
          ))}
        </View>

        <View className={styles.sectionHead}>
          <Text className={styles.sectionTitle}>今日预约</Text>
          <Text className={styles.sectionExtra} onClick={goAppointments}>查看全部</Text>
        </View>

        <View className={styles.listCard}>
          {loading ? (
            <Text className={styles.emptyText}>正在加载…</Text>
          ) : null}
          {!loading && upcoming.length === 0 ? (
            <Text className={styles.emptyText}>今天暂时没有待就诊预约</Text>
          ) : null}
          {!loading && upcoming.map(item => (
            <View key={item.id} className={styles.appointmentRow}>
              <Text className={styles.appointmentTime}>{item.appointTime}</Text>
              <View className={styles.appointmentInfo}>
                <Text className={styles.patient}>{item.patientName || '患者'}</Text>
                <Text className={styles.phone}>{item.patientPhoneMasked || '未留手机号'}</Text>
                <Text className={styles.service}>
                  {item.doctorName || '医生'}{item.serviceName ? ` · ${item.serviceName}` : ''}
                </Text>
              </View>
              <Text className={styles.status}>{statusText(item.status)}</Text>
            </View>
          ))}
        </View>

        <View className={styles.menu}>
          <View className={styles.menuItem} onClick={goPatients}>
            <Text className={styles.menuText}>患者档案</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
          <View className={styles.menuItem} onClick={goCalls}>
            <Text className={styles.menuText}>通话记录</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
          <View className={styles.menuItem} onClick={goFollowUps}>
            <Text className={styles.menuText}>回访任务</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
          <View className={styles.menuItem} onClick={goAppointments}>
            <Text className={styles.menuText}>预约管理</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
          <View className={styles.menuItem} onClick={goPatientHome}>
            <Text className={styles.menuText}>切换到患者端</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
          <View className={styles.menuItem} onClick={logout}>
            <Text className={styles.menuTextDanger}>退出登录</Text>
            <Text className={styles.menuArrow}>›</Text>
          </View>
        </View>
      </View>
    </View>
  )
}

export default StaffWorkbenchPage
