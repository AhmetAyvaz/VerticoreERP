import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { apiClient } from '../api/client'
import type { FiscalYear, Warehouse } from '../api/types'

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
 *
 * PHASE 1 (Muhasebe Altyapısı) güncellemesi: "Yıl" artık GERÇEK Mali Yıl
 * kayıtlarından (bkz. FiscalYearListPage.tsx, `/api/accounting/fiscal-years`)
 * türetilir - önceden saf `[yıl-1, yıl, yıl+1]` sentetik diziydi. Şirkette
 * HENÜZ hiç Mali Yıl tanımlanmamışsa (V27 seed'i normalde her şirkete
 * içinde bulunulan takvim yılını ekler, ama teorik olarak boş olabilir)
 * geriye dönük uyumluluk için eski sentetik diziye düşülür.
 */
export function AppSelectionProvider({ children }: { children: ReactNode }) {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [activeWarehouseId, setActiveWarehouseIdState] = useState<number | null>(() => {
    const stored = localStorage.getItem(WAREHOUSE_KEY)
    return stored ? Number(stored) : null
  })
  const currentYear = new Date().getFullYear()
  const [years, setYears] = useState<number[]>([currentYear - 1, currentYear, currentYear + 1])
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
    apiClient.get<FiscalYear[]>('/api/accounting/fiscal-years').then((res) => {
      const fiscalYears = [...new Set(res.data.map((fy) => Number(fy.startDate.slice(0, 4))))].sort((a, b) => a - b)
      if (fiscalYears.length > 0) setYears(fiscalYears)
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
