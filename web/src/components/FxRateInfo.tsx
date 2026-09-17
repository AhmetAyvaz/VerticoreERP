import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'

const fmt = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 4 })
const fmt2 = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm C - dövizli bir belge/işlem
 * KAYDEDİLMEDEN ÖNCE kullanıcının hangi kurun uygulanacağını ve (varsa) TL karşılığını
 * görmesi için salt-okunur bir bilgi satırı. Sunucu zaten kendi hesaplıyor (bkz.
 * `ExchangeRateService` - Strict Historical Currency Guard) - bu bileşen HESAPLAMAYI
 * DEĞİŞTİRMEZ, yalnızca `/api/exchange-rates/set` (zaten var, `ExchangeRateController
 * .rateSet`) üzerinden AYNI kuru önceden gösterir (şeffaflık).
 */
export function FxRateInfo({ currency, date, amount }: { currency?: string; date?: string; amount?: number }) {
  const [rate, setRate] = useState<number | null>(null)
  const [rateDate, setRateDate] = useState<string | null>(null)

  useEffect(() => {
    if (!currency || currency === 'TRY' || !date) {
      setRate(null)
      return
    }
    let cancelled = false
    apiClient
      .get<{ date: string; selling: number }>('/api/exchange-rates/set', { params: { currency, date } })
      .then((res) => {
        if (cancelled) return
        setRate(res.data.selling)
        setRateDate(res.data.date)
      })
      .catch(() => {
        if (!cancelled) setRate(null)
      })
    return () => {
      cancelled = true
    }
  }, [currency, date])

  if (!currency || currency === 'TRY' || rate == null) {
    return null
  }

  return (
    <p className="form-hint" style={{ marginTop: '0.25rem' }}>
      1 {currency} = {fmt(rate)} TL ({rateDate} TCMB Satış)
      {amount != null && ` → TL Karşılığı: ${fmt2(amount * rate)} TL`}
    </p>
  )
}
