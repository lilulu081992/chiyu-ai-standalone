import Taro from '@tarojs/taro'
import { mock } from '../data/mock'
import { campaignMock } from '../data/campaign'
import type {
  AppointmentView,
  Id,
  BookPayload,
  CampaignClaim,
  CampaignClaimPayload,
  CampaignView,
  LoginResult,
  PatientProfile,
  PointsTxnView,
  ShareLinkView,
  Store,
  StoreOverview,
  StorePoints,
  TurnResult
} from '../types/patient'
import { clearPatient, getProfile, getToken, setProfile, setToken } from './storage'
import { IS_WEAPP, SHOULD_USE_REAL_API } from '../utils/platform'

/** 由构建配置注入：开发环境默认 http://localhost:8080，体验版必须为 HTTPS 域名 */
const BASE_URL = API_BASE_URL

interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

async function request<T>(
  path: string,
  method: 'GET' | 'POST',
  data?: object
): Promise<T> {
  const token = getToken()
  const result = await Taro.request<ApiResponse<T>>({
    url: `${BASE_URL}${path}`,
    method,
    data: data as Record<string, unknown>,
    timeout: 10000,
    header: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    }
  })
  // 滑动会话：令牌快过期时后端会续签一张放在响应头里，这里立刻替换本地令牌，
  // 否则用户下次打开小程序就得重新 wx.login
  const header = (result.header || {}) as Record<string, string>
  const refreshed = header['X-Refresh-Token'] || header['x-refresh-token']
  if (typeof refreshed === 'string' && refreshed) {
    setToken(refreshed)
  }
  const body = result.data
  if (!body || body.code !== 0) {
    console.error('[PatientAPI] 请求失败', path, result.statusCode, body)
    if (body && body.code === 40101) {
      clearPatient()
    }
    throw new Error(body && body.message ? body.message : '请求失败，请稍后重试')
  }
  return body.data
}

export const api = {
  login(payload: { code: string; nickname?: string; avatarUrl?: string; ref?: string }): Promise<LoginResult> {
    if (!SHOULD_USE_REAL_API) {
      return mock.login(payload)
    }
    return request<LoginResult>('/api/v1/public/patient/auth/login', 'POST', payload)
  },

  me(): Promise<PatientProfile> {
    if (!SHOULD_USE_REAL_API) {
      return mock.me()
    }
    return request<PatientProfile>('/api/v1/public/patient/auth/me', 'GET')
  },

  bindPhone(payload: { code?: string; phone?: string }): Promise<PatientProfile> {
    if (!SHOULD_USE_REAL_API) {
      return mock.bindPhone(payload)
    }
    return request<PatientProfile>('/api/v1/public/patient/auth/bind-phone', 'POST', payload)
  },

  listStores(): Promise<Store[]> {
    if (!SHOULD_USE_REAL_API) {
      return mock.listStores()
    }
    return request<Store[]>('/api/v1/public/patient/stores', 'GET')
  },

  storeOverview(storeId: Id): Promise<StoreOverview> {
    if (!SHOULD_USE_REAL_API) {
      return mock.storeOverview(storeId)
    }
    return request<StoreOverview>(`/api/v1/public/patient/stores/${storeId}/overview`, 'GET')
  },

  slots(storeId: Id, doctorId: Id, date: string): Promise<string[]> {
    if (!SHOULD_USE_REAL_API) {
      return mock.slots(storeId, doctorId, date)
    }
    return request<string[]>(
      `/api/v1/public/patient/stores/${storeId}/doctors/${doctorId}/slots?date=${date}`,
      'GET'
    )
  },

  book(payload: BookPayload): Promise<AppointmentView> {
    if (!SHOULD_USE_REAL_API) {
      return mock.book(payload)
    }
    return request<AppointmentView>('/api/v1/public/patient/appointments', 'POST', payload)
  },

  myAppointments(): Promise<AppointmentView[]> {
    if (!SHOULD_USE_REAL_API) {
      return mock.myAppointments()
    }
    return request<AppointmentView[]>('/api/v1/public/patient/appointments', 'GET')
  },

  cancelAppointment(id: Id): Promise<void> {
    if (!SHOULD_USE_REAL_API) {
      return mock.cancelAppointment(id)
    }
    return request<void>(`/api/v1/public/patient/appointments/${id}/cancel`, 'POST')
  },

  chatOpen(storeId: Id): Promise<TurnResult> {
    if (!SHOULD_USE_REAL_API) {
      return mock.chatOpen(storeId)
    }
    return request<TurnResult>('/api/v1/public/patient/chat/sessions', 'POST', { storeId })
  },

  chatTurn(sessionId: Id, storeId: Id, text: string): Promise<TurnResult> {
    if (!SHOULD_USE_REAL_API) {
      return mock.chatTurn(sessionId, storeId, text)
    }
    return request<TurnResult>(
      `/api/v1/public/patient/chat/sessions/${sessionId}/turns`,
      'POST',
      { storeId, text }
    )
  },

  activeCampaign(storeId: Id): Promise<CampaignView> {
    if (!SHOULD_USE_REAL_API) {
      return campaignMock.active(storeId)
    }
    return request<CampaignView>(
      `/api/v1/public/patient/campaigns/active?storeId=${storeId}`,
      'GET'
    )
  },

  activeCampaigns(storeId: Id): Promise<CampaignView[]> {
    if (!SHOULD_USE_REAL_API) {
      return campaignMock.listActive(storeId)
    }
    return request<CampaignView[]>(
      `/api/v1/public/patient/campaigns?storeId=${storeId}`,
      'GET'
    )
  },

  campaign(campaignId: Id): Promise<CampaignView> {
    if (!SHOULD_USE_REAL_API) {
      return campaignMock.detail(campaignId)
    }
    return request<CampaignView>(`/api/v1/public/patient/campaigns/${campaignId}`, 'GET')
  },

  claimCampaign(campaignId: Id, payload: CampaignClaimPayload): Promise<CampaignClaim> {
    if (!SHOULD_USE_REAL_API) {
      return campaignMock.claim(campaignId, payload)
    }
    return request<CampaignClaim>(
      `/api/v1/public/patient/campaigns/${campaignId}/claim`,
      'POST',
      payload
    )
  },

  myCampaignClaims(): Promise<CampaignClaim[]> {
    if (!SHOULD_USE_REAL_API) {
      return campaignMock.myClaims()
    }
    return request<CampaignClaim[]>('/api/v1/public/patient/campaigns/claims', 'GET')
  },

  myPoints(): Promise<StorePoints[]> {
    if (!SHOULD_USE_REAL_API) {
      return Promise.resolve([])
    }
    return request<StorePoints[]>('/api/v1/public/patient/points', 'GET')
  },

  /** 积分变动明细：不传 storeId 返回全部门店，按时间倒序 */
  myPointsTxns(storeId?: Id): Promise<PointsTxnView[]> {
    if (!SHOULD_USE_REAL_API) {
      return Promise.resolve([])
    }
    const query = storeId ? `?storeId=${encodeURIComponent(String(storeId))}` : ''
    return request<PointsTxnView[]>(`/api/v1/public/patient/points/txns${query}`, 'GET')
  },

  /** 创建/复用我在该门店的分享短链，并取回带推荐参数的小程序码 */
  myShareLink(storeId: Id): Promise<ShareLinkView> {
    if (!SHOULD_USE_REAL_API) {
      return Promise.resolve(previewShareLink(storeId))
    }
    return request<ShareLinkView>(
      `/api/v1/public/patient/share/my?storeId=${encodeURIComponent(String(storeId))}`,
      'GET'
    )
  },

  /** 公开解析短码：好友从小程序码 scene 或分享卡片进入时反查门店 */
  resolveShareLink(code: string): Promise<ShareLinkView> {
    if (!SHOULD_USE_REAL_API) {
      return Promise.resolve(previewShareLink(0))
    }
    return request<ShareLinkView>(`/api/v1/public/patient/share/${encodeURIComponent(code)}`, 'GET')
  }
}

