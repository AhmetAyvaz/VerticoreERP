import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { PartyGroup } from '../api/types'

/**
 * bkz. GÖREV bölüm 2 (Musteri/Tedarikci Grup Yonetimi) - `useMasterData` ile
 * AYNI desen (salt-okunur, config uc noktasi): `GET /api/config/party-groups`
 * herkese acik, gerçek Kurulum CRUD'u (`/api/customer-groups`/`/api/supplier-groups`)
 * ise ADMIN/MANAGER guard'i tasir (bkz. PartyGroupConfigController).
 */
export function usePartyGroups(partyType: 'CUSTOMER' | 'SUPPLIER') {
  const [items, setItems] = useState<PartyGroup[]>([])

  useEffect(() => {
    let cancelled = false
    apiClient
      .get<PartyGroup[]>('/api/config/party-groups', { params: { partyType } })
      .then((res) => {
        if (!cancelled) setItems(res.data)
      })
      .catch(() => {
        if (!cancelled) setItems([])
      })
    return () => {
      cancelled = true
    }
  }, [partyType])

  return { items }
}

/** Secim listesinde Alt Grup'lari "Ana Grup / Alt Grup" olarak insan-okur gosterir. */
export function partyGroupLabel(group: PartyGroup): string {
  const name = group.isMainGroup ? group.name : `${group.parentName ?? ''} / ${group.name}`
  return group.groupNo ? `${group.groupNo} - ${name}` : name
}
