import Taro from '@tarojs/taro'
import type {
  AppointmentView,
  Id,
  BookPayload,
  Doctor,
  LoginResult,
  PatientProfile,
  Service,
  StaffAppointment,
  Store,
  StoreOverview,
  TurnResult
} from '../types/patient'
import { sameId } from '../utils/id'

/**
 * H5 预览与无后端环境下的本地模拟实现。
 * 小程序（weapp）下不会走到这里，全部请求真实后端。
 * 数据落在本地缓存中，保证跨页面操作（登录 → 预约 → 我的预约）状态连贯。
 */

const STATE_KEY = 'mock_patient_state_v2'

const STORES: Store[] = [
  {
    id: 1001,
    name: '齿语口腔（国贸店）',
    address: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
    businessHours: '每天 09:00–18:00，节假日 10:00–16:00',
    parking: '楼下地库 B2，就诊可领 2 小时免费停车券',
    publicPhone: '010-88880001'
  },
  {
    id: 1002,
    name: '齿语口腔（望京店）',
    address: '望京街 10 号院 3 号楼 1 层，地铁 14 号线望京站 A 口',
    businessHours: '每天 09:30–19:00，周日休息',
    parking: '商场地下停车场，消费满 200 免 3 小时',
    publicPhone: '010-88880002'
  },
  {
    id: 1003,
    name: '康乐齿科（三里屯店）',
    address: '三里屯路 19 号院 5 号楼底商',
    businessHours: '每天 09:00–17:30',
    parking: '路边停车位，工作日较紧张',
    publicPhone: '010-88880003'
  }
]

const SERVICES: Record<number, Service[]> = {
  1001: [
    { id: 2001, name: '韩国进口种植牙', category: '种植', priceMin: 6800, priceMax: 9800, priceUnit: '颗' },
    { id: 2002, name: '瑞典诺贝尔种植牙', category: '种植', priceMin: 12800, priceMax: 16800, priceUnit: '颗' },
    { id: 2003, name: '隐形正畸初诊', category: '正畸', priceMin: 1200, priceMax: 1500, priceUnit: '次' },
    { id: 2004, name: '超声波洁牙', category: '牙周', priceMin: 298, priceMax: 398, priceUnit: '次' },
    { id: 2005, name: '儿童涂氟', category: '儿童', priceMin: 180, priceMax: 260, priceUnit: '次' },
    { id: 2006, name: '全瓷冠修复', category: '修复', priceMin: 2600, priceMax: 4200, priceUnit: '颗' },
    { id: 2007, name: '根管治疗', category: '牙周', priceMin: 1200, priceMax: 2200, priceUnit: '颗' },
    { id: 2008, name: '智齿拔除', category: '外科', priceMin: 800, priceMax: 1500, priceUnit: '颗' },
    { id: 2009, name: '牙齿美白', category: '美容', priceMin: 1980, priceMax: 2980, priceUnit: '次' },
    { id: 2010, name: '儿童窝沟封闭', category: '儿童', priceMin: 150, priceMax: 220, priceUnit: '颗' }
  ],
  1002: [
    { id: 2101, name: '韩国进口种植牙', category: '种植', priceMin: 7200, priceMax: 10200, priceUnit: '颗' },
    { id: 2102, name: '超声波洁牙', category: '牙周', priceMin: 318, priceMax: 428, priceUnit: '次' },
    { id: 2103, name: '全瓷冠修复', category: '修复', priceMin: 2800, priceMax: 4500, priceUnit: '颗' },
    { id: 2104, name: '儿童涂氟', category: '儿童', priceMin: 200, priceMax: 280, priceUnit: '次' }
  ],
  1003: [
    { id: 2201, name: '韩国进口种植牙', category: '种植', priceMin: 6500, priceMax: 9000, priceUnit: '颗' },
    { id: 2202, name: '超声波洁牙', category: '牙周', priceMin: 268, priceMax: 368, priceUnit: '次' },
    { id: 2203, name: '智齿拔除', category: '外科', priceMin: 700, priceMax: 1300, priceUnit: '颗' }
  ]
}

const DOCTORS: Record<number, Doctor[]> = {
  1001: [
    { id: 3001, name: '李主任', title: '主任医师', specialty: '种植修复', scheduleDays: '1,2,3,4,5', scheduleSlots: '09:00,10:00,11:00,14:00,15:00,16:00' },
    { id: 3002, name: '陈医生', title: '主治医师', specialty: '牙周治疗', scheduleDays: '1,3,5,6', scheduleSlots: '09:00,10:00,14:00,15:00,16:00' },
    { id: 3003, name: '周医生', title: '副主任医师', specialty: '隐形正畸', scheduleDays: '2,4,6', scheduleSlots: '10:00,11:00,14:00,15:00' },
    { id: 3004, name: '吴医生', title: '主治医师', specialty: '儿童口腔', scheduleDays: '1,2,3,4,5,6', scheduleSlots: '09:00,10:00,11:00,14:00,15:00' }
  ],
  1002: [
    { id: 3101, name: '赵医生', title: '主治医师', specialty: '综合治疗', scheduleDays: '1,2,3,4,5,6', scheduleSlots: '09:30,10:30,14:00,15:00,16:00' },
    { id: 3102, name: '孙医生', title: '副主任医师', specialty: '种植修复', scheduleDays: '1,3,5', scheduleSlots: '09:30,10:30,14:00,15:00' }
  ],
  1003: [
    { id: 3201, name: '钱医生', title: '主治医师', specialty: '综合治疗', scheduleDays: '1,2,3,4,5', scheduleSlots: '09:00,10:00,14:00,15:00,16:00' }
  ]
}

