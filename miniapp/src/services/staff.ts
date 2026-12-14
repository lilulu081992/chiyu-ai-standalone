import Taro from '@tarojs/taro'
import { mockCancelStaffAppointment, mockStaffAppointments, mockStoreInfo } from '../data/mock'
import {
  mockStaffCalls,
  mockStaffFollowUps,
  mockStaffPatients,
  mockStaffWorkbench
} from '../data/staffPortal'
import type {
  Id,
  StaffAppointment,
  StaffCall,
  StaffFollowUp,
  StaffLoginResult,
  StaffPatient,
  StaffSession,
  StaffStore,
  StaffWorkbench
} from '../types/patient'
import { clearStaffSession, setStaffSession } from './storage'
import { IS_WEAPP } from '../utils/platform'

const BASE_URL = API_BASE_URL
const TRANSFER_KEY = 'mock_transfer_enabled'

interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

interface RawStore {
  id: Id
  name: string
  transferEnabled: number | boolean
  publicPhone: string
}

interface RawAppointment {
  id: Id
  patientName: string
  patientPhoneMasked: string
  doctorId: Id
  doctorName: string
  serviceItemId: Id | null
  serviceName: string
  appointDate: string
  appointTime: string
  status: string
  notified: number
}

async function rawRequest<T>(
  path: string,
  method: 'GET' | 'POST',
  session: StaffSession | null,
  data?: object
): Promise<T> {
  const result = await Taro.request<ApiResponse<T>>({
    url: `${BASE_URL}${path}`,
    method,
    data: data as Record<string, unknown>,
    timeout: 10000,
    header: {
      'Content-Type': 'application/json',
      ...(session ? { Authorization: `Bearer ${session.token}`, 'X-Tenant-Id': `${session.tenantId}` } : {})
    }
  })
  const body = result.data
  if (result.statusCode === 401) {
    // 账号已在其他设备登录或登录已过期，本地会话一并清掉
    clearStaffSession()
  }
  if (!body || body.code !== 0) {
    console.error('[StaffAPI] 请求失败', path, result.statusCode, body)
    throw new Error(body && body.message ? body.message : '请求失败，请稍后重试')
  }
  return body.data
}

export async function staffLogin(username: string, password: string): Promise<StaffSession> {
  if (!username || !password) {
    throw new Error('请输入账号和密码')
  }
  if (!IS_WEAPP) {
    if (password !== 'Staff@123') {
      throw new Error('用户名或密码不正确')
    }
    const session: StaffSession = {
      token: 'mock-staff-token',
      displayName: '前台小张',
      tenantId: 1001,
      tenantName: '齿语口腔（国贸店）',
      roleName: '门店员工'
    }
    setStaffSession(session)
    return session
  }

  const data = await rawRequest<StaffLoginResult>('/api/v1/auth/login', 'POST', null, {
    username,
    password
  })
  const tenant = data.tenants && data.tenants[0]
  if (!tenant) {
    throw new Error('该账号未授权任何门店，请联系管理员')
  }
  const session: StaffSession = {
    token: data.token,
    displayName: data.user.displayName || data.user.username,
    tenantId: tenant.id,
    tenantName: tenant.name,
    roleName: tenant.roleName
  }
  setStaffSession(session)
  return session
}

export async function staffLogout(session: StaffSession | null): Promise<void> {
  if (IS_WEAPP && session) {
    try {
      await rawRequest('/api/v1/auth/logout', 'POST', session)
    } catch {
      // 令牌可能已失效，服务端失败不阻塞本地退出
    }
  }
  clearStaffSession()
}

export async function staffStore(session: StaffSession): Promise<StaffStore> {
  if (!IS_WEAPP) {
    const store = mockStoreInfo(session.tenantId)
    const cached = Taro.getStorageSync(TRANSFER_KEY)
    return {
      id: session.tenantId,
      name: store ? store.name : session.tenantName,
      transferEnabled: cached === '' ? true : Boolean(cached),
      publicPhone: store ? store.publicPhone : ''
    }
  }
  const data = await rawRequest<RawStore>('/api/v1/store', 'GET', session)
  return {
    id: data.id,
    name: data.name,
    transferEnabled: data.transferEnabled === 1 || data.transferEnabled === true,
    publicPhone: data.publicPhone
  }
}

