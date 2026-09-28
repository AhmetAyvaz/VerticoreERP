import { useMasterData } from './useMasterData'

/** Ön doldurma için şirketin KDV Oranları tablosundaki genel (en yüksek) oran; tablo boşsa ''. Ayrı bir varsayılan parametresi yoktur. */
export function useStandardVatRate(): string {
  const { items } = useMasterData('VAT_RATE')
  const rates = items.map((it) => Number(it.code)).filter((n) => !Number.isNaN(n))
  return rates.length ? String(Math.max(...rates)) : ''
}
