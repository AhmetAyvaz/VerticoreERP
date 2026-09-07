import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { CheckCircle2, ClipboardList, Eye, FileSignature, Plus, Send, Table2, Trophy, Zap } from 'lucide-react'
// bkz. yönerge madde C - konsol yeniden yapılandırma (rename + tab refactor + DataTable + matris fix)
import { apiClient } from '../../api/client'
import type { Offer, Product, PurchaseComparisonMatrix, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { BulkOfferActionsBar } from '../offers/BulkOfferActionsBar'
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
type OffersState = { selectedIds: Set<string | number>; rows: Offer[]; reload: () => void }

/**
 * bkz. PROGRESS madde 136 MODÜL 3 + "UI/UX Standardizasyonu" yönergesi madde C.
 * Sayfa adı "Satınalma Teklif Listesi". 3 sekme: İç Talepler / Tedarikçi Teklifleri / Kıyaslama Matrisi.
 * - Tedarikçi Teklifleri sekmesi kendi "Toplu İşlemler / Yeni Teklif" barını RENDER ETMEZ;
 *   "Toplu İşlemler" konsol başlığına, "Yeni Talep Oluştur" yanına taşındı ("Teklif Gir" kaldırıldı).
 * - İç Talepler sekmesi standart `DataTable` (Fatura Listesi deseni), Departman DROPDOWN (HR),
 *   satır aksiyonları ikon-only, kalem detayı Modal.
 */
export function PurchaseRequestsOffersConsolePage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { items: departmentItems } = useMasterData('HR_DEPARTMENT')
  const [tab, setTab] = useState<Tab>('req')
  const [rows, setRows] = useState<Req[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [items, setItems] = useState<Record<number, ReqItem[]>>({})
  const [detailReq, setDetailReq] = useState<Req | null>(null)
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState<{ requesterDept: string; priority: string; notes: string; lines: ReqItem[] }>({
    requesterDept: '', priority: 'NORMAL', notes: '', lines: [{ quantity: 1, unit: 'ADET', estimatedUnitPrice: 0 }],
  })
  const [rfqReq, setRfqReq] = useState<Req | null>(null)
  const [matrixReqId, setMatrixReqId] = useState<number | ''>('')
  const [matrix, setMatrix] = useState<PurchaseComparisonMatrix | null>(null)
  const [offersState, setOffersState] = useState<OffersState | null>(null)

  const load = () => apiClient.get<Req[]>('/api/purchases/requisitions').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
  }, [])

  const loadItems = (id: number, force = false) => {
    if (items[id] && !force) return
    apiClient.get<ReqItem[]>(`/api/purchases/requisitions/${id}/items`).then((r) => setItems((m) => ({ ...m, [id]: r.data })))
  }
  const openDetail = (r: Req) => { setDetailReq(r); loadItems(r.id) }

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
  // bkz. yönerge madde C - "Talep Seç boş" düzeltmesi: yalnızca DRAFT/CANCELLED hariç TÜM talepler
  // listelenir (eskiden ['APPROVED','RFQ_SENT','COMPARING'] filtresi çok dardı; 'COMPARING' hiç
  // set edilmiyor). Teklifi olmayan talep için `comparison` uç noktası zaten boş döner.
  const matrixReqs = rows.filter((r) => !['DRAFT', 'CANCELLED'].includes(r.status))

  const columns: ColumnDef<Req>[] = [
    { key: 'requisitionNo', header: 'Talep No', accessor: (r) => r.requisitionNo, filterType: 'text', searchable: true, width: '150px' },
    { key: 'requestDate', header: 'Tarih', accessor: (r) => r.requestDate, filterType: 'dateRange', width: '120px' },
    { key: 'requesterDept', header: 'Talep Eden', accessor: (r) => r.requesterDept ?? '-', filterType: 'text', searchable: true },
    {
      key: 'priority', header: 'Öncelik', accessor: (r) => PRIORITY_LABEL[r.priority] ?? r.priority,
      filterType: 'enum', enumOptions: Object.values(PRIORITY_LABEL),
      render: (r) => <span className={`status-badge ${PRIORITY_BADGE[r.priority] ?? 'status-badge-gray'}`}>{PRIORITY_LABEL[r.priority] ?? r.priority}</span>,
    },
    { key: 'totalEstimate', header: 'Tahmini Tutar', accessor: (r) => r.totalEstimate ?? 0, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{money(r.totalEstimate)}</span>, width: '150px' },
    {
      key: 'status', header: 'Durum', accessor: (r) => STATUS_LABEL[r.status] ?? r.status,
      filterType: 'enum', enumOptions: Object.values(STATUS_LABEL),
      render: (r) => <span className="status-badge">{STATUS_LABEL[r.status] ?? r.status}</span>,
    },
  ]

  const renderRowActions = (r: Req) => (
    <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
      <button type="button" className="icon-btn" title="Kalemleri Görüntüle" onClick={() => openDetail(r)}><Eye size={16} /></button>
      {r.status === 'DRAFT' && (
        <button type="button" className="icon-btn" title="Onaya Gönder" onClick={() => act(r.id, 'submit', 'Onaya Gönderildi')}><Send size={16} /></button>
      )}
      {r.status === 'PENDING' && (
        <button type="button" className="icon-btn" title="Onayla" onClick={() => act(r.id, 'status', 'Onaylandı')}><CheckCircle2 size={16} /></button>
      )}
      {['APPROVED', 'RFQ_SENT'].includes(r.status) && (
        <button type="button" className="icon-btn" title="RFQ Gönder" onClick={() => setRfqReq(r)}><Send size={16} /></button>
      )}
    </div>
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma', 'İşlemler', 'Satınalma Teklif Listesi']}
        title="Satınalma Teklif Listesi"
        badge={{ icon: ClipboardList, text: `${counts.draft} Taslak · ${counts.pending} Onayda · ${counts.rfq} RFQ · ${counts.done} Tamamlandı` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button className="btn btn-secondary" onClick={() => { setTab('req'); setShowForm(true) }}><Plus size={14} /> Yeni Talep Oluştur</button>
            {tab === 'offers' && offersState && (
              <BulkOfferActionsBar
                kind="PURCHASE"
                selectedIds={offersState.selectedIds}
                rows={offersState.rows}
                onDone={() => offersState.reload()}
              />
            )}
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
                <label>Talep Eden Departman
                  <select value={form.requesterDept} onChange={(e) => setForm({ ...form, requesterDept: e.target.value })}>
                    <option value="">Seçiniz</option>
                    {withPreservedValue(departmentItems, form.requesterDept).map((it) => (
                      <option key={masterDataValue(it)} value={masterDataValue(it)}>{it.name}</option>
                    ))}
                  </select>
                </label>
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

          <DataTable
            rows={rows}
            columns={columns}
            getRowId={(r) => r.id}
            renderRowActions={renderRowActions}
            actionsWidth="140px"
            searchPlaceholder="Talep ara…"
            storageKey="table_purchase_requisitions_v1"
            emptyMessage="Talep yok."
          />
        </>
      )}

      {tab === 'offers' && (
        <div className="card">
          <OfferListPage kind="PURCHASE" embedded hideEmbeddedActions onEmbeddedState={setOffersState} />
        </div>
      )}

      {tab === 'matrix' && (
        <div className="card">
          <label style={{ maxWidth: '28rem', display: 'block' }}>Talep Seç
            <select value={matrixReqId} onChange={(e) => loadMatrix(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seç…</option>
              {matrixReqs.map((r) => <option key={r.id} value={r.id}>{r.requisitionNo} — {STATUS_LABEL[r.status] ?? r.status}</option>)}
            </select>
          </label>
          {matrixReqs.length === 0 && <p className="form-hint">Kıyaslanacak talep yok. Önce bir talep oluşturup onaylayın ve RFQ gönderin.</p>}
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

      {detailReq && (
        <Modal title={`Talep Kalemleri — ${detailReq.requisitionNo}`} onClose={() => setDetailReq(null)}>
          <table className="items-table" style={{ margin: 0 }}>
            <thead><tr><th>Ürün / Açıklama</th><th>Miktar</th><th>Birim</th><th>Tahmini Birim Fiyat</th></tr></thead>
            <tbody>
              {(items[detailReq.id] ?? []).map((it, i) => (
                <tr key={i}>
                  <td>{it.productId ? (products.find((p) => p.id === it.productId)?.productName ?? `Ürün #${it.productId}`) : (it.description ?? '-')}</td>
                  <td>{it.quantity}</td><td>{it.unit ?? '-'}</td><td>{money(it.estimatedUnitPrice)}</td>
                </tr>
              ))}
              {(items[detailReq.id] ?? []).length === 0 && <tr><td colSpan={4} className="form-hint">Kalem yok.</td></tr>}
            </tbody>
          </table>
        </Modal>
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
