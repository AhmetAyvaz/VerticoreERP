import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { Unit } from '../api/types'

/**
 * Birim Tanımlama Aşama 2 - ekranlarda birimin teknik anahtarı (units.code; yeni birimlerde "BR-0005")
 * yerine kullanıcının tanımladığı SEMBOL (yoksa ad) gösterilir. Şirketin birimleri tek seferde çekilip
 * modül seviyesinde önbelleğe alınır (her tablo hücresi için ayrı istek atılmaz). Katalogda karşılığı
 * olmayan (eski/serbest) kodlar aynen gösterilir - hiçbir ekran bozulmaz.
 */
let cache: Map<string, Unit> | null = null
let inflight: Promise<void> | null = null
const listeners = new Set<() => void>()

function load(): Promise<void> {
  if (!inflight) {
    inflight = apiClient
      .get<Unit[]>('/api/inventory/units')
      .then((res) => {
        cache = new Map(res.data.map((u) => [u.code.toUpperCase(), u]))
      })
      // Yetkisiz/erişilemez olsa bile ekran ham kodla çalışmaya devam eder.
      .catch(() => {
        cache = new Map()
      })
      .finally(() => {
        inflight = null
        listeners.forEach((fn) => fn())
      })
  }
  return inflight
}

/** Birim ekleme/düzenleme/silme sonrası çağrılır - sonraki render'da liste yeniden çekilir. */
export function invalidateUnitCache() {
  cache = null
  inflight = null
  listeners.forEach((fn) => fn())
}

export function labelForUnit(code: string | null | undefined, fallback = ''): string {
  if (!code) return fallback
  const u = cache?.get(code.trim().toUpperCase())
  return u ? u.symbol || u.name : code
}

export function useUnitLabel() {
  const [, setTick] = useState(0)
  useEffect(() => {
    const fn = () => {
      setTick((n) => n + 1)
      if (!cache && !inflight) void load()
    }
    listeners.add(fn)
    if (!cache) void load()
    return () => {
      listeners.delete(fn)
    }
  }, [])
  return useCallback((code: string | null | undefined, fallback = '') => labelForUnit(code, fallback), [])
}

/** JSX içinde satır içi kullanım: {@code <UnitText code={row.unit} fallback="ADET" />}. */
export function UnitText({ code, fallback = '' }: { code?: string | null; fallback?: string }) {
  const label = useUnitLabel()
  return <>{label(code, fallback)}</>
}
