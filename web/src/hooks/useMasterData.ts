import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { MasterDataItem } from '../api/types'

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari" (Master Data) modulunun
 * salt-okunur, yalnizca-AKTIF tuketim ucu (GET /api/config/master-data).
 * useFieldDefinitions ile ayni desen (config okuma / Kurulum CRUD ayrimi -
 * bkz. MasterDataConfigController / MasterDataController). Formlarin
 * dropdown'larini besler; API'ye hic ulasamazsa (henuz veri yoksa) bos dizi
 * doner - cagiran taraf bunu "kisitsiz/serbest metin'e dus" olarak
 * yorumlayabilir, sistem cokmez.
 */
export function useMasterData(category: string) {
  const [items, setItems] = useState<MasterDataItem[]>([])
  const [loaded, setLoaded] = useState(false)

  useEffect(() => {
    let cancelled = false
    setLoaded(false)
    apiClient
      .get<MasterDataItem[]>('/api/config/master-data', { params: { category } })
      .then((res) => {
        if (!cancelled) {
          setItems(res.data)
          setLoaded(true)
        }
      })
      .catch(() => {
        if (!cancelled) {
          setItems([])
          setLoaded(true)
        }
      })
    return () => {
      cancelled = true
    }
  }, [category])

  return { items, loaded }
}

/** Bir MasterDataItem'in dropdown'da kullanilacak gercek DEGERi: code varsa code, yoksa name. */
export function masterDataValue(item: MasterDataItem): string {
  return item.code && item.code.trim() !== '' ? item.code : item.name
}

/**
 * bkz. PROGRESS.md madde 38 - onceden SERBEST METIN olan alanlar (Vergi
 * Dairesi, Musteri/Tedarikci Grubu) dropdown'a cevrilirken, mevcut
 * kayitlarda zaten yazili olan (master veri listesinde KARSILIGI olmayan)
 * degerlerin sessizce kaybolmamasi/degismemesi icin: eger `currentValue`
 * aktif listede yoksa, secili kalabilmesi icin listenin BASINA sentetik bir
 * secenek olarak eklenir (salt-okunur bir "eski deger" gibi davranir -
 * kullanici baska bir secim yapip kaydettiginde dogal olarak kaybolur).
 */
export function withPreservedValue(items: MasterDataItem[], currentValue: string | undefined | null): MasterDataItem[] {
  if (!currentValue || currentValue.trim() === '') return items
  const exists = items.some((i) => masterDataValue(i) === currentValue)
  if (exists) return items
  return [{ category: '', code: currentValue, name: currentValue }, ...items]
}
