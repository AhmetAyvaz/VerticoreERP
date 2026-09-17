import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'

const fmt = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - cari bakiyede döviz bazlı
 * kırılım. Salt gösterim: mevcut blended TL `balance` alanı DEĞİŞMEZ, bu yalnızca açık
 * faturaların (ÖDENMEMİŞ kalan tutar) kendi para birimlerinde toplamını YANINA ekler
 * (örn. "TRY: 10.000,00 · USD: 500,00 · EUR: 120,00").
 */
export function CurrencyBalanceBreakdown({ partyId, kind }: { partyId: number; kind: 'customers' | 'suppliers' }) {
  const [rows, setRows] = useState<Record<string, number> | null>(null)

  useEffect(() => {
    let cancelled = false
    apiClient
      .get<Record<string, number>>(`/api/${kind === 'customers' ? 'sales/customers' : 'purchases/suppliers'}/${partyId}/balance-by-currency`)
      .then((res) => {
        if (!cancelled) setRows(res.data)
      })
      .catch(() => {
        if (!cancelled) setRows(null)
      })
    return () => {
      cancelled = true
    }
  }, [partyId, kind])

  const entries = rows ? Object.entries(rows).filter(([, v]) => v != null) : []
  if (entries.length === 0) return null

  return (
    <p className="form-hint" style={{ marginTop: '0.25rem' }}>
      Açık Fatura Bakiyesi (döviz bazlı): {entries.map(([cur, v]) => `${cur}: ${fmt(v)}`).join(' · ')}
    </p>
  )
}
