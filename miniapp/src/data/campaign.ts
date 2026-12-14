import Taro from '@tarojs/taro'
import type {
  CampaignClaim,
  CampaignClaimPayload,
  CampaignView,
  CampaignRewardType,
  Id
} from '../types/patient'
import { sameId } from '../utils/id'

/**
 * H5 预览下的营销活动模拟数据。
 * 领取记录落在本地缓存里，跨页面、跨刷新保持一致，
 * 用于验证「已领取后不再展示表单」和「我的福利」两条链路。
 */

const STATE_KEY = 'mock_campaign_state_v1'

interface CampaignSeed {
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
  totalStock: number
  claimedCount: number
  startAt: string
  endAt: string
}

const CAMPAIGNS: CampaignSeed[] = [
  {
    id: 6001,
    storeId: 1001,
    storeName: '齿语口腔（国贸店）',
    storeAddress: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
    storePhone: '010-88880001',
    title: '新客到店礼',
    subtitle: '到店即领 50 元代金券',
    description: '完成资料登记即可领取 50 元通用代金券，到店消费满 200 元直接抵扣。',
    rewardType: 'COUPON',
    rewardName: '50 元代金券',
    rewardValue: 50,
    rewardUnit: '元',
    rewardThreshold: '满 200 元可用，领取后 30 天内有效',
    totalStock: 500,
    claimedCount: 128,
    startAt: '2020-01-01T00:00:00',
    endAt: '2099-12-31T23:59:59'
  },
  {
    id: 6002,
    storeId: 1001,
    storeName: '齿语口腔（国贸店）',
    storeAddress: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
    storePhone: '010-88880001',
    title: '分享有礼',
    subtitle: '邀请好友，双方各得 100 积分',
    description: '把活动分享给好友，好友领取后你也能获得积分，积分可兑换洁牙券。',
    rewardType: 'POINTS',
    rewardName: '100 积分',
    rewardValue: 100,
    rewardUnit: '积分',
    rewardThreshold: '积分可在门店兑换洁牙券或抵扣项目',
    totalStock: 1000,
    claimedCount: 356,
    startAt: '2020-01-01T00:00:00',
    endAt: '2099-12-31T23:59:59'
  }
]

interface MockCampaignState {
  claims: CampaignClaim[]
  seq: number
}

function load(): MockCampaignState {
  const raw = Taro.getStorageSync(STATE_KEY)
  if (raw && typeof raw === 'object' && Array.isArray(raw.claims)) {
    return raw as MockCampaignState
  }
  const initial: MockCampaignState = { claims: [], seq: 9000 }
  Taro.setStorageSync(STATE_KEY, initial)
  return initial
}

function save(state: MockCampaignState): void {
  Taro.setStorageSync(STATE_KEY, state)
}

function delay<T>(value: T): Promise<T> {
  return new Promise(resolve => {
    setTimeout(() => resolve(value), 180)
  })
}

function isActive(campaign: CampaignSeed): boolean {
  const now = Date.now()
  return Date.parse(campaign.startAt) <= now && now <= Date.parse(campaign.endAt)
}

function claimedCount(campaign: CampaignSeed, state: MockCampaignState): number {
  return campaign.claimedCount + state.claims.filter(c => c.campaignId === campaign.id).length
}

function toView(campaign: CampaignSeed, state: MockCampaignState): CampaignView {
  const claim = state.claims.find(c => c.campaignId === campaign.id) || null
  return {
    id: campaign.id,
    storeId: campaign.storeId,
    storeName: campaign.storeName,
    storeAddress: campaign.storeAddress,
    storePhone: campaign.storePhone,
    title: campaign.title,
    subtitle: campaign.subtitle,
    description: campaign.description,
    rewardType: campaign.rewardType,
    rewardName: campaign.rewardName,
    rewardValue: campaign.rewardValue,
    rewardUnit: campaign.rewardUnit,
    rewardThreshold: campaign.rewardThreshold,
    startAt: campaign.startAt,
    endAt: campaign.endAt,
    totalStock: campaign.totalStock,
    claimedCount: claimedCount(campaign, state),
    claimed: !!claim,
    claim
  }
}

function findCampaign(id: Id): CampaignSeed {
  const campaign = CAMPAIGNS.find(c => sameId(c.id, id))
  if (!campaign) {
    throw new Error('活动不存在或已下线')
  }
  return campaign
}

export const campaignMock = {
  async active(storeId: Id): Promise<CampaignView> {
    const campaign = CAMPAIGNS.find(c => sameId(c.storeId, storeId) && isActive(c))
    if (!campaign) {
      throw new Error('当前门店暂无进行中的活动')
    }
    return delay(toView(campaign, load()))
  },

  async listActive(storeId: Id): Promise<CampaignView[]> {
    const state = load()
    return delay(
      CAMPAIGNS
        .filter(c => sameId(c.storeId, storeId) && isActive(c))
        .sort((a, b) => Number(b.id) - Number(a.id))
        .map(c => toView(c, state))
    )
  },

  async detail(id: Id): Promise<CampaignView> {
    const campaign = findCampaign(id)
    return delay(toView(campaign, load()))
  },

  async claim(id: Id, payload: CampaignClaimPayload): Promise<CampaignClaim> {
    const campaign = findCampaign(id)
    if (!isActive(campaign)) {
      throw new Error('活动已结束')
    }
    const state = load()
    if (state.claims.some(c => sameId(c.campaignId, id))) {
      throw new Error('您已领取过该活动奖励，可在「我的福利」查看')
    }
    const name = (payload.name || '').trim()
    if (!name) {
      throw new Error('请填写姓名')
    }
    const phone = (payload.phone || '').replace(/[\s-]/g, '')
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      throw new Error('手机号格式不正确')
    }
    if (claimedCount(campaign, state) >= campaign.totalStock) {
      throw new Error('活动奖励已领完')
    }
    state.seq += 1
    const claim: CampaignClaim = {
      id: state.seq,
      campaignId: campaign.id,
      campaignTitle: campaign.title,
      storeName: campaign.storeName,
      rewardType: campaign.rewardType,
      rewardName: campaign.rewardName,
      rewardValue: campaign.rewardValue,
      rewardUnit: campaign.rewardUnit,
      rewardCode: `CY${Date.now().toString(36).toUpperCase().slice(-10)}`,
      status: 'GRANTED',
      source: payload.source || 'DIRECT',
      createdAt: new Date().toISOString()
    }
    state.claims.unshift(claim)
    save(state)
    console.log('[CampaignMock] 奖励已发放', claim.rewardCode)
    return delay(claim)
  },

  async myClaims(): Promise<CampaignClaim[]> {
    return delay([...load().claims])
  }
}
