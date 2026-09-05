import { useState } from 'react'
import { ChevronDown, ChevronRight, Play, RefreshCw } from 'lucide-react'
import { apiClient } from '../../api/client'
import { Drawer } from '../../components/Drawer'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface NoteRef { id: number; number: string; estimatedTotal: number }
interface GroupPreview {
  partyId: number; partyName: string; partyCode?: string
  warehouseId: number; warehouseName: string; warehouseCode?: string
  deliveryNoteCount: number; estimatedTotal: number; notes: NoteRef[]
}
interface ResultRow {
  partyId: number; partyName: string; warehouseId: number; warehouseName: string
  invoiceId?: number; invoiceNumber?: string; deliveryNoteCount: number; error?: string
}

const firstOfMonth = () => { const d = new Date(); return new Date(d.getFullYear(), d.getMonth(), 1).toISOString().slice(0, 10) }
const today = () => new Date().toISOString().slice(0, 10)
const money = (n: number) => `${formatMoney(n)} TL`
const groupKey = (g: { partyId: number; warehouseId: number }) => `${g.partyId}-${g.warehouseId}`
const partyLabel = (name: string, code?: string) => (code ? `${name} (${code})` : name)

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) + madde 136 MODÜL 1 - Dönem Sonu Toplu
 * Faturalama. İrsaliye Listesi > İşlemler dropdown'ından açılan slide-over Drawer. Çözümlenmiş
 * cari/depo isim+kod (ham ID gösterilmez), checkbox çoklu seçim, accordion irsaliye detayı.
 */
