import { useEffect, useState } from 'react'
import { Coins, Plus } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { DateField } from '../../components/DateField'

interface Rate {
  id?: number
  currencyCode: string
  rateDate: string
  sellingRate: number
  buyingRate?: number
  effectiveBuying?: number
  effectiveSelling?: number
}

/** bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - TCMB 4'lü kur seti giriş/liste. */
export function ExchangeRatesPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Rate[]>([])
  const [form, setForm] = useState<Rate>({ currencyCode: 'USD', rateDate: new Date().toISOString().slice(0, 10), sellingRate: 0 })
  const [showForm, setShowForm] = useState(false)

  const load = () => apiClient.get<Rate[]>('/api/exchange-rates', { params: { days: 90 } }).then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const save = async () => {
    if (!form.currencyCode.trim() || !form.sellingRate) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Para birimi ve satış kuru zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/exchange-rates', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Kur kaydedildi.' })
      setShowForm(false); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kaydedilemedi' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Ayarlar', 'Döviz Kurları']}
        title="Döviz Kurları (4'lü Set)"
        badge={{ icon: Coins, text: 'Döviz/Efektif · Alış/Satış' }}
        actions={<button className="btn btn-primary" onClick={() => setShowForm((v) => !v)}><Plus size={14} /> Kur Gir</button>}
      />
      {showForm && (
        <div className="card">
          <div className="form-grid-3">
            <label>Para Birimi<input value={form.currencyCode} maxLength={3} onChange={(e) => setForm({ ...form, currencyCode: e.target.value.toUpperCase() })} /></label>
            <label>Tarih<DateField value={form.rateDate} onChange={(e) => setForm({ ...form, rateDate: e.target.value })} /></label>
            <label>Döviz Satış *<input type="number" step="0.0001" value={form.sellingRate} onChange={(e) => setForm({ ...form, sellingRate: Number(e.target.value) })} /></label>
            <label>Döviz Alış<input type="number" step="0.0001" value={form.buyingRate ?? ''} onChange={(e) => setForm({ ...form, buyingRate: e.target.value ? Number(e.target.value) : undefined })} /></label>
            <label>Efektif Alış<input type="number" step="0.0001" value={form.effectiveBuying ?? ''} onChange={(e) => setForm({ ...form, effectiveBuying: e.target.value ? Number(e.target.value) : undefined })} /></label>
            <label>Efektif Satış<input type="number" step="0.0001" value={form.effectiveSelling ?? ''} onChange={(e) => setForm({ ...form, effectiveSelling: e.target.value ? Number(e.target.value) : undefined })} /></label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={save}>Kaydet</button></div>
          </div>
        </div>
      )}
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Tarih</th><th>Döviz</th><th style={{ textAlign: 'right' }}>Döviz Alış</th><th style={{ textAlign: 'right' }}>Döviz Satış</th><th style={{ textAlign: 'right' }}>Efektif Alış</th><th style={{ textAlign: 'right' }}>Efektif Satış</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıt yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>{r.rateDate}</td><td>{r.currencyCode}</td>
                  <td style={{ textAlign: 'right' }}>{r.buyingRate ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{r.sellingRate}</td>
                  <td style={{ textAlign: 'right' }}>{r.effectiveBuying ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{r.effectiveSelling ?? '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
