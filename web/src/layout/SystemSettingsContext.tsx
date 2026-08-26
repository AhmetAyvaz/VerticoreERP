import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { apiClient } from '../api/client'
import type { SystemParameter } from '../api/types'

/**
 * bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 4 "Frontend State Sync & Cache
 * Management" - "Kontrol panelinde bir parametre güncellendiğinde... global
 * SystemSettingsContext / React Query cache'ini invalidate et." Bu proje `@tanstack/react-query`
 * KULLANMIYOR (package.json'da bağımlılık yok, established pattern düz `useState`+`apiClient`) -
 * ağır bir kütüphane eklemek yerine AYNI ilkeyi (tek, paylaşılan bir cache + invalidate/refresh)
 * hafif bir React Context ile karşılayan bu dosya yazıldı.
 *
 * <p>bkz. araştırma - şu an backend'deki iş kuralları (negatif stok, risk limiti vb.)
 * TAMAMEN sunucu tarafında (`SystemParameterService`) uygulanıyor; frontend'de bu
 * parametreleri OKUYAN başka bir sayfa henüz YOK. Bu Context bu yüzden şu an SADECE
 * `SystemControlPanelPage`in kendi kartlarını besliyor - ama gelecekte bir modül ekranı
 * (örn. Satış formu) bir kuralı ("Kasiyer fiyat değiştirebilir mi?" gibi) CANLI okumak
 * isterse, `useSystemSettings().getParam(key)` üzerinden AYNI, güncel cache'e erişebilir -
 * bu altyapı o günden ÖNCE hazırlanmış, kullanıma hazır durumdadır.
 */
interface SystemSettingsContextValue {
  parameters: SystemParameter[]
  loading: boolean
  /** Ham deger - dataType'a gore cast SORUMLULUGU cagirana aittir (bkz. getBoolean/getString). */
  getParam: (key: string, defaultValue?: string) => string | undefined
  getBoolean: (key: string, defaultValue?: boolean) => boolean
  refresh: () => Promise<void>
}

const SystemSettingsContext = createContext<SystemSettingsContextValue | null>(null)

export function SystemSettingsProvider({ children }: { children: ReactNode }) {
  const [parameters, setParameters] = useState<SystemParameter[]>([])
  const [loading, setLoading] = useState(true)

  const refresh = useCallback(async () => {
    const res = await apiClient.get<SystemParameter[]>('/api/settings/parameters/all')
    setParameters(res.data)
  }, [])

  useEffect(() => {
    refresh().finally(() => setLoading(false))
  }, [refresh])

  const getParam = useCallback(
    (key: string, defaultValue?: string) => parameters.find((p) => p.paramKey === key)?.paramValue ?? defaultValue,
    [parameters],
  )
  const getBoolean = useCallback(
    (key: string, defaultValue = false) => {
      const raw = getParam(key)
      return raw === undefined ? defaultValue : raw === 'true'
    },
    [getParam],
  )

  return (
    <SystemSettingsContext.Provider value={{ parameters, loading, getParam, getBoolean, refresh }}>
      {children}
    </SystemSettingsContext.Provider>
  )
}

export function useSystemSettings(): SystemSettingsContextValue {
  const ctx = useContext(SystemSettingsContext)
  if (!ctx) {
    throw new Error('useSystemSettings, SystemSettingsProvider disinda cagrildi')
  }
  return ctx
}