export function PeriodEndBulkInvoiceDrawer({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const { showNotification } = useNotification()
  const [from, setFrom] = useState(firstOfMonth())
  const [to, setTo] = useState(today())
  const [invoiceDate, setInvoiceDate] = useState(today())
  const [preview, setPreview] = useState<GroupPreview[] | null>(null)
  const [results, setResults] = useState<ResultRow[] | null>(null)
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [expanded, setExpanded] = useState<Set<string>>(new Set())
  const [busy, setBusy] = useState(false)

  const doPreview = async () => {
    setBusy(true); setResults(null)
    try {
      const r = await apiClient.get<GroupPreview[]>('/api/sales/bulk-invoicing/preview', { params: { from, to } })
      setPreview(r.data)
      setSelected(new Set(r.data.map(groupKey)))
      if (r.data.length === 0) showNotification({ type: 'info', title: 'Kayıt Yok', message: 'Bu aralıkta faturalanmamış irsaliye bulunamadı.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Ön izleme başarısız' })
    } finally { setBusy(false) }
  }

  const doRun = async () => {
    if (!preview) return
    const groups = preview.filter((g) => selected.has(groupKey(g))).map((g) => ({ partyId: g.partyId, warehouseId: g.warehouseId }))
    if (groups.length === 0) { showNotification({ type: 'warning', title: 'Seçim Yok', message: 'En az bir cari/depo grubu seçin.' }); return }
    setBusy(true)
    try {
      const r = await apiClient.post<ResultRow[]>('/api/sales/bulk-invoicing/run', { from, to, invoiceDate, groups })
      setResults(r.data)
      const ok = r.data.filter((x) => x.invoiceId).length
      const fail = r.data.length - ok
      showNotification({ type: fail ? 'warning' : 'success', title: 'Toplu Faturalama Tamamlandı', message: `${ok} fatura üretildi${fail ? `, ${fail} grup hatalı` : ''}.` })
      setPreview(null)
      onDone()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Toplu faturalama başarısız' })
    } finally { setBusy(false) }
  }

  const toggleSel = (k: string) => setSelected((s) => { const n = new Set(s); n.has(k) ? n.delete(k) : n.add(k); return n })
  const toggleExp = (k: string) => setExpanded((s) => { const n = new Set(s); n.has(k) ? n.delete(k) : n.add(k); return n })

  const selectedGroups = preview?.filter((g) => selected.has(groupKey(g))) ?? []
  const grandTotal = selectedGroups.reduce((a, g) => a + g.estimatedTotal, 0)
  const noteCount = selectedGroups.reduce((a, g) => a + g.deliveryNoteCount, 0)

  return (
    <Drawer
      title="Dönem Sonu Toplu Faturalama"
      onClose={onClose}
      width="1100px"
      headerActions={
        <span className="status-badge" style={{ background: '#4f46e5', color: '#fff' }}>
          📊 {selectedGroups.length} Cari / Depo Grubu | {noteCount} İrsaliye Seçili
        </span>
      }
    >
      <div className="report-toolbar">
        <label>Başlangıç<DateField value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label>Bitiş<DateField value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <label>Fatura Tarihi<DateField value={invoiceDate} onChange={(e) => setInvoiceDate(e.target.value)} /></label>
        <button className="btn btn-secondary" onClick={doPreview} disabled={busy}><RefreshCw size={14} /> Ön İzlemeyi Yenile</button>
        <button className="btn btn-primary" onClick={doRun} disabled={busy || !preview || selectedGroups.length === 0}><Play size={14} /> Faturaları Üret</button>
      </div>

      {preview && preview.length > 0 && (
        <div className="card">
          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr>
                  <th style={{ width: '2rem' }} />
                  <th style={{ width: '2rem' }} />
                  <th>Cari</th>
                  <th>Depo</th>
                  <th style={{ textAlign: 'right' }}>İrsaliye</th>
                  <th style={{ textAlign: 'right' }}>Tahmini Tutar</th>
                </tr>
              </thead>
              <tbody>
                {preview.map((g) => {
                  const k = groupKey(g)
                  return (
                    <>
                      <tr key={k}>
                        <td><input type="checkbox" checked={selected.has(k)} onChange={() => toggleSel(k)} /></td>
                        <td>
                          <button className="btn btn-ghost btn-sm" onClick={() => toggleExp(k)}>
                            {expanded.has(k) ? <ChevronDown size={14} /> : <ChevronRight size={14} />}
                          </button>
                        </td>
                        <td>{partyLabel(g.partyName, g.partyCode)}</td>
                        <td>{partyLabel(g.warehouseName, g.warehouseCode)}</td>
                        <td style={{ textAlign: 'right' }}>{g.deliveryNoteCount}</td>
                        <td style={{ textAlign: 'right' }}>{money(g.estimatedTotal)}</td>
                      </tr>
                      {expanded.has(k) && (
                        <tr key={`${k}-x`}>
                          <td colSpan={6} style={{ background: 'var(--color-bg-subtle, #f8fafc)' }}>
                            <table className="items-table" style={{ margin: 0 }}>
                              <tbody>
                                {g.notes.map((n) => (
                                  <tr key={n.id}>
                                    <td>{n.number}</td>
                                    <td style={{ textAlign: 'right' }}>{money(n.estimatedTotal)}</td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          </td>
                        </tr>
                      )}
                    </>
                  )
                })}
              </tbody>
              <tfoot>
                <tr>
                  <td colSpan={4} style={{ textAlign: 'right', fontWeight: 600 }}>Seçili Genel Toplam</td>
                  <td style={{ textAlign: 'right', fontWeight: 600 }}>{noteCount}</td>
                  <td style={{ textAlign: 'right', fontWeight: 600 }}>{money(grandTotal)}</td>
                </tr>
              </tfoot>
            </table>
          </div>
        </div>
      )}

      {results && (
        <div className="card">
          <h4>Sonuç</h4>
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Cari</th><th>Depo</th><th>Fatura No</th><th style={{ textAlign: 'right' }}>İrsaliye</th><th>Durum</th></tr></thead>
              <tbody>{results.map((r, i) => (
                <tr key={i} className={r.error ? 'row-danger' : undefined}>
                  <td>{r.partyName}</td><td>{r.warehouseName}</td><td>{r.invoiceNumber ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{r.deliveryNoteCount}</td>
                  <td>{r.error ? <span className="status-badge status-rejected">{r.error}</span> : <span className="status-badge status-approved">Üretildi</span>}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      )}
    </Drawer>
  )
}