export async function staffAppointments(session: StaffSession, date: string): Promise<StaffAppointment[]> {
  if (!IS_WEAPP) {
    return mockStaffAppointments(date)
  }
  const rows = await rawRequest<RawAppointment[]>(
    `/api/v1/appointments/board?date=${date}`, 'GET', session
  )
  return rows.map(r => ({
    id: r.id,
    patientName: r.patientName,
    patientPhoneMasked: r.patientPhoneMasked,
    doctorId: r.doctorId,
    doctorName: r.doctorName,
    serviceName: r.serviceName,
    appointDate: r.appointDate,
    appointTime: r.appointTime,
    status: r.status,
    notified: r.notified
  }))
}

export async function staffCancelAppointment(session: StaffSession, id: Id): Promise<void> {
  if (!IS_WEAPP) {
    mockCancelStaffAppointment(id)
    return
  }
  await rawRequest<void>(`/api/v1/appointments/${id}/cancel`, 'POST', session)
}

export async function staffSetTransfer(session: StaffSession, enabled: boolean): Promise<void> {
  if (!IS_WEAPP) {
    Taro.setStorageSync(TRANSFER_KEY, enabled)
    return
  }
  await rawRequest<void>(
    `/api/v1/ops/transfer/${enabled ? 'enable' : 'disable'}`, 'POST', session
  )
}

/** 今日工作台：当日 KPI 与候诊队列 */
export async function staffWorkbench(session: StaffSession): Promise<StaffWorkbench> {
  if (!IS_WEAPP) {
    return mockStaffWorkbench()
  }
  const data = await rawRequest<StaffWorkbench>('/api/v1/clinic/workbench', 'GET', session)
  return {
    kpi: data.kpi,
    queue: data.queue || []
  }
}

/** 患者档案检索：keyword 为空时返回当前门店全部档案 */
export async function staffPatients(session: StaffSession, keyword = ''): Promise<StaffPatient[]> {
  const text = keyword.trim()
  if (!IS_WEAPP) {
    return mockStaffPatients(text)
  }
  const query = text ? `?keyword=${encodeURIComponent(text)}` : ''
  const rows = await rawRequest<StaffPatient[]>(
    `/api/v1/clinic/patients${query}`, 'GET', session
  )
  return (rows || []).map(r => ({
    ...r,
    chartNo: r.chartNo || '',
    name: r.name || '',
    phone: r.phone || '',
    phoneMasked: r.phoneMasked || '',
    sex: r.sex || '',
    birthday: r.birthday || '',
    idCardMasked: r.idCardMasked || '',
    address: r.address || '',
    allergyHistory: r.allergyHistory || '',
    medicationHistory: r.medicationHistory || '',
    pastHistory: r.pastHistory || '',
    tags: r.tags || '',
    patientGroup: r.patientGroup || '',
    remark: r.remark || '',
    createdAt: r.createdAt || ''
  }))
}

/** 最近通话 */
export async function staffCalls(session: StaffSession, limit = 20): Promise<StaffCall[]> {
  if (!IS_WEAPP) {
    return mockStaffCalls().slice(0, limit)
  }
  const rows = await rawRequest<StaffCall[]>(
    `/api/v1/calls/sessions?limit=${limit}`, 'GET', session
  )
  return (rows || []).map(r => ({
    ...r,
    callerMasked: r.callerMasked || '',
    intentPrimary: r.intentPrimary || '',
    fallbackLevel: r.fallbackLevel || 'L1',
    summary: r.summary || '',
    transferReason: r.transferReason || ''
  }))
}

/** 回访任务：status 为空时返回全部状态 */
export async function staffFollowUps(session: StaffSession, status?: string): Promise<StaffFollowUp[]> {
  if (!IS_WEAPP) {
    return mockStaffFollowUps(status)
  }
  const query = status ? `?status=${encodeURIComponent(status)}` : ''
  const rows = await rawRequest<StaffFollowUp[]>(
    `/api/v1/ops/followups${query}`, 'GET', session
  )
  return (rows || []).map(r => ({
    ...r,
    patientName: r.patientName || '',
    phoneMasked: r.phoneMasked || '',
    projectName: r.projectName || '',
    dueDate: r.dueDate || '',
    channel: r.channel || '',
    assignee: r.assignee || '',
    result: r.result || '',
    remark: r.remark || '',
    createdAt: r.createdAt || ''
  }))
}
