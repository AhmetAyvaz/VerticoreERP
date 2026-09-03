import { useEffect, useState } from 'react'
import { Trash2, Plus } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface ScrapDoc {
  id: number
  documentNo: string
  documentDate: string
  reasonCode: string
  vatAdjustment: boolean
  totalCost: number
  totalVatAdjustment: number
  status: string
  notes?: string
}

const REASONS = [
  { v: 'FIRE', l: 'Fire' }, { v: 'CALINTI', l: 'Çalıntı' }, { v: 'BOZULMA', l: 'Bozulma' },
  { v: 'IMHA', l: 'İmha' }, { v: 'SKT_GECTI', l: 'SKT Geçti' },
]

/** bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire / Zayi / İmha Fişi + KDV 30/c düzeltmesi. */
export function StockScrapPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ScrapDoc[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState({
    reasonCode: 'FIRE', referenceDoc: '', vatAdjustment: true, notes: '',
    lines: [{ productId: '' as number | '', quantity: '', vatRate: '20' }],
  })

  const load = () => apiClient.get<ScrapDoc[]>('/api/inventory/scrap').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])

  const save = async () => {
    const items = form.lines.filter((l) => l.productId && Number(l.quantity) > 0)
    if (items.length === 0) {
      showNotification({ type: 'error', title: 'Eksik', message: 'En az bir kalem girin.' })
      return
    }
    try {
      await apiClient.post('/api/inventory/scrap', {
        header: { reasonCode: form.reasonCode, referenceDoc: form.referenceDoc || undefined, vatAdjustment: form.vatAdjustment, notes: form.notes || undefined },
        items: items.map((l) => ({ productId: l.productId, quantity: Number(l.quantity), vatRate: Number(l.vatRate) })),
      })
      showNotification({ type: 'success', title: 'Kesildi', message: 'Fire/zayi fişi + yevmiye oluşturuldu.' })
      setShowForm(false)
      setForm({ ...form, lines: [{ productId: '', quantity: '', vatRate: '20' }] })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Fiş kesilemedi' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Fire / Zayi / İmha']}
        title="Fire / Zayi / İmha Fişi"
        badge={{ icon: Trash2, text: '689.05 / 153 + KDV 30/c' }}
        actions={<button className="btn btn-primary" onClick={() => setShowForm((v) => !v)}><Plus size={14} /> Yeni Fiş</button>}
      />
      {showForm && (
        <div className="card">
          <div className="form-grid-3">
            <label>Neden<select value={form.reasonCode} onChange={(e) => setForm({ ...form, reasonCode: e.target.value })}>{REASONS.map((r) => <option key={r.v} value={r.v}>{r.l}</option>)}</select></label>
            <label>Referans Belge (takdir/imha tutanağı no)<input value={form.referenceDoc} onChange={(e) => setForm({ ...form, referenceDoc: e.target.value })} /></label>
            <label className="field-checkbox">
              <input type="checkbox" checked={form.vatAdjustment} onChange={(e) => setForm({ ...form, vatAdjustment: e.target.checked })} />
              KDV Düzeltmesi (30/c) — belgeli zayi ise işareti kaldırın
            </label>
          </div>
          <table className="items-table">
            <thead><tr><th>Ürün</th><th>Miktar</th><th>KDV %</th></tr></thead>
            <tbody>
              {form.lines.map((l, i) => (
                <tr key={i}>
                  <td style={{ minWidth: '16rem' }}>
                    <SearchableSelect value={l.productId} onChange={(id) => { const n = [...form.lines]; n[i] = { ...l, productId: id }; setForm({ ...form, lines: n }) }}
                      options={products} getId={(p) => p.id ?? 0} getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName ?? ''}`} placeholder="Ürün…" />
                  </td>
                  <td><input type="number" value={l.quantity} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, quantity: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '6rem' }} /></td>
                  <td><input type="number" value={l.vatRate} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, vatRate: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '5rem' }} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          <button className="btn btn-secondary btn-sm" onClick={() => setForm({ ...form, lines: [...form.lines, { productId: '', quantity: '', vatRate: '20' }] })}>+ Satır</button>{' '}
          <button className="btn btn-primary" onClick={save}>Fiş Kes</button>
        </div>
      )}
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>No</th><th>Tarih</th><th>Neden</th><th style={{ textAlign: 'right' }}>Maliyet</th><th style={{ textAlign: 'right' }}>KDV Düzeltme</th><th style={{ textAlign: 'center' }}>Durum</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Fiş yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>{r.documentNo}</td><td>{r.documentDate}</td><td>{r.reasonCode}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalCost)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalVatAdjustment)}</td>
                  <td style={{ textAlign: 'center' }}><span className="status-badge status-approved">{r.status}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
