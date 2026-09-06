import { Ban, Coins, Plus, RefreshCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface CurrencyRow {
  id: number
  code: string
  name: string
  symbol?: string
  tracked: boolean
  systemCurrency: boolean
  rateDate?: string
  forexSelling?: number
  forexBuying?: number
  banknoteBuying?: number
  banknoteSelling?: number
}

interface HistoryRow {
  id?: number
  currencyCode: string
  rateDate: string
  sellingRate: number
  buyingRate?: number
  effectiveBuying?: number
  effectiveSelling?: number
}

const fmt = (n?: number) => (n == null ? '-' : n.toLocaleString('tr-TR', { minimumFractionDigits: 4, maximumFractionDigits: 4 }))

/**
 * bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) + madde 144/2 - Dinamik Döviz Kur Yönetimi.
 * Manuel kur girişi KALDIRILDI: kurlar %100 TCMB otomasyonu ile gelir (scheduler 15:30 + 00:01,
 * + "Şimdi Senkronize Et"). Bu ekran takip edilen para birimlerini yönetir (ekle / pasife al)
 * ve güncel + geçmiş kurları gösterir.
 */
export function ExchangeRatesPage() {
  const { showNotification } = useNotification()
  const [currencies, setCurrencies] = useState<CurrencyRow[]>([])
  const [history, setHistory] = useState<HistoryRow[]>([])
  const [syncing, setSyncing] = useState(false)
  const [addOpen, setAddOpen] = useState(false)
  const [addCode, setAddCode] = useState('')

  const load = () => {
    apiClient.get<CurrencyRow[]>('/api/exchange-rates/currencies').then((r) => setCurrencies(r.data))
    apiClient.get<HistoryRow[]>('/api/exchange-rates', { params: { days: 90 } }).then((r) => setHistory(r.data))
  }
  useEffect(() => { load() }, [])

  const tracked = currencies.filter((c) => c.tracked)
  const untracked = currencies.filter((c) => !c.tracked && !c.systemCurrency)

  const syncNow = async () => {
    setSyncing(true)
    try {
      const { data } = await apiClient.post<{ message?: string }>('/api/exchange-rates/sync')
      showNotification({ type: 'success', title: 'Senkronizasyon', message: data.message ?? 'TCMB kurları güncellendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Senkronize edilemedi' })
    } finally {
      setSyncing(false)
    }
  }

  const addTracked = async () => {
    if (!addCode) return
    try {
      const { data } = await apiClient.post<{ sync?: string }>(`/api/exchange-rates/currencies/${addCode}/track`)
      showNotification({ type: 'success', title: 'Eklendi', message: `${addCode} takibe alındı. ${data.sync ?? ''}` })
      setAddOpen(false); setAddCode(''); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Eklenemedi' })
    }
  }

  const untrack = async (c: CurrencyRow) => {
    if (!window.confirm(`${c.code} (${c.name}) kullanımdan kaldırılsın mı? Geçmiş kayıtlar korunur.`)) return
    try {
      const { data } = await apiClient.post<{ message?: string }>(`/api/exchange-rates/currencies/${c.code}/untrack`)
      showNotification({ type: 'info', title: 'Pasife Alındı', message: data.message ?? 'Para birimi pasife alındı.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kaldırılamadı' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Ayarlar', 'Döviz Kurları']}
        title="Döviz Kurları"
        badge={{ icon: Coins, text: 'TCMB Otomasyonu · Günlük 15:30 & 00:01' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setAddOpen(true)}>
              <Plus size={14} /> Takip Edilecek Para Birimi Ekle
            </button>
            <button type="button" className="btn btn-primary" onClick={syncNow} disabled={syncing}>
              <RefreshCw size={14} /> {syncing ? 'Senkronize ediliyor…' : 'Kurları Şimdi Senkronize Et'}
            </button>
          </div>
        }
      />

      <div className="card">
        <h3 style={{ margin: '0 0 0.75rem' }}>Takip Edilen Para Birimleri</h3>
        <p className="form-hint" style={{ marginTop: 0 }}>
          Kurlar TCMB günlük bülteninden otomatik çekilir. O günün kuru yoksa (hafta sonu / tatil /
          15:30 öncesi) belge oluştururken en son geçerli kur kullanılır — işlem asla kilitlenmez.
        </p>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Kod</th><th>Para Birimi</th><th>Kur Tarihi</th>
                <th style={{ textAlign: 'right' }}>Döviz Alış</th>
                <th style={{ textAlign: 'right' }}>Döviz Satış</th>
                <th style={{ textAlign: 'right' }}>Efektif Alış</th>
                <th style={{ textAlign: 'right' }}>Efektif Satış</th>
                <th className="no-print" style={{ width: '48px' }}></th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td><strong>TRY</strong></td><td>Türk Lirası (sistem)</td><td>-</td>
                <td style={{ textAlign: 'right' }}>1,0000</td><td style={{ textAlign: 'right' }}>1,0000</td>
                <td style={{ textAlign: 'right' }}>1,0000</td><td style={{ textAlign: 'right' }}>1,0000</td>
                <td></td>
              </tr>
              {tracked.filter((c) => c.code.toUpperCase() !== 'TRY').map((c) => (
                <tr key={c.id}>
                  <td><strong>{c.code}</strong></td>
                  <td>{c.name}</td>
                  <td>{c.rateDate ?? <span style={{ color: 'var(--color-text-muted)' }}>henüz çekilmedi</span>}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(c.forexBuying)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(c.forexSelling)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(c.banknoteBuying)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(c.banknoteSelling)}</td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    <button type="button" className="icon-btn icon-btn-danger" title="Pasife Al / Kullanımdan Kaldır" onClick={() => untrack(c)}>
                      <Ban size={15} />
                    </button>
                  </td>
                </tr>
              ))}
              {tracked.filter((c) => c.code.toUpperCase() !== 'TRY').length === 0 && (
                <tr><td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Takip edilen döviz yok. Yukarıdan ekleyin.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <h3 style={{ margin: '0 0 0.75rem' }}>Kur Geçmişi (Son 90 Gün)</h3>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Tarih</th><th>Döviz</th><th style={{ textAlign: 'right' }}>Döviz Alış</th><th style={{ textAlign: 'right' }}>Döviz Satış</th><th style={{ textAlign: 'right' }}>Efektif Alış</th><th style={{ textAlign: 'right' }}>Efektif Satış</th></tr></thead>
            <tbody>
              {history.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıt yok.</td></tr>}
              {history.map((r) => (
                <tr key={r.id}>
                  <td>{r.rateDate}</td><td>{r.currencyCode}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(r.buyingRate)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(r.sellingRate)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(r.effectiveBuying)}</td>
                  <td style={{ textAlign: 'right' }}>{fmt(r.effectiveSelling)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {addOpen && (
        <Modal title="Takip Edilecek Para Birimi Ekle" onClose={() => setAddOpen(false)}>
          <p className="form-hint" style={{ marginTop: 0 }}>
            Seçilen para birimi aktifleştirilir ve son TCMB kurları hemen çekilir.
          </p>
          <label>
            Para Birimi
            <select value={addCode} onChange={(e) => setAddCode(e.target.value)}>
              <option value="">Seçiniz…</option>
              {untracked.map((c) => (
                <option key={c.id} value={c.code}>{c.code} — {c.name}</option>
              ))}
            </select>
          </label>
          {untracked.length === 0 && <p className="form-hint">Eklenebilecek tanımlı para birimi kalmadı.</p>}
          <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end', marginTop: '1rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setAddOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={addTracked} disabled={!addCode}>Ekle ve Kurları Çek</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
