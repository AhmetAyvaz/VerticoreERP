import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { apiClient } from '../api/client'
import type { Warehouse } from '../api/types'

const WAREHOUSE_KEY = 'app_active_warehouse_id'
const YEAR_KEY = 'app_active_year'

interface AppSelectionValue {
  warehouses: Warehouse[]
  activeWarehouseId: number | null
  setActiveWarehouseId: (id: number | null) => void
  activeYear: number
  setActiveYear: (year: number) => void
  years: number[]
}

const AppSelectionContext = createContext<AppSelectionValue | null>(null)

/**
 * bkz. GÖREV bölüm 4.2 (Top Bar Global Seçiciler). Top Bar'daki "Depo" ve
 * "Yıl" seçicileri yalnızca gorsel metin degil, degistirildiginde tum
 * uygulamanin okuyabilecegi paylasilan bir Context/State'i günceller
 * (localStorage'da kalıcı - sayfa yenilenince kaybolmaz). Bilinçli kapsam
 * sınırı: mevcut liste/rapor ekranlari henuz bu secime gore sunucu tarafi
 * filtreleme YAPMIYOR (coğu ekranin backend'i zaten sirket-genelinde tek
 * bir veri kumesi donduruyor, depo/yil bazli filtreleme parametresi yok) -
 * bu Context, ekranlarin ILERIDE bu secime abone olabilmesi icin dogru,
 * calisan, kalici bir global durum sağlar (bkz. PROGRESS.md ilgili madde).
 */
export function AppSelectionProvider({ children }: { children: ReactNode }) {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [activeWarehouseId, setActiveWarehouseIdState] = useState<number | null>(() => {
    const stored = localStorage.getItem(WAREHOUSE_KEY)
    return stored ? Number(stored) : null
  })
  const currentYear = new Date().getFullYear()
  const years = useMemo(() => [currentYear - 1, currentYear, currentYear + 1], [currentYear])
  const [activeYear, setActiveYearState] = useState<number>(() => {
    const stored = localStorage.getItem(YEAR_KEY)
    return stored ? Number(stored) : currentYear
  })

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => {
      setWarehouses(res.data)
      if (activeWarehouseId == null && res.data.length > 0) {
        const def = res.data.find((w) => w.isDefault) ?? res.data[0]
        if (def.id != null) setActiveWarehouseIdState(def.id)
      }
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const setActiveWarehouseId = (id: number | null) => {
    setActiveWarehouseIdState(id)
    if (id != null) localStorage.setItem(WAREHOUSE_KEY, String(id))
  }
  const setActiveYear = (year: number) => {
    setActiveYearState(year)
    localStorage.setItem(YEAR_KEY, String(year))
  }

  return (
    <AppSelectionContext.Provider value={{ warehouses, activeWarehouseId, setActiveWarehouseId, activeYear, setActiveYear, years }}>
      {children}
    </AppSelectionContext.Provider>
  )
}

export function useAppSelection(): AppSelectionValue {
  const ctx = useContext(AppSelectionContext)
  if (!ctx) throw new Error('useAppSelection AppSelectionProvider disinda cagrildi')
  return ctx
}
