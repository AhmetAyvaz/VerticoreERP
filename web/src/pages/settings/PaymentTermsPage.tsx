import { useEffect, useState } from 'react'
import { CalendarClock, Plus, Trash2 } from 'lucide-react'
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

/** bkz. Faz S / S1b - ödeme planı satırı: PERCENT (%), FIXED (tutar), REMAINDER (kalan); vade = fatura tarihi veya ay sonu + gün. */
interface PlanLine {
  lineType: 'PERCENT' | 'FIXED' | 'REMAINDER'
  lineValue: number | null
  offsetType: 'DAYS' | 'MONTH_END'
  offsetDays: number
}

const empty: Term = { code: '', name: '', termDays: 0, promptDiscountPct: 0, lateInterestMonthlyPct: 0, isActive: true }

const LINE_TYPES = { PERCENT: 'Yüzde (%)', FIXED: 'Sabit tutar', REMAINDER: 'Kalan' }
const OFFSET_TYPES = { DAYS: 'Fatura tarihinden itibaren gün', MONTH_END: 'Ay sonundan itibaren gün' }

/** bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - Ödeme Koşulları: vade günü + erken ödeme iskontosu + vade farkı. */
export function PaymentTermsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Term[]>([])
  const [form, setForm] = useState<Term>(empty)
  const [showForm, setShowForm] = useState(false)
  const [lines, setLines] = useState<PlanLine[]>([])

  const load = () => apiClient.get<Term[]>('/api/settings/payment-terms').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
  }

  const edit = (t: Term) => {
    setForm(t)
    setLines([])
    setShowForm(true)
    apiClient.get<PlanLine[]>(`/api/settings/payment-terms/${t.id}/lines`).then((r) => setLines(r.data))
  }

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
      fail(err)
    }
  }

  const saveLines = async () => {
    try {
      const r = await apiClient.put<PlanLine[]>(`/api/settings/payment-terms/${form.id}/lines`, lines)
      setLines(r.data)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Ödeme planı kaydedildi.' })
    } catch (err) {
      fail(err)
    }
  }

  const setLine = (i: number, patch: Partial<PlanLine>) => setLines((p) => p.map((l, j) => (j === i ? { ...l, ...patch } : l)))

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
        actions={<button type="button" className="btn btn-primary" onClick={() => { setForm(empty); setLines([]); setShowForm(true) }}>+ Yeni Ödeme Koşulu Ekle</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id ?? r.code}
        onEdit={edit}
        searchPlaceholder="Ödeme koşulu ara..."
        storageKey="table_payment_terms_v1"
        emptyMessage="Tanım yok."
      />
      {showForm && (
        <Modal title={form.id ? 'Ödeme Koşulu' : 'Yeni Ödeme Koşulu'} onClose={() => setShowForm(false)}>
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

          {form.id && (
            <div>
              <h4>Ödeme Planı (taksitler)</h4>
              <p>Satır eklemezseniz yukarıdaki vade günüyle tek vadeli sayılır. Plan Kalan satırıyla bitmeli ya da yalnız yüzde satırlarından oluşup toplamı %100 olmalıdır.</p>
              {lines.map((l, i) => (
                <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
                  <select value={l.lineType} onChange={(e) => setLine(i, { lineType: e.target.value as PlanLine['lineType'], lineValue: e.target.value === 'REMAINDER' ? null : l.lineValue })}>
                    {Object.entries(LINE_TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                  </select>
                  {l.lineType !== 'REMAINDER' && (
                    <input type="number" step="0.01" style={{ width: 110 }} value={l.lineValue ?? ''} onChange={(e) => setLine(i, { lineValue: e.target.value === '' ? null : Number(e.target.value) })} />
                  )}
                  <select value={l.offsetType} onChange={(e) => setLine(i, { offsetType: e.target.value as PlanLine['offsetType'] })}>
                    {Object.entries(OFFSET_TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                  </select>
                  <input type="number" min={0} style={{ width: 80 }} value={l.offsetDays} onChange={(e) => setLine(i, { offsetDays: Number(e.target.value) })} />
                  <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => setLines((p) => p.filter((_, j) => j !== i))}><Trash2 size={14} /></button>
                </div>
              ))}
              <div style={{ display: 'flex', gap: 8 }}>
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => setLines((p) => [...p, { lineType: 'PERCENT', lineValue: null, offsetType: 'DAYS', offsetDays: 0 }])}>
                  <Plus size={14} /> Satır Ekle
                </button>
                <button type="button" className="btn btn-primary btn-sm" onClick={saveLines}>Planı Kaydet</button>
              </div>
            </div>
          )}
        </Modal>
      )}
    </div>
  )
}
