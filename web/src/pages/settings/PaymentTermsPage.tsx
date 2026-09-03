import { useEffect, useState } from 'react'
import { CalendarClock, Plus } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface Term {
  id?: number
  code: string
  name: string
  termDays: number
  promptDiscountPct: number
  lateInterestMonthlyPct: number
  isActive: boolean
}

const empty: Term = { code: '', name: '', termDays: 0, promptDiscountPct: 0, lateInterestMonthlyPct: 0, isActive: true }

/** bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - Ödeme Koşulları: vade günü + erken ödeme iskontosu + vade farkı. */
export function PaymentTermsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Term[]>([])
  const [form, setForm] = useState<Term>(empty)
  const [showForm, setShowForm] = useState(false)

  const load = () => apiClient.get<Term[]>('/api/settings/payment-terms').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const save = async () => {
    if (!form.code.trim() || !form.name.trim()) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Kod ve ad zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/settings/payment-terms', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Ödeme koşulu kaydedildi.' })
      setShowForm(false); setForm(empty); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Ayarlar', 'Ödeme Koşulları']}
        title="Ödeme Koşulları"
        badge={{ icon: CalendarClock, text: 'Vade / İskonto / Vade Farkı' }}
        actions={<button className="btn btn-primary" onClick={() => { setForm(empty); setShowForm((v) => !v) }}><Plus size={14} /> Yeni</button>}
      />
      {showForm && (
        <div className="card">
          <div className="form-grid-3">
            <label>Kod *<input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} /></label>
            <label>Ad *<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
            <label>Vade (gün)<input type="number" value={form.termDays} onChange={(e) => setForm({ ...form, termDays: Number(e.target.value) })} /></label>
            <label>Erken Ödeme İskontosu (%)<input type="number" step="0.001" value={form.promptDiscountPct} onChange={(e) => setForm({ ...form, promptDiscountPct: Number(e.target.value) })} /></label>
            <label>Aylık Vade Farkı (%)<input type="number" step="0.001" value={form.lateInterestMonthlyPct} onChange={(e) => setForm({ ...form, lateInterestMonthlyPct: Number(e.target.value) })} /></label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={save}>Kaydet</button></div>
          </div>
        </div>
      )}
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Kod</th><th>Ad</th><th style={{ textAlign: 'right' }}>Vade (gün)</th><th style={{ textAlign: 'right' }}>Erken İsk. %</th><th style={{ textAlign: 'right' }}>Vade Farkı %/ay</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Tanım yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>{r.code}</td><td>{r.name}</td>
                  <td style={{ textAlign: 'right' }}>{r.termDays}</td>
                  <td style={{ textAlign: 'right' }}>{r.promptDiscountPct}</td>
                  <td style={{ textAlign: 'right' }}>{r.lateInterestMonthlyPct}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
