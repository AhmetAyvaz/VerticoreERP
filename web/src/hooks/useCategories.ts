import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { Category } from '../api/types'

/**
 * bkz. GÖREV bölüm 3.B.2 - Ürün Kartı ve Fatura/İrsaliye ürün seçim
 * ekranlarındaki Autocomplete/Cascader için salt-okunur, yalnızca-AKTİF
 * kategori listesi (tam yol etiketiyle, `pathLabel`) - `useMasterData`/
 * `usePartyGroups` ile AYNI desen.
 */
export function useCategories() {
  const [items, setItems] = useState<Category[]>([])

  useEffect(() => {
    apiClient
      .get<Category[]>('/api/config/categories')
      .then((res) => setItems(res.data))
      .catch(() => setItems([]))
  }, [])

  return { items }
}
