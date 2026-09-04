import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ChevronDown, ChevronRight, ClipboardList, FileSignature, Plus, Send, Table2, Trophy, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Product, PurchaseComparisonMatrix, Supplier } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { Modal } from '../../components/Modal'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { OfferListPage } from '../offers/OfferListPage'

interface ReqItem { id?: number; productId?: number; description?: string; quantity: number; unit?: string; estimatedUnitPrice?: number }
interface Req { id: number; requisitionNo: string; requestDate: string; requesterDept?: string; priority: string; status: string; totalEstimate: number; notes?: string }

const money = (n?: number) => `${formatMoney(n ?? 0)} TL`
const STATUS_LABEL: Record<string, string> = {
  DRAFT: 'Taslak', PENDING: 'Onay Bekliyor', APPROVED: 'Onaylandı', RFQ_SENT: 'Teklif Aşamasında',
  COMPARING: 'Kıyaslamada', COMPLETED: 'Tamamlandı', CANCELLED: 'İptal',
}
const PRIORITY_LABEL: Record<string, string> = { ACIL: 'Acil', NORMAL: 'Normal', DUSUK: 'Düşük' }
const PRIORITY_BADGE: Record<string, string> = { ACIL: 'status-badge-red', NORMAL: 'status-badge-blue', DUSUK: 'status-badge-gray' }
const EVAL_LABEL: Record<string, string> = { CHEAP: '🟢 En Ucuz', BALANCED: '🟡 Dengeli Fiyat', EXPENSIVE: '🔴 Yüksek Fiyat' }

type Tab = 'req' | 'offers' | 'matrix'

/**
 * bkz. PROGRESS madde 136 MODÜL 3 - Satın Alma Talep & Teklif Yönetimi Konsolu.
 * 3 sekme: İç Talepler / Tedarikçi Teklifleri (mevcut olgun PurchaseOffer listesi) / Kıyaslama Matrisi.
 */
