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
import { isoDate } from '../../utils/format'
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

/** 候诊状态中文（与后台 /clinic/workbench 状态机一致） */
function visitStatusText(status: string): string {
  switch (status) {
    case 'WAITING':
      return '候诊'
    case 'CALLED':
      return '叫号中'
    case 'SKIPPED':
      return '已过号'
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
  if (status === 'CALLED' || status === 'SKIPPED') {
    return styles.queueStatusCalled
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
  // R6-P1-11：与 /clinic/workbench 的 kpi 同口径——候诊包含排队/叫号中/过号/接诊中，
  // 不再把 CALLED 过滤掉导致「KPI 有候诊、列表却没有患者」。
  const queue: StaffQueueItem[] = (workbench ? workbench.queue : [])
    .filter(item => ['WAITING', 'CALLED', 'SKIPPED', 'IN_TREATMENT'].includes(item.visit.status))
    .sort((a, b) => {
      const rank: Record<string, number> = { CALLED: 0, WAITING: 1, SKIPPED: 2, IN_TREATMENT: 3 }
      const d = (rank[a.visit.status] ?? 9) - (rank[b.visit.status] ?? 9)
      return d !== 0 ? d : String(a.visit.checkInAt || '').localeCompare(String(b.visit.checkInAt || ''))
    })
    .slice(0, 8)

  // 今日预约 = 当天非取消的预约，按「已预约 / 已到店 / 叫号中 / 已完成」分组展示；
  // 已到店(ARRIVED) 此前被过滤掉，导致真实接口有数据页面却说「今天暂时没有待就诊预约」。
  const todayAppointments = appointments
    .filter(a => a.status !== 'CANCELLED' && a.status !== 'RESCHEDULED')
    .sort((a, b) => String(a.appointTime || '').localeCompare(String(b.appointTime || '')))
  const visitStatusOfAppointment = (a: StaffAppointment): string => {
    const hit = (workbench ? workbench.queue : []).find(
      q => q.visit.appointmentId && String(q.visit.appointmentId) === String(a.id)
    )
    return hit ? hit.visit.status : ''
  }
  const appointmentGroupText = (a: StaffAppointment): string => {
    const vs = visitStatusOfAppointment(a)
    if (vs === 'CALLED' || vs === 'SKIPPED') {
      return '叫号中'
    }
    if (vs === 'IN_TREATMENT' || a.status === 'COMPLETED' || vs === 'DONE') {
      return '已完成'
    }
    if (a.status === 'ARRIVED' || vs) {
      return '已到店'
    }
    return '已预约'
  }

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
            <Text className={styles.statValue}>{todayAppointments.length}</Text>
            <Text className={styles.statLabel}>今日预约</Text>
          </View>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{kpi ? kpi.waiting + (kpi.called || 0) : '—'}</Text>
            <Text className={styles.statLabel}>候诊/叫号</Text>
          </View>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{kpi ? kpi.treating : '—'}</Text>
            <Text className={styles.statLabel}>接诊中</Text>
          </View>
          <View className={styles.statCard}>
            <Text className={styles.statValue}>{kpi ? kpi.done : '—'}</Text>
            <Text className={styles.statLabel}>已完成</Text>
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
          {!loading && todayAppointments.length === 0 ? (
            <Text className={styles.emptyText}>今天暂时没有预约</Text>
          ) : null}
          {!loading && todayAppointments.slice(0, 20).map(item => (
            <View key={item.id} className={styles.appointmentRow}>
              <Text className={styles.appointmentTime}>{item.appointTime}</Text>
              <View className={styles.appointmentInfo}>
                <Text className={styles.patient}>{item.patientName || '患者'}</Text>
                <Text className={styles.phone}>{item.patientPhoneMasked || '未留手机号'}</Text>
                <Text className={styles.service}>
                  {item.doctorName || '医生'}{item.serviceName ? ` · ${item.serviceName}` : ''}
                </Text>
              </View>
              <Text className={styles.status}>{appointmentGroupText(item)}</Text>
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
