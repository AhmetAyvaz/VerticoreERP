import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'

let cached: Promise<string> | null = null

/** Şirket varsayılan KDV oranı (Kontrol Paneli > SYS_DEFAULT_VAT_RATE). Okunana kadar / okunamazsa '20'. */
export function useDefaultVatRate(): string {
  const [rate, setRate] = useState('20')
  useEffect(() => {
    cached ??= apiClient
      .get<Array<{ paramKey: string; value?: string; paramValue?: string }>>('/api/settings/parameters', { params: { module: 'SYSTEM' } })
      .then((r) => {
        const row = r.data.find((p) => p.paramKey === 'SYS_DEFAULT_VAT_RATE')
        return String(row?.value ?? row?.paramValue ?? '20')
      })
      .catch(() => {
        cached = null
        return '20'
      })
    let live = true
    void cached.then((v) => live && setRate(v))
    return () => {
      live = false
    }
  }, [])
  return rate
}
