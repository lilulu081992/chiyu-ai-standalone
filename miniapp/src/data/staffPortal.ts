import type {
  StaffCall,
  StaffFollowUp,
  StaffPatient,
  StaffWorkbench
} from '../types/patient'

/**
 * 门店员工端的 H5 预览数据。
 * 与患者端 mock.ts 分开放置，避免患者演示数据与员工工作台互相污染；
 * 微信小程序下不会走到这里，全部请求真实后端。
 */

function pad(n: number): string {
  return `${n}`.padStart(2, '0')
}

/** 本地日期 yyyy-MM-dd */
function isoToday(offsetDays = 0): string {
  const d = new Date()
  d.setDate(d.getDate() + offsetDays)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 本地时间 yyyy-MM-ddTHH:mm:ss，与后端 LocalDateTime 的 ISO 序列化保持一致 */
function dateTimeText(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

/** 相对当前时间往前推 minutes 分钟 */
function minutesAgo(minutes: number): string {
  const d = new Date()
  d.setMinutes(d.getMinutes() - minutes)
  return dateTimeText(d)
}

export function mockStaffWorkbench(): StaffWorkbench {
  const date = isoToday()
  return {
    kpi: {
      date,
      visits: 9,
      waiting: 1,
      treating: 1,
      done: 6,
      newPatients: 3,
      records: 5,
      income: 6820.5,
      unpaidBills: 2,
      outstanding: 1580
    },
    queue: [
      {
        visit: {
          id: 9621,
          clinicPatientId: 9601,
          appointmentId: null,
          visitDate: date,
          doctorId: 2001,
          doctorName: '王医生',
          room: '1 诊室',
          status: 'WAITING',
          checkInAt: `${date}T09:20:00`,
          startAt: null,
          endAt: null,
          remark: '复诊检查'
        },
        patientName: '张慧敏',
        chartNo: 'P202612080001'
      },
      {
        visit: {
          id: 9622,
          clinicPatientId: 9602,
          appointmentId: null,
          visitDate: date,
          doctorId: 2002,
          doctorName: '刘医生',
          room: '2 诊室',
          status: 'IN_TREATMENT',
          checkInAt: `${date}T10:05:00`,
          startAt: `${date}T10:20:00`,
          endAt: null,
          remark: '种植一期'
        },
        patientName: '陈建国',
        chartNo: 'P202612080002'
      }
    ]
  }
}

const PATIENTS: StaffPatient[] = [
  {
    id: 9601,
    chartNo: 'P202612080001',
    name: '张慧敏',
    phone: '13800138001',
    phoneMasked: '138****8001',
    sex: '女',
    birthday: '1988-05-12',
    idCardMasked: '1101**********2321',
    address: '朝阳区建国路 88 号',
    allergyHistory: '青霉素过敏',
    medicationHistory: '无长期用药',
    pastHistory: '无',
    tags: '医保,需回访',
    patientGroup: '成人正畸',
    remark: '对疼痛较敏感，治疗前需充分沟通',
    createdAt: `${isoToday(-3)}T10:12:00`
  },
  {
    id: 9602,
    chartNo: 'P202612080002',
    name: '陈建国',
    phone: '13900139002',
    phoneMasked: '139****9002',
    sex: '男',
    birthday: '1972-11-03',
    idCardMasked: '1101**********4512',
    address: '朝阳区国贸中心 B 座',
    allergyHistory: '无',
    medicationHistory: '高血压（服药控制）',
    pastHistory: '高血压病史 6 年',
    tags: '种植',
    patientGroup: '种植修复',
    remark: '拔牙前需确认血压',
    createdAt: `${isoToday(-2)}T15:40:00`
  },
  {
    id: 9603,
    chartNo: 'P202612080003',
    name: '林晓芸',
    phone: '13700137003',
    phoneMasked: '137****7003',
    sex: '女',
    birthday: '1996-02-18',
    idCardMasked: '1101**********6689',
    address: '海淀区中关村大街 27 号',
    allergyHistory: '无',
    medicationHistory: '无',
    pastHistory: '轻度牙列拥挤',
    tags: '正畸,学生',
    patientGroup: '隐形正畸',
    remark: '复诊时间以周末为主',
    createdAt: `${isoToday(-1)}T09:30:00`
  },
  {
    id: 9604,
    chartNo: 'P202612080004',
    name: '赵磊',
    phone: '13600136004',
    phoneMasked: '136****6004',
    sex: '男',
    birthday: '1985-09-26',
    idCardMasked: '1101**********3348',
    address: '西城区金融街 9 号',
    allergyHistory: '磺胺类过敏',
    medicationHistory: '无',
    pastHistory: '根管治疗史',
    tags: '需回访',
    patientGroup: '牙体牙髓',
    remark: '治疗后一周电话回访',
    createdAt: `${isoToday()}T08:55:00`
  },
  {
    id: 9605,
    chartNo: 'P202612080005',
    name: '王秀兰',
    phone: '13500135005',
    phoneMasked: '135****5005',
    sex: '女',
    birthday: '1963-07-08',
    idCardMasked: '1101**********9927',
    address: '东城区东直门内大街 45 号',
    allergyHistory: '无',
    medicationHistory: '钙片',
    pastHistory: '牙周炎',
    tags: '儿童口腔,老患者',
    patientGroup: '家庭口腔',
    remark: '常带孙子一起来就诊',
    createdAt: `${isoToday(-6)}T14:05:00`
  }
]

export function mockStaffPatients(keyword = ''): StaffPatient[] {
  const text = keyword.trim().toLowerCase()
  if (!text) {
    return PATIENTS
  }
  return PATIENTS.filter(p =>
    `${p.name}${p.chartNo}${p.phone}${p.phoneMasked}`.toLowerCase().includes(text)
  )
}

export function mockStaffCalls(): StaffCall[] {
  return [
    {
      id: 9801,
      callerMasked: '138****8001',
      direction: 1,
      status: 'ENDED',
      startTime: minutesAgo(18),
      endTime: minutesAgo(17),
      durationSec: 83,
      intentPrimary: 'PRICE',
      appointmentId: null,
      transferReason: '',
      fallbackLevel: 'L1',
      summary: '咨询韩国进口种植牙价格，已告知 6800–9800 元/颗，建议到店面诊。'
    },
    {
      id: 9802,
      callerMasked: '139****9002',
      direction: 1,
      status: 'ENDED',
      startTime: minutesAgo(95),
      endTime: minutesAgo(94),
      durationSec: 42,
      intentPrimary: 'BOOK',
      appointmentId: 1001,
      transferReason: '',
      fallbackLevel: 'L1',
      summary: '为本人预约周六上午种植复查，已确认医生与时间段。'
    },
    {
      id: 9803,
      callerMasked: '137****7003',
      direction: 1,
      status: 'TRANSFERRED',
      startTime: minutesAgo(180),
      endTime: minutesAgo(177),
      durationSec: 156,
      intentPrimary: 'TRANSFER',
      appointmentId: null,
      transferReason: '患者要求人工确认分期付款方案',
      fallbackLevel: 'L2',
      summary: '询问隐形正畸分期政策，涉及具体金额需前台确认，已转人工。'
    },
    {
      id: 9804,
      callerMasked: '136****6004',
      direction: 2,
      status: 'ENDED',
      startTime: minutesAgo(1560),
      endTime: minutesAgo(1559),
      durationSec: 0,
      intentPrimary: 'UNKNOWN',
      appointmentId: null,
      transferReason: '',
      fallbackLevel: 'L1',
      summary: '回拨未接通，稍后再次联系。'
    },
    {
      id: 9805,
      callerMasked: '135****5005',
      direction: 1,
      status: 'ENDED',
      startTime: minutesAgo(2940),
      endTime: minutesAgo(2938),
      durationSec: 61,
      intentPrimary: 'BOOK',
      appointmentId: 1002,
      transferReason: '',
      fallbackLevel: 'L3',
      summary: '咨询儿童涂氟并预约工作日下午，线路降级后已记录需求。'
    }
  ]
}

const FOLLOW_UPS: StaffFollowUp[] = [
  {
    id: 9901,
    patientName: '张慧敏',
    phoneMasked: '138****8001',
    projectName: '种植一期复查',
    dueDate: isoToday(1),
    type: 'POSTOP',
    channel: 'PHONE',
    assignee: '前台小张',
    status: 'PENDING',
    result: '',
    remark: '确认创口恢复情况',
    createdAt: `${isoToday(-2)}T11:00:00`
  },
  {
    id: 9902,
    patientName: '陈建国',
    phoneMasked: '139****9002',
    projectName: '超声波洁牙',
    dueDate: isoToday(2),
    type: 'RECALL',
    channel: 'AI_CALL',
    assignee: 'AI 外呼',
    status: 'PENDING',
    result: '',
    remark: '半年定期洁牙提醒',
    createdAt: `${isoToday(-1)}T16:20:00`
  },
  {
    id: 9903,
    patientName: '林晓芸',
    phoneMasked: '137****7003',
    projectName: '隐形正畸复诊',
    dueDate: isoToday(3),
    type: 'PROJECT',
    channel: 'WECHAT',
    assignee: '前台小张',
    status: 'PENDING',
    result: '',
    remark: '提醒更换下一副牙套',
    createdAt: `${isoToday(-1)}T10:05:00`
  },
  {
    id: 9904,
    patientName: '赵磊',
    phoneMasked: '136****6004',
    projectName: '根管治疗后回访',
    dueDate: isoToday(-1),
    type: 'POSTOP',
    channel: 'PHONE',
    assignee: '前台小李',
    status: 'DONE',
    result: '已电话回访，无明显疼痛，恢复良好',
    remark: '',
    createdAt: `${isoToday(-3)}T09:10:00`
  },
  {
    id: 9905,
    patientName: '王秀兰',
    phoneMasked: '135****5005',
    projectName: '儿童涂氟提醒',
    dueDate: isoToday(-2),
    type: 'RECALL',
    channel: 'AI_CALL',
    assignee: 'AI 外呼',
    status: 'DONE',
    result: 'AI 外呼已确认本周六到店',
    remark: '',
    createdAt: `${isoToday(-5)}T15:30:00`
  }
]

export function mockStaffFollowUps(status?: string): StaffFollowUp[] {
  const target = status ? status.trim() : ''
  if (!target) {
    return FOLLOW_UPS
  }
  return FOLLOW_UPS.filter(t => t.status === target)
}
