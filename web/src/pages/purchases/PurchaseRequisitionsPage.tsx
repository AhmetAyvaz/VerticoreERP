import { useEffect, useState } from 'react'
import { ClipboardList, Plus, Send } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Req {
  id: number
  requisitionNo: string
  requestDate: string
  requesterDept?: string
  status: string
  totalEstimate: number
  notes?: string
}
interface Quote {
  id: number
  supplierId: number
  quoteDate: string
  totalAmount: number
  deliveryDays?: number
  paymentTerms?: string
  isSelected: boolean
  notes?: string
}

/** bkz. PROGRESS madde 135 ([TC-SAT-051]) - Satın Alma Talebi / RFQ / Teklif Kıyaslama. */
export function PurchaseRequisitionsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Req[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [sel, setSel] = useState<Req | null>(null)
  const [quotes, setQuotes] = useState<Quote[]>([])
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState({ requesterDept: '', notes: '', lines: [{ description: '', quantity: '1', unit: 'ADET', estimatedUnitPrice: '0' }] })
  const [qf, setQf] = useState({ supplierId: '', totalAmount: '', deliveryDays: '', paymentTerms: '' })

  const load = () => apiClient.get<Req[]>('/api/purchases/requisitions').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
  }, [])

  const openReq = (r: Req) => {
    setSel(r)
    apiClient.get<Quote[]>(`/api/purchases/requisitions/${r.id}/quotes`).then((res) => setQuotes(res.data))
  }

  const save = async () => {
    try {
      await apiClient.post('/api/purchases/requisitions', {
        header: { requesterDept: form.requesterDept, notes: form.notes },
        items: form.lines.filter((l) => l.description.trim()).map((l) => ({
          description: l.description, quantity: Number(l.quantity), unit: l.unit, estimatedUnitPrice: Number(l.estimatedUnitPrice),
        })),
      })
      showNotification({ type: 'success', title: 'Oluşturuldu', message: 'Satın alma talebi oluşturuldu.' })
      setShowForm(false); load()
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'Talep oluşturulamadı' })
    }
  }

  const submit = async (id: number) => {
    try { await apiClient.post(`/api/purchases/requisitions/${id}/submit`); showNotification({ type: 'success', title: 'Gönderildi', message: 'Talep onaya gönderildi.' }); load() }
    catch (err) { const e = err as { response?: { data?: { message?: string } } }; showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Hata' }) }
  }
  const setStatus = async (id: number, status: string) => {
    try { await apiClient.post(`/api/purchases/requisitions/${id}/status`, { status }); load(); if (sel?.id === id) openReq({ ...sel!, status }) }
    catch (err) { const e = err as { response?: { data?: { message?: string } } }; showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Hata' }) }
  }
  const addQuote = async () => {
    if (!sel || !qf.supplierId || !qf.totalAmount) return
    try {
      await apiClient.post(`/api/purchases/requisitions/${sel.id}/quotes`, {
        supplierId: Number(qf.supplierId), totalAmount: Number(qf.totalAmount),
        deliveryDays: qf.deliveryDays ? Number(qf.deliveryDays) : undefined, paymentTerms: qf.paymentTerms || undefined,
      })
      setQf({ supplierId: '', totalAmount: '', deliveryDays: '', paymentTerms: '' })
      openReq(sel); load()
    } catch { showNotification({ type: 'error', title: 'Hata', message: 'Teklif eklenemedi' }) }
  }
  const selectQuote = async (qid: number) => {
    try { await apiClient.post(`/api/purchases/requisitions/quotes/${qid}/select`); if (sel) openReq(sel) }
    catch { showNotification({ type: 'error', title: 'Hata', message: 'Seçilemedi' }) }
  }

  const supplierName = (id: number) => suppliers.find((s) => s.id === id)?.companyName ?? `#${id}`

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma', 'Talep / RFQ']}
        title="Satın Alma Talebi / RFQ / Teklif Kıyaslama"
        badge={{ icon: ClipboardList, text: 'Talep → RFQ → Sipariş' }}
        actions={<button className="btn btn-primary" onClick={() => setShowForm((v) => !v)}><Plus size={14} /> Yeni Talep</button>}
      />

      {showForm && (
        <div className="card">
          <div className="form-grid-2">
            <label>Talep Eden Departman<input value={form.requesterDept} onChange={(e) => setForm({ ...form, requesterDept: e.target.value })} /></label>
            <label>Not<input value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} /></label>
          </div>
          <table className="items-table">
            <thead><tr><th>Açıklama</th><th>Miktar</th><th>Birim</th><th>Tahmini Birim Fiyat</th></tr></thead>
            <tbody>
              {form.lines.map((l, i) => (
                <tr key={i}>
                  <td><input value={l.description} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, description: e.target.value }; setForm({ ...form, lines: n }) }} /></td>
                  <td><input type="number" value={l.quantity} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, quantity: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '5rem' }} /></td>
                  <td><input value={l.unit} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, unit: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '5rem' }} /></td>
                  <td><input type="number" value={l.estimatedUnitPrice} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, estimatedUnitPrice: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '7rem' }} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          <button className="btn btn-secondary btn-sm" onClick={() => setForm({ ...form, lines: [...form.lines, { description: '', quantity: '1', unit: 'ADET', estimatedUnitPrice: '0' }] })}>+ Satır</button>{' '}
          <button className="btn btn-primary" onClick={save}>Kaydet</button>
        </div>
      )}

      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>No</th><th>Tarih</th><th>Departman</th><th style={{ textAlign: 'right' }}>Tahmini Tutar</th><th style={{ textAlign: 'center' }}>Durum</th><th className="no-print"></th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Talep yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id} onClick={() => openReq(r)} style={{ cursor: 'pointer', background: sel?.id === r.id ? 'var(--color-bg-hover, #f1f5f9)' : undefined }}>
                  <td>{r.requisitionNo}</td><td>{r.requestDate}</td><td>{r.requesterDept ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalEstimate)}</td>
                  <td style={{ textAlign: 'center' }}><span className="status-badge">{r.status}</span></td>
                  <td className="no-print" onClick={(e) => e.stopPropagation()} style={{ textAlign: 'center' }}>
                    {r.status === 'DRAFT' && <button className="btn btn-secondary btn-sm" onClick={() => submit(r.id)}><Send size={13} /> Onaya Gönder</button>}
                    {r.status === 'PENDING' && <button className="btn btn-primary btn-sm" onClick={() => setStatus(r.id, 'APPROVED')}>Onayla</button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {sel && (
        <div className="card">
          <h4>{sel.requisitionNo} — Teklif Kıyaslama</h4>
          <div className="form-grid-3" style={{ marginBottom: '0.5rem' }}>
            <label>Tedarikçi<select value={qf.supplierId} onChange={(e) => setQf({ ...qf, supplierId: e.target.value })}><option value="">Seç…</option>{suppliers.map((s) => <option key={s.id} value={s.id}>{s.companyName}</option>)}</select></label>
            <label>Toplam Tutar<input type="number" value={qf.totalAmount} onChange={(e) => setQf({ ...qf, totalAmount: e.target.value })} /></label>
            <label>Teslim (gün)<input type="number" value={qf.deliveryDays} onChange={(e) => setQf({ ...qf, deliveryDays: e.target.value })} /></label>
            <label>Ödeme Koşulu<input value={qf.paymentTerms} onChange={(e) => setQf({ ...qf, paymentTerms: e.target.value })} /></label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-secondary" onClick={addQuote}>Teklif Ekle</button></div>
          </div>
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Tedarikçi</th><th>Tarih</th><th style={{ textAlign: 'right' }}>Toplam</th><th style={{ textAlign: 'right' }}>Teslim</th><th>Ödeme</th><th className="no-print"></th></tr></thead>
              <tbody>
                {quotes.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Teklif yok.</td></tr>}
                {quotes.map((q, i) => (
                  <tr key={q.id} className={q.isSelected ? 'row-success' : i === 0 ? 'row-highlight' : undefined}>
                    <td>{supplierName(q.supplierId)}{i === 0 && !q.isSelected ? ' (en düşük)' : ''}</td>
                    <td>{q.quoteDate}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(q.totalAmount)}</td>
                    <td style={{ textAlign: 'right' }}>{q.deliveryDays ?? '-'}</td>
                    <td>{q.paymentTerms ?? '-'}</td>
                    <td className="no-print" style={{ textAlign: 'center' }}>
                      {q.isSelected ? <span className="status-badge status-approved">SEÇİLDİ</span> : <button className="btn btn-primary btn-sm" onClick={() => selectQuote(q.id)}>Seç</button>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  )
}
