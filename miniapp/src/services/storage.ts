import Taro from '@tarojs/taro'
import type { Id, PatientProfile, StaffSession } from '../types/patient'

const TOKEN_KEY = 'patient_token'
const PROFILE_KEY = 'patient_profile'
const STORE_KEY = 'selected_store_id'
const STAFF_KEY = 'staff_session'
// 深度合成合规：AI 生成内容的首次告知，确认后不再重复弹窗
const AI_NOTICE_KEY = 'ai_notice_ack_v1'

export function getToken(): string {
  return Taro.getStorageSync(TOKEN_KEY) || ''
}

export function setToken(token: string): void {
  Taro.setStorageSync(TOKEN_KEY, token)
}

export function getProfile(): PatientProfile | null {
  const value = Taro.getStorageSync(PROFILE_KEY)
  return value && typeof value === 'object' ? value : null
}

export function setProfile(profile: PatientProfile): void {
  Taro.setStorageSync(PROFILE_KEY, profile)
}

export function clearPatient(): void {
  Taro.removeStorageSync(TOKEN_KEY)
  Taro.removeStorageSync(PROFILE_KEY)
}

export function getSelectedStoreId(): Id {
  // 原样返回：19 位门店 ID 一旦经过 Number() 就会丢精度
  const value = Taro.getStorageSync(STORE_KEY)
  return value === null || value === undefined || value === '' ? 0 : value
}

export function setSelectedStoreId(storeId: Id): void {
  Taro.setStorageSync(STORE_KEY, storeId)
}

export function getStaffSession(): StaffSession | null {
  const value = Taro.getStorageSync(STAFF_KEY)
  return value && typeof value === 'object' ? value : null
}

export function setStaffSession(session: StaffSession): void {
  Taro.setStorageSync(STAFF_KEY, session)
}

export function clearStaffSession(): void {
  Taro.removeStorageSync(STAFF_KEY)
}

export function getAiNoticeAck(): boolean {
  return Taro.getStorageSync(AI_NOTICE_KEY) === 1
}

export function setAiNoticeAck(): void {
  Taro.setStorageSync(AI_NOTICE_KEY, 1)
}