interface MockState {
  profile: PatientProfile | null
  appointments: AppointmentView[]
  seq: number
}

function iso(offset: number): string {
  const d = new Date()
  d.setDate(d.getDate() + offset)
  const m = `${d.getMonth() + 1}`.padStart(2, '0')
  const day = `${d.getDate()}`.padStart(2, '0')
  return `${d.getFullYear()}-${m}-${day}`
}

function seed(): MockState {
  return {
    profile: null,
    seq: 1200,
    appointments: [
      {
        id: 1001,
        storeId: 1001,
        storeName: '齿语口腔（国贸店）',
        doctorName: '李主任',
        serviceName: '超声波洁牙',
        date: iso(0),
        time: '10:00',
        status: 'CONFIRMED',
        createdAt: new Date().toISOString()
      },
      {
        id: 1002,
        storeId: 1001,
        storeName: '齿语口腔（国贸店）',
        doctorName: '陈医生',
        serviceName: '根管治疗',
        date: iso(2),
        time: '15:00',
        status: 'CONFIRMED',
        createdAt: new Date().toISOString()
      }
    ]
  }
}

function load(): MockState {
  const raw = Taro.getStorageSync(STATE_KEY)
  if (raw && typeof raw === 'object' && Array.isArray(raw.appointments)) {
    return raw as MockState
  }
  const initial = seed()
  Taro.setStorageSync(STATE_KEY, initial)
  return initial
}

function save(state: MockState): void {
  Taro.setStorageSync(STATE_KEY, state)
}

function delay<T>(value: T): Promise<T> {
  return new Promise(resolve => {
    setTimeout(() => resolve(value), 180)
  })
}

function findStore(storeId: Id): Store | undefined {
  return STORES.find(s => sameId(s.id, storeId))
}

function findDoctor(storeId: Id, doctorId: Id): Doctor | undefined {
  // mock 内 ID 都是小整数，索引回退到数字是安全的
  return (DOCTORS[Number(storeId)] || []).find(d => sameId(d.id, doctorId))
}

function findService(storeId: Id, serviceId?: Id): Service | undefined {
  if (!serviceId) {
    return undefined
  }
  return (SERVICES[Number(storeId)] || []).find(s => sameId(s.id, serviceId))
}

function slotList(storeId: Id, doctorId: Id, date: string, state: MockState): string[] {
  const doctor = findDoctor(storeId, doctorId)
  if (!doctor) {
    return []
  }
  const isoWeekday = new Date(`${date}T00:00:00`).getDay() || 7
  const days = doctor.scheduleDays.split(',').map(Number)
  if (days.length && !days.includes(isoWeekday)) {
    return []
  }
  const taken = state.appointments
    .filter(a => a.date === date && a.doctorName === doctor.name && a.status === 'CONFIRMED')
    .map(a => a.time)
  return doctor.scheduleSlots
    .split(',')
    .map(s => s.trim())
    .filter(s => s && !taken.includes(s))
}

