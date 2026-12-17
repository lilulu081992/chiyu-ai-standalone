/** 患者端数据模型，与后端 PatientViews / PatientRequests 一一对应 */

/**
 * 主键类型：后端雪花 ID 为 19 位，超出 JS 安全整数范围（2^53-1），
 * 序列化时按字符串下发；自增主键仍是数字。因此一律用 Id，禁止 Number() 转换。
 */
export type Id = string | number

export interface Store {
  id: Id
  name: string
  address: string
  businessHours: string
  parking: string
  publicPhone: string
}

export interface Service {
  id: Id
  name: string
  category: string
  priceMin: number | null
  priceMax: number | null
  priceUnit: string | null
}

export interface Doctor {
  id: Id
  name: string
  title: string
  specialty: string
  scheduleDays: string
  scheduleSlots: string
}

export interface StoreOverview {
  store: Store
  services: Service[]
  doctors: Doctor[]
}

export interface PatientProfile {
  id: Id
  nickname: string
  avatarUrl: string
  phoneMasked: string
  phoneBound: boolean
  /** 全门店积分合计，登录与 /me 返回；「我的」页账号旁直接展示 */
  totalPoints?: number
}

export interface LoginResult {
  token: string
  expiresIn: number
  patient: PatientProfile
}

export interface AppointmentView {
  id: Id
  storeId: Id
  storeName: string
  doctorName: string
  serviceName: string
  date: string
  time: string
  status: string
  createdAt?: string
}

export interface BookPayload {
  storeId: Id
  doctorId: Id
  serviceItemId?: Id
  date: string
  time: string
  patientName: string
}

export type CampaignRewardType = 'POINTS' | 'COUPON'

/** 营销活动领取记录 */
export interface CampaignClaim {
  id: Id
  campaignId: Id
  campaignTitle: string
  storeName: string
  rewardType: CampaignRewardType
  rewardName: string
  rewardValue: number
  rewardUnit: string
  rewardCode: string
  status: string
  source: string
  createdAt: string
}

/** 门店积分余额：积分按门店隔离，兑换比例由门店自定义 */
export interface StorePoints {
  storeId: Id
  storeName: string
  balance: number
  pointsPerYuan: number
}

/**
 * 我的分享短链 / 小程序码。
 * 一条短链 = 一位推荐人 + 一家门店；code 同时用于 /s/{code} 短链与小程序码 scene=r={code}。
 */
export interface ShareLinkView {
  code: string
  storeId: Id
  storeName: string
  shortUrl: string
  scene: string
  qrMimeType: string
  qrImageBase64: string
  /** 未配置小程序凭证或小程序未发布时，码图为空，但短链仍可用 */
  qrError: string
  rewardPoints: number
}

/**
 * 积分变动明细。direction 只分 IN / OUT 两类，
 * signedAmount 已带符号，小程序直接按增减展示即可。
 */
export interface PointsTxnView {
  id: Id
  storeId: Id
  storeName: string
  type: string
  typeLabel: string
  direction: 'IN' | 'OUT'
  amount: number
  signedAmount: number
  balanceAfter: number
  remark: string
  createdAt: string
}

/** 营销活动详情，claimed 为当前患者是否已领取 */
export interface CampaignView {
  id: Id
  storeId: Id
  storeName: string
  storeAddress: string
  storePhone: string
  title: string
  subtitle: string
  description: string
  rewardType: CampaignRewardType
  rewardName: string
  rewardValue: number
  rewardUnit: string
  rewardThreshold: string
  startAt: string
  endAt: string
  totalStock: number
  claimedCount: number
  claimed: boolean
  claim: CampaignClaim | null
}

export interface CampaignClaimPayload {
  name: string
  phone: string
  source: string
  referrer?: string
}

export interface TurnResult {
  sessionId: Id
  reply: string
  intent: string
  state: string
  slots: Record<string, string>
  appointmentId: Id | null
  needTransfer: boolean
  source: string
}

export interface StaffTenant {
  id: Id
  name: string
  roleCode: string
  roleName: string
}

export interface StaffLoginResult {
  token: string
  expiresIn: number
  user: {
    id: Id
    username: string
    displayName: string
    phone: string
    userType: string
  }
  tenants: StaffTenant[]
}

export interface StaffAppointment {
  id: Id
  patientName: string
  patientPhoneMasked: string
  doctorId: Id
  doctorName: string
  serviceName: string
  appointDate: string
  appointTime: string
  status: string
  notified: number
}

export interface StaffSession {
  token: string
  displayName: string
  tenantId: Id
  tenantName: string
  roleName: string
}

export interface StaffStore {
  id: Id
  name: string
  transferEnabled: boolean
  publicPhone: string
}

/** 员工端：今日工作台 KPI */
export interface StaffWorkbenchKpi {
  date: string
  visits: number
  waiting: number
  called?: number
  treating: number
  done: number
  todayAppointments?: number
  notArrived?: number
  newPatients: number
  records: number
  income: number
  unpaidBills: number
  outstanding: number
}

/** 员工端：候诊队列项，后台已把患者姓名与病历号带出 */
export interface StaffQueueItem {
  visit: {
    id: Id
    clinicPatientId: Id
    appointmentId?: Id | null
    visitDate: string
    doctorId?: Id | null
    doctorName: string
    room: string
    status: string
    checkInAt: string
    startAt?: string | null
    endAt?: string | null
    remark?: string | null
  }
  patientName: string
  chartNo: string | null
}

/** 员工端：今日工作台聚合数据 */
export interface StaffWorkbench {
  kpi: StaffWorkbenchKpi
  queue: StaffQueueItem[]
}

/** 员工端：门诊患者档案（只读展示，手机号与证件号均为脱敏字段） */
export interface StaffPatient {
  id: Id
  chartNo: string
  name: string
  phone: string
  phoneMasked: string
  sex: string
  birthday: string
  idCardMasked: string
  address: string
  allergyHistory: string
  medicationHistory: string
  pastHistory: string
  tags: string
  patientGroup: string
  remark: string
  createdAt: string
}

/** 员工端：通话记录（AI 接听 / 回拨） */
export interface StaffCall {
  id: Id
  callerMasked: string
  /** 1 呼入 / 2 回拨 */
  direction: number
  status: string
  startTime: string
  endTime: string | null
  durationSec: number | null
  intentPrimary: string
  appointmentId: Id | null
  transferReason: string
  /** L1 正常 / L2 固定话术 / L3 回退原号 */
  fallbackLevel: string
  summary: string
}

/** 员工端：回访任务 */
export interface StaffFollowUp {
  id: Id
  patientName: string
  phoneMasked: string
  projectName: string
  dueDate: string
  /** POSTOP / RECALL / PROJECT */
  type: string
  /** PHONE / AI_CALL / WECHAT */
  channel: string
  assignee: string
  /** PENDING / DONE / CANCELLED */
  status: string
  result: string
  remark: string
  createdAt: string
}
