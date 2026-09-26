import { useEffect, useState } from 'react'
import { CalendarClock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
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

  const columns: ColumnDef<Term>[] = [
    { key: 'code', header: 'Kod', accessor: (r) => r.code, filterType: 'text' },
    { key: 'name', header: 'Ad', accessor: (r) => r.name, filterType: 'text' },
    { key: 'termDays', header: 'Vade (gün)', accessor: (r) => r.termDays, filterType: 'numberRange' },
    { key: 'promptDiscountPct', header: 'Erken İsk. %', accessor: (r) => r.promptDiscountPct, filterType: 'numberRange' },
    { key: 'lateInterestMonthlyPct', header: 'Aylık Vade Farkı %', accessor: (r) => r.lateInterestMonthlyPct, filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Tanımlamalar', 'Ödeme Koşulları']}
        title="Ödeme Koşulları"
        badge={{ icon: CalendarClock, text: 'Vade / İskonto / Vade Farkı' }}
        actions={<button type="button" className="btn btn-primary" onClick={() => { setForm(empty); setShowForm(true) }}>+ Yeni Ödeme Koşulu Ekle</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id ?? r.code}
        searchPlaceholder="Ödeme koşulu ara..."
        storageKey="table_payment_terms_v1"
        emptyMessage="Tanım yok."
      />
      {showForm && (
        <Modal title="Yeni Ödeme Koşulu" onClose={() => setShowForm(false)}>
          <div className="form-grid-2">
            <label>Kod *<input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} /></label>
            <label>Ad *<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
            <label>Vade (gün)<input type="number" value={form.termDays} onChange={(e) => setForm({ ...form, termDays: Number(e.target.value) })} /></label>
            <label>Erken Ödeme İskontosu (%)<input type="number" step="0.001" value={form.promptDiscountPct} onChange={(e) => setForm({ ...form, promptDiscountPct: Number(e.target.value) })} /></label>
            <label>Aylık Vade Farkı (%)<input type="number" step="0.001" value={form.lateInterestMonthlyPct} onChange={(e) => setForm({ ...form, lateInterestMonthlyPct: Number(e.target.value) })} /></label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowForm(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={save}>Kaydet</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