export const mock = {
  async login(payload: { code: string; nickname?: string; avatarUrl?: string }): Promise<LoginResult> {
    const state = load()
    if (!state.profile) {
      state.profile = {
        id: 1,
        nickname: payload.nickname || '微信用户',
        avatarUrl: payload.avatarUrl || '',
        phoneMasked: '',
        phoneBound: false
      }
      save(state)
    }
    return delay({ token: 'mock-patient-token', expiresIn: 28800, patient: state.profile })
  },

  async me(): Promise<PatientProfile> {
    const state = load()
    if (!state.profile) {
      throw new Error('请先登录')
    }
    return delay(state.profile)
  },

  async bindPhone(payload: { code?: string; phone?: string }): Promise<PatientProfile> {
    const state = load()
    if (!state.profile) {
      throw new Error('请先登录')
    }
    const phone = (payload.phone || '13800138000').replace(/[\s-]/g, '')
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      throw new Error('手机号格式不正确')
    }
    state.profile.phoneMasked = `${phone.slice(0, 3)}****${phone.slice(7)}`
    state.profile.phoneBound = true
    save(state)
    return delay(state.profile)
  },

  async listStores(): Promise<Store[]> {
    return delay(STORES)
  },

  async storeOverview(storeId: Id): Promise<StoreOverview> {
    const store = findStore(storeId)
    if (!store) {
      throw new Error('门店不存在')
    }
    return delay({ store, services: SERVICES[Number(storeId)] || [], doctors: DOCTORS[Number(storeId)] || [] })
  },

  async slots(storeId: Id, doctorId: Id, date: string): Promise<string[]> {
    return delay(slotList(storeId, doctorId, date, load()))
  },

  async book(payload: BookPayload): Promise<AppointmentView> {
    const state = load()
    if (!state.profile || !state.profile.phoneBound) {
      throw new Error('请先绑定手机号再预约')
    }
    const store = findStore(payload.storeId)
    const doctor = findDoctor(payload.storeId, payload.doctorId)
    if (!store || !doctor) {
      throw new Error('医生信息不存在')
    }
    const free = slotList(payload.storeId, payload.doctorId, payload.date, state)
    if (!free.includes(payload.time)) {
      throw new Error('这个时间刚被约走了')
    }
    const existed = state.appointments.find(
      a => a.date === payload.date && a.time === payload.time &&
        a.doctorName === doctor.name && a.storeId === payload.storeId
    )
    if (existed) {
      return delay(existed)
    }
    state.seq += 1
    const view: AppointmentView = {
      id: state.seq,
      storeId: store.id,
      storeName: store.name,
      doctorName: doctor.name,
      serviceName: findService(payload.storeId, payload.serviceItemId)?.name || '到店咨询',
      date: payload.date,
      time: payload.time,
      status: 'CONFIRMED',
      createdAt: new Date().toISOString()
    }
    state.appointments.unshift(view)
    save(state)
    return delay(view)
  },

  async myAppointments(): Promise<AppointmentView[]> {
    const state = load()
    return delay([...state.appointments].sort((a, b) => `${b.date}${b.time}`.localeCompare(`${a.date}${a.time}`)))
  },

  async cancelAppointment(id: Id): Promise<void> {
    const state = load()
    const target = state.appointments.find(a => sameId(a.id, id))
    if (!target) {
      throw new Error('预约不存在')
    }
    target.status = 'CANCELLED'
    save(state)
    return delay(undefined)
  },

  async chatOpen(storeId: Id): Promise<TurnResult> {
    const store = findStore(storeId)
    return delay({
      sessionId: Math.floor(Date.now() / 1000) % 100000,
      reply: `您好，我是${store ? store.name : '齿语口腔'}的智能助手。可以问我价格、医生排班、地址，也可以直接说「我想预约洗牙」。`,
      intent: 'GREETING',
      state: 'INTENT_DETECT',
      slots: {},
      appointmentId: null,
      needTransfer: false,
      source: 'RULE'
    })
  },

  async chatTurn(_sessionId: Id, storeId: Id, text: string): Promise<TurnResult> {
    const store = findStore(storeId)
    let reply = '我没太听清，您可以问我「种植牙多少钱」「你们在哪」「我想约周三洗牙」。'
    let needTransfer = false
    if (/转人工|人工|前台/.test(text)) {
      reply = '好的，已为您转接前台同事，稍后会有工作人员联系您。'
      needTransfer = true
    } else if (/多少钱|价格|费用/.test(text)) {
      reply = '我们韩国进口种植牙 6800–9800 元/颗，超声波洁牙 298–398 元/次。具体方案需要医生面诊后确定。'
    } else if (/地址|在哪|怎么走|停车/.test(text)) {
      reply = store
        ? `门店地址：${store.address}。停车：${store.parking}。`
        : '门店信息暂时查询不到，建议转人工确认。'
    } else if (/预约|约|挂号/.test(text)) {
      reply = '好的，您可以在「预约」页选择门店、医生和时间，几步就能完成。需要我帮您介绍医生吗？'
    } else if (/医生|排班|出诊/.test(text)) {
      reply = '国贸店有李主任（种植修复）、陈医生（牙周）、周医生（正畸）、吴医生（儿童口腔），可按医生查看号源。'
    }
    return delay({
      sessionId: _sessionId,
      reply,
      intent: 'UNKNOWN',
      state: 'INTENT_DETECT',
      slots: {},
      appointmentId: null,
      needTransfer,
      source: 'RULE'
    })
  }
}

// ==================== 门店员工端 mock ====================

export function mockStaffAppointments(date: string): StaffAppointment[] {
  const state = load()
  return state.appointments
    .filter(a => a.date === date && a.storeId === 1001)
    .map((a, index) => {
      const doctor = (DOCTORS[1001] || []).find(d => d.name === a.doctorName)
      return {
        id: a.id,
        patientName: '到店患者',
        patientPhoneMasked: '138****0000',
        doctorId: doctor ? doctor.id : 0,
        doctorName: a.doctorName,
        serviceName: a.serviceName,
        appointDate: a.date,
        appointTime: a.time,
        status: a.status,
        notified: index === 0 ? 0 : 1
      }
    })
}

export function mockCancelStaffAppointment(id: Id): void {
  const state = load()
  const target = state.appointments.find(a => sameId(a.id, id))
  if (target) {
    target.status = 'CANCELLED'
    save(state)
  }
}

export function mockStoreInfo(storeId: Id): Store | undefined {
  return findStore(storeId)
}
