import React, { useRef, useState } from 'react'
import { View, Text, Input } from '@tarojs/components'
import Taro, { useLoad } from '@tarojs/taro'
import EmptyState from '../../components/EmptyState'
import { staffPatients } from '../../services/staff'
import { getStaffSession } from '../../services/storage'
import type { StaffPatient, StaffSession } from '../../types/patient'
import styles from './index.module.scss'

/** 性别展示：后端存的是中文，兼容 M/F 与 1/2 两种历史写法 */
function sexText(sex: string): string {
  if (sex === 'M' || sex === '1' || sex === '男') {
    return '男'
  }
  if (sex === 'F' || sex === '2' || sex === '女') {
    return '女'
  }
  return sex || '未知'
}

/** 后端 tags 为逗号分隔的标签名 */
function tagList(tags: string): string[] {
  if (!tags) {
    return []
  }
  return tags.split(',').map(t => t.trim()).filter(Boolean)
}

const DetailRow: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <View className={styles.detailRow}>
    <Text className={styles.detailLabel}>{label}</Text>
    <Text className={styles.detailValue}>{value || '—'}</Text>
  </View>
)

const StaffPatientsPage: React.FC = () => {
  const sessionRef = useRef<StaffSession | null>(null)
  const [keyword, setKeyword] = useState('')
  const [items, setItems] = useState<StaffPatient[]>([])
  const [expandedId, setExpandedId] = useState('')
  const [loading, setLoading] = useState(true)

  useLoad(() => {
    const session = getStaffSession()
    if (!session) {
      Taro.redirectTo({ url: '/pages/staff-login/index' })
      return
    }
    sessionRef.current = session
    load('')
  })

  const load = async (text: string) => {
    const session = sessionRef.current
    if (!session) {
      return
    }
    try {
      setLoading(true)
      setItems(await staffPatients(session, text))
    } catch (e) {
      console.error('[StaffPatients] 加载失败', e)
      Taro.showToast({ title: (e as Error).message || '加载失败', icon: 'none' })
    } finally {
      setLoading(false)
    }
  }

  const search = () => {
    setExpandedId('')
    load(keyword)
  }

  const toggle = (item: StaffPatient) => {
    const key = String(item.id)
    setExpandedId(prev => (prev === key ? '' : key))
  }

  return (
    <View className={styles.page}>
      <View className={styles.searchBar}>
        <Input
          className={styles.searchInput}
          value={keyword}
          placeholder="搜索姓名 / 病历号 / 手机号"
          confirmType="search"
          onInput={e => setKeyword(e.detail.value)}
          onConfirm={search}
        />
        <View className={styles.searchButton} onClick={search}>
          <Text className={styles.searchButtonText}>搜索</Text>
        </View>
      </View>

      {loading ? (
        <View className={styles.loading}>
          <Text className={styles.loadingText}>正在加载…</Text>
        </View>
      ) : null}

      {!loading && items.length === 0 ? (
        <EmptyState title="没有找到患者档案" desc="换个姓名、病历号或手机号再试试" />
      ) : null}

      {!loading && items.length > 0 ? (
        <View className={styles.list}>
          {items.map(item => {
            const tags = tagList(item.tags)
            const open = expandedId === String(item.id)
            return (
              <View key={item.id} className={styles.card} onClick={() => toggle(item)}>
                <View className={styles.cardHead}>
                  <View className={styles.nameRow}>
                    <Text className={styles.name}>{item.name || '未命名患者'}</Text>
                    <Text className={styles.sex}>{sexText(item.sex)}</Text>
                  </View>
                  <Text className={styles.chartNo}>{item.chartNo || '暂无病历号'}</Text>
                </View>
                <Text className={styles.phone}>{item.phoneMasked || item.phone || '未留手机号'}</Text>

                {tags.length > 0 ? (
                  <View className={styles.tags}>
                    {tags.map(tag => (
                      <Text key={tag} className={styles.tag}>{tag}</Text>
                    ))}
                  </View>
                ) : null}

                {open ? (
                  <View className={styles.detail}>
                    <DetailRow label="生日" value={item.birthday} />
                    <DetailRow label="地址" value={item.address} />
                    <DetailRow label="过敏史" value={item.allergyHistory} />
                    <DetailRow label="用药史" value={item.medicationHistory} />
                    <DetailRow label="既往史" value={item.pastHistory} />
                    <DetailRow label="备注" value={item.remark} />
                  </View>
                ) : null}
              </View>
            )
          })}
        </View>
      ) : null}
    </View>
  )
}

export default StaffPatientsPage