/** H5 预览降级：不请求后端也能把设置页跑起来 */
function previewShareLink(storeId: Id): ShareLinkView {
  return {
    code: 'PREVIEW1',
    storeId,
    storeName: '演示门店',
    shortUrl: 'https://example.com/s/PREVIEW1',
    scene: 'r=PREVIEW1',
    qrMimeType: '',
    qrImageBase64: '',
    qrError: '预览模式不生成小程序码，请用微信开发者工具体验',
    rewardPoints: 100
  }
}

/** 入口分享短码：任意页面 useLoad 解析到 r / ref 后暂存，首次登录时透传给后端 */
let pendingRefCode = ''

/**
 * 记录入口分享短码。后端只在「好友首次注册」时给推荐人发积分，
 * 老用户（已有令牌）进来不会触发奖励，短码会在 ensureLogin 中被丢弃。
 */
export function setPendingRef(ref?: string | null): void {
  const value = typeof ref === 'string' ? ref.trim() : ''
  if (value) {
    pendingRefCode = value
  }
}

/**
 * 页面进入前保证登录：有令牌直接复用，没有就 wx.login 换 code。
 * 登录态失效（40101）时服务层会清缓存，这里再兜底重登一次。
 */
export async function ensureLogin(): Promise<PatientProfile> {
  const token = getToken()
  const cached = getProfile()
  if (token && cached) {
    pendingRefCode = ''
    return cached
  }
  // H5 真实模式用约定的预览码换受限演示身份；纯 mock 模式用占位码；微信端走 wx.login
  let code: string
  if (IS_WEAPP) {
    const login = await Taro.login()
    code = login.code
  } else if (SHOULD_USE_REAL_API) {
    code = 'PREVIEW-H5'
  } else {
    code = 'h5-preview-user'
  }
  const payload: { code: string; ref?: string } = { code }
  if (pendingRefCode) {
    payload.ref = pendingRefCode
  }
  const result = await api.login(payload)
  pendingRefCode = ''
  setToken(result.token)
  setProfile(result.patient)
  console.log('[PatientAPI] 登录成功', result.patient.id)
  return result.patient
}

export function refreshProfile(profile: PatientProfile): void {
  setProfile(profile)
}