export function PurchaseRequestsOffersConsolePage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [tab, setTab] = useState<Tab>('req')
  const [rows, setRows] = useState<Req[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [expanded, setExpanded] = useState<number | null>(null)
  const [items, setItems] = useState<Record<number, ReqItem[]>>({})
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState<{ requesterDept: string; priority: string; notes: string; lines: ReqItem[] }>({
    requesterDept: '', priority: 'NORMAL', notes: '', lines: [{ quantity: 1, unit: 'ADET', estimatedUnitPrice: 0 }],
  })
  const [rfqReq, setRfqReq] = useState<Req | null>(null)
  const [matrixReqId, setMatrixReqId] = useState<number | ''>('')
  const [matrix, setMatrix] = useState<PurchaseComparisonMatrix | null>(null)

  const load = () => apiClient.get<Req[]>('/api/purchases/requisitions').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
  }, [])

  const loadItems = (id: number) => {
    if (items[id]) return
    apiClient.get<ReqItem[]>(`/api/purchases/requisitions/${id}/items`).then((r) => setItems((m) => ({ ...m, [id]: r.data })))
  }
  const toggleRow = (id: number) => { setExpanded((e) => (e === id ? null : id)); loadItems(id) }

  const saveReq = async () => {
    const lines = form.lines.filter((l) => l.productId || (l.description ?? '').trim())
    if (lines.length === 0) { showNotification({ type: 'error', title: 'Eksik', message: 'En az bir kalem girin.' }); return }
    try {
      await apiClient.post('/api/purchases/requisitions', {
        header: { requesterDept: form.requesterDept, priority: form.priority, notes: form.notes },
        items: lines.map((l) => ({ productId: l.productId, description: l.description, quantity: Number(l.quantity), unit: l.unit, estimatedUnitPrice: Number(l.estimatedUnitPrice) || 0 })),
      })
      showNotification({ type: 'success', title: 'Oluşturuldu', message: 'Satın alma talebi oluşturuldu.' })
      setShowForm(false); setForm({ requesterDept: '', priority: 'NORMAL', notes: '', lines: [{ quantity: 1, unit: 'ADET', estimatedUnitPrice: 0 }] }); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Talep oluşturulamadı' })
    }
  }

  const act = async (id: number, path: string, label: string) => {
    try {
      await apiClient.post(`/api/purchases/requisitions/${id}/${path}`, path === 'status' ? { status: 'APPROVED' } : undefined)
      showNotification({ type: 'success', title: label, message: `${label} tamamlandı.` }); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'İşlem başarısız' })
    }
  }

  const loadMatrix = (id: number | '') => {
    setMatrixReqId(id); setMatrix(null)
    if (id === '') return
    apiClient.get<PurchaseComparisonMatrix>(`/api/purchases/requisitions/${id}/comparison`).then((r) => setMatrix(r.data))
  }

  const selectAndOrder = async (offerId: number) => {
    try {
      const r = await apiClient.post<{ id: number }>(`/api/purchases/requisitions/offers/${offerId}/select-and-order`, {})
      showNotification({ type: 'success', title: 'Siparişe Dönüştürüldü', message: `Satın alma siparişi oluşturuldu (#${r.data.id}).` })
      navigate(`/purchases/orders/${r.data.id}`)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Sipariş oluşturulamadı' })
    }
  }

  const counts = {
    draft: rows.filter((r) => r.status === 'DRAFT').length,
    pending: rows.filter((r) => r.status === 'PENDING').length,
    rfq: rows.filter((r) => r.status === 'RFQ_SENT' || r.status === 'COMPARING').length,
    done: rows.filter((r) => r.status === 'COMPLETED').length,
  }
  const matrixReqs = rows.filter((r) => ['APPROVED', 'RFQ_SENT', 'COMPARING'].includes(r.status))

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma', 'İşlemler', 'Talep & Teklif Yönetimi']}
        title="Satın Alma Talep & Teklif Yönetimi"
        badge={{ icon: ClipboardList, text: `${counts.draft} Taslak · ${counts.pending} Onayda · ${counts.rfq} RFQ · ${counts.done} Tamamlandı` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button className="btn btn-secondary" onClick={() => { setTab('req'); setShowForm(true) }}><Plus size={14} /> Yeni Talep Oluştur</button>
            <button className="btn btn-primary" onClick={() => navigate('/purchases/offers/new')}><Plus size={14} /> Teklif Gir</button>
          </div>
        }
      />

      <div className="card" style={{ paddingBottom: 0 }}>
        <div style={{ display: 'flex', gap: '0.5rem' }}>
          <button className={`btn btn-sm ${tab === 'req' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('req')}><ClipboardList size={14} /> İç Talepler</button>
          <button className={`btn btn-sm ${tab === 'offers' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('offers')}><FileSignature size={14} /> Tedarikçi Teklifleri</button>
          <button className={`btn btn-sm ${tab === 'matrix' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('matrix')}><Table2 size={14} /> Teklif Kıyaslama Matrisi</button>
        </div>
      </div>

      {tab === 'req' && (
        <>
          {showForm && (
            <div className="card">
              <div className="form-grid-3">
                <label>Talep Eden Departman<input value={form.requesterDept} onChange={(e) => setForm({ ...form, requesterDept: e.target.value })} /></label>
                <label>Öncelik
                  <select value={form.priority} onChange={(e) => setForm({ ...form, priority: e.target.value })}>
                    <option value="ACIL">Acil</option><option value="NORMAL">Normal</option><option value="DUSUK">Düşük</option>
                  </select>
                </label>
                <label>Not<input value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} /></label>
              </div>
              <table className="items-table">
                <thead><tr><th>Ürün</th><th>Açıklama</th><th>Miktar</th><th>Birim</th><th>Tahmini Birim Fiyat</th></tr></thead>
                <tbody>
                  {form.lines.map((l, i) => (
                    <tr key={i}>
                      <td style={{ minWidth: 200 }}>
                        <SearchableSelect<Product>
                          value={l.productId} options={products} getId={(p) => p.id!} getLabel={(p) => `${p.productName} (${p.stockCode})`}
                          onChange={(id) => { const n = [...form.lines]; n[i] = { ...l, productId: id }; setForm({ ...form, lines: n }) }}
                          placeholder="Ürün seç (RFQ için gerekli)…"
                        />
                      </td>
                      <td><input value={l.description ?? ''} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, description: e.target.value }; setForm({ ...form, lines: n }) }} /></td>
                      <td><input type="number" value={l.quantity} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, quantity: Number(e.target.value) }; setForm({ ...form, lines: n }) }} style={{ width: '5rem' }} /></td>
                      <td><input value={l.unit ?? ''} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, unit: e.target.value }; setForm({ ...form, lines: n }) }} style={{ width: '5rem' }} /></td>
                      <td><input type="number" value={l.estimatedUnitPrice ?? 0} onChange={(e) => { const n = [...form.lines]; n[i] = { ...l, estimatedUnitPrice: Number(e.target.value) }; setForm({ ...form, lines: n }) }} style={{ width: '7rem' }} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <button className="btn btn-secondary btn-sm" onClick={() => setForm({ ...form, lines: [...form.lines, { quantity: 1, unit: 'ADET', estimatedUnitPrice: 0 }] })}>+ Satır</button>{' '}
              <button className="btn btn-primary" onClick={saveReq}>Kaydet</button>{' '}
              <button className="btn btn-ghost" onClick={() => setShowForm(false)}>Vazgeç</button>
            </div>
          )}

          <div className="card">
            <div className="report-table-scroll">
              <table className="items-table">
                <thead><tr><th /><th>Talep No</th><th>Tarih</th><th>Talep Eden</th><th>Öncelik</th><th style={{ textAlign: 'right' }}>Tahmini Tutar</th><th style={{ textAlign: 'center' }}>Durum</th><th className="no-print" /></tr></thead>
                <tbody>
                  {rows.length === 0 && <tr><td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Talep yok.</td></tr>}
                  {rows.map((r) => (
                    <>
                      <tr key={r.id} style={{ cursor: 'pointer' }} onClick={() => toggleRow(r.id)}>
                        <td>{expanded === r.id ? <ChevronDown size={13} /> : <ChevronRight size={13} />}</td>
                        <td>{r.requisitionNo}</td><td>{r.requestDate}</td><td>{r.requesterDept ?? '-'}</td>
                        <td><span className={`status-badge ${PRIORITY_BADGE[r.priority] ?? 'status-badge-gray'}`}>{PRIORITY_LABEL[r.priority] ?? r.priority}</span></td>
                        <td style={{ textAlign: 'right' }}>{money(r.totalEstimate)}</td>
                        <td style={{ textAlign: 'center' }}><span className="status-badge">{STATUS_LABEL[r.status] ?? r.status}</span></td>
                        <td className="no-print" onClick={(e) => e.stopPropagation()} style={{ textAlign: 'center', whiteSpace: 'nowrap' }}>
                          {r.status === 'DRAFT' && <button className="btn btn-secondary btn-sm" onClick={() => act(r.id, 'submit', 'Onaya Gönderildi')}><Send size={13} /> Onaya Gönder</button>}
                          {r.status === 'PENDING' && <button className="btn btn-primary btn-sm" onClick={() => act(r.id, 'status', 'Onaylandı')}>Onayla</button>}
                          {['APPROVED', 'RFQ_SENT'].includes(r.status) && <button className="btn btn-secondary btn-sm" onClick={() => setRfqReq(r)}><Send size={13} /> RFQ Gönder</button>}
                        </td>
                      </tr>
                      {expanded === r.id && (
                        <tr key={`${r.id}-x`}>
                          <td colSpan={8} style={{ background: 'var(--color-bg-subtle, #f8fafc)' }}>
                            <table className="items-table" style={{ margin: 0 }}>
                              <thead><tr><th>Ürün / Açıklama</th><th>Miktar</th><th>Birim</th><th>Tahmini Birim Fiyat</th></tr></thead>
                              <tbody>
                                {(items[r.id] ?? []).map((it, i) => (
                                  <tr key={i}>
                                    <td>{it.productId ? (products.find((p) => p.id === it.productId)?.productName ?? `Ürün #${it.productId}`) : (it.description ?? '-')}</td>
                                    <td>{it.quantity}</td><td>{it.unit ?? '-'}</td><td>{money(it.estimatedUnitPrice)}</td>
                                  </tr>
                                ))}
                                {(items[r.id] ?? []).length === 0 && <tr><td colSpan={4} className="form-hint">Kalem yok.</td></tr>}
                              </tbody>
                            </table>
                          </td>
                        </tr>
                      )}
                    </>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {tab === 'offers' && <div className="card"><OfferListPage kind="PURCHASE" embedded /></div>}

      {tab === 'matrix' && (
        <div className="card">
          <label style={{ maxWidth: '28rem', display: 'block' }}>Talep Seç
            <select value={matrixReqId} onChange={(e) => loadMatrix(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seç…</option>
              {matrixReqs.map((r) => <option key={r.id} value={r.id}>{r.requisitionNo} — {STATUS_LABEL[r.status] ?? r.status}</option>)}
            </select>
          </label>
          {matrix && matrix.offers.length === 0 && <p className="form-hint">Bu talep için henüz teklif yok. "RFQ Gönder" ile tedarikçilere teklif oluşturun.</p>}
          {matrix && matrix.offers.length > 0 && (
            <div className="report-table-scroll" style={{ marginTop: '0.5rem' }}>
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Kalem</th>
                    {matrix.offers.map((o) => (
                      <th key={o.offerId} style={{ textAlign: 'right' }}>
                        {o.supplierName}{o.supplierCode ? ` (${o.supplierCode})` : ''}<br />
                        <span className="form-hint">{o.offerNumber}</span>
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {matrix.items.map((it) => (
                    <tr key={it.key}>
                      <td>{it.label} <span className="form-hint">× {it.quantity} {it.unit ?? ''}</span></td>
                      {matrix.offers.map((o) => (
                        <td key={o.offerId} style={{ textAlign: 'right' }}>
                          {o.lines[it.key] ? money(o.lines[it.key].lineTotal) : '-'}
                          {o.lines[it.key]?.unitPrice != null && <div className="form-hint">@{formatMoney(o.lines[it.key].unitPrice!)}</div>}
                        </td>
                      ))}
                    </tr>
                  ))}
                  <tr>
                    <td><strong>Toplam Net</strong></td>
                    {matrix.offers.map((o) => (
                      <td key={o.offerId} style={{ textAlign: 'right' }}>
                        <strong className={o.lowestPrice ? 'text-success' : undefined}>
                          {o.lowestPrice && <Trophy size={13} />} {money(o.grandTotal)}
                        </strong>
                      </td>
                    ))}
                  </tr>
                  <tr>
                    <td>Ödeme Vadesi</td>
                    {matrix.offers.map((o) => <td key={o.offerId} style={{ textAlign: 'right' }}>{o.paymentType ?? '-'}</td>)}
                  </tr>
                  <tr>
                    <td>Teslim Süresi</td>
                    {matrix.offers.map((o) => (
                      <td key={o.offerId} style={{ textAlign: 'right' }} className={o.fastestDelivery ? 'text-info' : undefined}>
                        {o.fastestDelivery && <Zap size={13} />} {o.deliveryDays != null ? `${o.deliveryDays} gün` : '-'}
                      </td>
                    ))}
                  </tr>
                  <tr>
                    <td>Sistem Değerlendirmesi</td>
                    {matrix.offers.map((o) => <td key={o.offerId} style={{ textAlign: 'right' }}>{EVAL_LABEL[o.evaluation]}</td>)}
                  </tr>
                  <tr>
                    <td />
                    {matrix.offers.map((o) => (
                      <td key={o.offerId} style={{ textAlign: 'right' }}>
                        {o.convertedOrderId ? (
                          <span className="status-badge" style={{ background: '#7c3aed', color: '#fff', cursor: 'pointer' }} onClick={() => navigate(`/purchases/orders/${o.convertedOrderId}`)}>
                            {o.convertedOrderNumber ?? `SAS-${o.convertedOrderId}`}
                          </span>
                        ) : (
                          <button className="btn btn-primary btn-sm" onClick={() => selectAndOrder(o.offerId)}>Seç & Sipariş Et</button>
                        )}
                      </td>
                    ))}
                  </tr>
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {rfqReq && (
        <RfqModal req={rfqReq} suppliers={suppliers} onClose={() => setRfqReq(null)} onDone={() => { setRfqReq(null); load() }} />
      )}
    </div>
  )
}

function RfqModal({ req, suppliers, onClose, onDone }: { req: Req; suppliers: Supplier[]; onClose: () => void; onDone: () => void }) {
  const { showNotification } = useNotification()
  const [selected, setSelected] = useState<Set<number>>(new Set())
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    if (selected.size === 0) { showNotification({ type: 'warning', title: 'Seçim Yok', message: 'En az bir tedarikçi seçin.' }); return }
    setSaving(true)
    try {
      const r = await apiClient.post<unknown[]>(`/api/purchases/requisitions/${req.id}/send-rfq`, { supplierIds: [...selected] })
      showNotification({ type: 'success', title: 'RFQ Gönderildi', message: `${r.data.length} tedarikçi için taslak teklif oluşturuldu.` })
      onDone()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'RFQ gönderilemedi' })
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`RFQ Gönder — ${req.requisitionNo}`} onClose={onClose}>
      <p className="form-hint">Seçilen tedarikçiler için talep kalemlerinden ön-doldurulmuş DRAFT teklifler oluşturulur.</p>
      <div style={{ maxHeight: 300, overflow: 'auto' }}>
        {suppliers.map((s) => (
          <label key={s.id} style={{ display: 'flex', gap: '0.5rem', padding: '0.2rem 0' }}>
            <input type="checkbox" checked={selected.has(s.id!)} onChange={() => setSelected((x) => { const n = new Set(x); n.has(s.id!) ? n.delete(s.id!) : n.add(s.id!); return n })} />
            {s.companyName} {s.supplierCode ? `(${s.supplierCode})` : ''}
          </label>
        ))}
      </div>
      <div className="card-actions">
        <button className="btn btn-secondary" onClick={onClose}>Vazgeç</button>
        <button className="btn btn-primary" disabled={saving} onClick={submit}>{saving ? 'Gönderiliyor…' : 'RFQ Gönder'}</button>
      </div>
    </Modal>
  )
}
