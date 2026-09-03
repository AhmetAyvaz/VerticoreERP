import { useState } from 'react'
import { Layers, Play } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface GroupPreview { partyId: number; warehouseId: number; deliveryNoteCount: number; deliveryNoteIds: number[] }
interface ResultRow { partyId: number; warehouseId: number; invoiceId?: number; invoiceNumber?: string; deliveryNoteCount: number; error?: string }

const firstOfMonth = () => { const d = new Date(); return new Date(d.getFullYear(), d.getMonth(), 1).toISOString().slice(0, 10) }
const today = () => new Date().toISOString().slice(0, 10)

/** bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) - Dönem Sonu Toplu Faturalama:
 * tarih aralığındaki faturalanmamış satış irsaliyeleri müşteri + depo bazında gruplanır,
 * her grup için tek fatura üretilir. */
export function PeriodEndBulkInvoicePage() {
  const { showNotification } = useNotification()
  const [from, setFrom] = useState(firstOfMonth())
  const [to, setTo] = useState(today())
  const [invoiceDate, setInvoiceDate] = useState(today())
  const [preview, setPreview] = useState<GroupPreview[] | null>(null)
  const [results, setResults] = useState<ResultRow[] | null>(null)
  const [busy, setBusy] = useState(false)

  const doPreview = async () => {
    setBusy(true); setResults(null)
    try {
      const r = await apiClient.get<GroupPreview[]>('/api/sales/bulk-invoicing/preview', { params: { from, to } })
      setPreview(r.data)
      if (r.data.length === 0) showNotification({ type: 'info', title: 'Kayıt Yok', message: 'Bu aralıkta faturalanmamış irsaliye bulunamadı.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Ön izleme başarısız' })
    } finally { setBusy(false) }
  }

  const doRun = async () => {
    setBusy(true)
    try {
      const r = await apiClient.post<ResultRow[]>('/api/sales/bulk-invoicing/run', null, { params: { from, to, invoiceDate } })
      setResults(r.data)
      const ok = r.data.filter((x) => x.invoiceId).length
      const fail = r.data.length - ok
      showNotification({ type: fail ? 'warning' : 'success', title: 'Toplu Faturalama Tamamlandı', message: `${ok} fatura üretildi${fail ? `, ${fail} grup hatalı` : ''}.` })
      setPreview(null)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Toplu faturalama başarısız' })
    } finally { setBusy(false) }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Satış', 'İşlemler', 'Dönem Sonu Toplu Faturalama']}
        title="Dönem Sonu Toplu Faturalama"
        badge={{ icon: Layers, text: 'İrsaliye → cari bazında tek fatura' }}
      />
      <div className="card">
        <div className="form-grid-4">
          <label>Başlangıç<input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
          <label>Bitiş<input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
          <label>Fatura Tarihi<input type="date" value={invoiceDate} onChange={(e) => setInvoiceDate(e.target.value)} /></label>
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.5rem' }}>
            <button className="btn btn-secondary" onClick={doPreview} disabled={busy}>Ön İzleme</button>
            <button className="btn btn-primary" onClick={doRun} disabled={busy || !preview || preview.length === 0}><Play size={14} /> Faturaları Üret</button>
          </div>
        </div>
      </div>

      {preview && preview.length > 0 && (
        <div className="card">
          <h4>Ön İzleme — {preview.length} cari/depo grubu, {preview.reduce((a, g) => a + g.deliveryNoteCount, 0)} irsaliye</h4>
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Cari ID</th><th>Depo ID</th><th style={{ textAlign: 'right' }}>İrsaliye Sayısı</th></tr></thead>
              <tbody>{preview.map((g, i) => (
                <tr key={i}><td>{g.partyId}</td><td>{g.warehouseId}</td><td style={{ textAlign: 'right' }}>{g.deliveryNoteCount}</td></tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      )}

      {results && (
        <div className="card">
          <h4>Sonuç</h4>
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Cari ID</th><th>Depo ID</th><th>Fatura No</th><th style={{ textAlign: 'right' }}>İrsaliye</th><th>Durum</th></tr></thead>
              <tbody>{results.map((r, i) => (
                <tr key={i} className={r.error ? 'row-danger' : undefined}>
                  <td>{r.partyId}</td><td>{r.warehouseId}</td><td>{r.invoiceNumber ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{r.deliveryNoteCount}</td>
                  <td>{r.error ? <span className="status-badge status-rejected">{r.error}</span> : <span className="status-badge status-approved">Üretildi</span>}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  )
}
