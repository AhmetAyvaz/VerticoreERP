import { useEffect, useState } from 'react'
import { ShoppingCart } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. Faz S / S2d - Kanal Siparişleri (vitrin/pazaryeri ara kaydı). */
interface OrderEvent { fromStatus?: string | null; toStatus: string; reason?: string | null; actorUserId?: number | null; createdAt: string }
interface ChannelOrder {
  id: number
  sourceChannel: string
  channelOrderNo: string
  status: string
  statusReason?: string | null
  isTest: boolean
  currency: string
  netTotal: number
  vatTotal: number
  shippingFee: number
  grandTotal: number
  paymentMethod?: string | null
  paymentStatus: string
  salesOrderId?: number | null
  errorMessage?: string | null
  createdAt: string
  events?: OrderEvent[]
}

const STATUS_LABELS: Record<string, string> = {
  RECEIVED: 'Alındı', PAYMENT_PENDING: 'Ödeme Bekliyor', PAYMENT_VERIFYING: 'Ödeme Doğrulanıyor', STOCK_WAITING: 'Stok Bekliyor',
  PROCESSED: 'İşlendi', ERROR: 'Hata', CANCELLED: 'İptal',
}
const PAYMENT_LABELS: Record<string, string> = { NONE: '—', PENDING: 'Bekliyor', VERIFYING: 'Doğrulanıyor', PAID: 'Ödendi', FAILED: 'Başarısız', REFUNDED: 'İade' }
const METHOD_LABELS: Record<string, string> = { CREDIT_CARD: 'Kredi Kartı', BANK_TRANSFER: 'Havale/EFT', COD: 'Kapıda Ödeme', ON_ACCOUNT: 'Cari / Vade', CHEQUE_NOTE: 'Çek / Senet' }

interface Shipment { hasLabel?: boolean; carrier: string; trackingNo?: string | null; trackingUrl?: string | null; status: string; codAmount?: number | null; codCollectedAt?: string | null }
interface CodPending { channelOrderId: number; orderNo: string; amount: number; carrier: string }
const SHIP_LABELS: Record<string, string> = { SHIPPED: 'Yolda', DELIVERED: 'Teslim edildi', RETURNED: 'İade döndü' }

interface ReturnReq { id: number; orderNo: string; status: string; reason: string; decisionNote?: string | null }
const RETURN_LABELS: Record<string, string> = { REQUESTED: 'Bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi', REFUNDED: 'Geri ödendi' }

interface QuoteReq { id: number; customerId: number; status: string; note?: string | null; salesOfferId?: number | null }
const QUOTE_LABELS: Record<string, string> = { REQUESTED: 'Yeni talep', OFFERED: 'Teklif gönderildi', COUNTERED: 'Karşı teklif geldi' }

interface StoreReport { days: number; orders: number; revenue: number; averageOrder: number; abandonedCarts: number; topProducts: { name: string; quantity: number; revenueNet: number }[] }
interface StorefrontOpt { id: number; name: string }

interface MpOverview { providers: string[]; settings: { providerCode: string; customerId: number; warehouseId: number }[]; listings: { id: number; providerCode: string; externalId: string; stockCode: string; productName: string; lastPushedQty?: number; lastPushedPrice?: number }[]; queue: { status: string; n: number }[] }
interface Opt { id: number; label: string }

function MarketplacePanel() {
  const { showNotification } = useNotification()
  const [ov, setOv] = useState<MpOverview | null>(null)
  const [provSel, setProv] = useState('')
  const [cust, setCust] = useState('')
  const [wh, setWh] = useState('')
  const [prod, setProd] = useState('')
  const [ext, setExt] = useState('')
  const [customers, setCustomers] = useState<Opt[]>([])
  const [warehouses, setWarehouses] = useState<Opt[]>([])
  const [products, setProducts] = useState<Opt[]>([])
  const load = () => apiClient.get<MpOverview>('/api/storefront/orders/marketplace/overview').then((r) => setOv(r.data))
  useEffect(() => {
    load()
    apiClient.get<{ id: number; companyName: string }[]>('/api/sales/customers').then((r) => setCustomers(r.data.map((c) => ({ id: c.id, label: c.companyName })))).catch(() => undefined)
    apiClient.get<{ id: number; warehouseName: string }[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data.map((w) => ({ id: w.id, label: w.warehouseName })))).catch(() => undefined)
    apiClient.get<{ id: number; stockCode?: string; productName: string }[]>('/api/inventory/products').then((r) => setProducts(r.data.map((p) => ({ id: p.id, label: `${p.stockCode ?? ''} ${p.productName}` })))).catch(() => undefined)
  }, [])
  const post = async (path: string, body: unknown) => {
    try {
      await apiClient.post(`/api/storefront/orders/marketplace/${path}`, body)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Pazaryeri ayarı güncellendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
    }
  }
  if (!ov || ov.providers.length === 0) return null
  const prov = provSel || ov.providers[0]
  const current = ov.settings.find((x) => x.providerCode === prov)
  return (
    <div className="card">
      <strong>Pazaryeri ({ov.providers.join(', ')})</strong>
      <p>Sipariş carisi ve deposu: {current ? `cari #${current.customerId}, depo #${current.warehouseId}` : 'tanımlı değil (pazaryeri siparişleri ERP siparişine çevrilemez)'} · Kuyruk: {ov.queue.map((q) => `${q.status} ${q.n}`).join(', ') || 'boş'}</p>
      <div className="form-grid-2">
        <label>Sağlayıcı<select value={prov} onChange={(e) => setProv(e.target.value)}>{ov.providers.map((p) => <option key={p}>{p}</option>)}</select></label>
        <label>Sipariş carisi<select value={cust} onChange={(e) => setCust(e.target.value)}><option value="">Seçin</option>{customers.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}</select></label>
        <label>Sevk deposu<select value={wh} onChange={(e) => setWh(e.target.value)}><option value="">Seçin</option>{warehouses.map((w) => <option key={w.id} value={w.id}>{w.label}</option>)}</select></label>
      </div>
      <button type="button" className="btn btn-primary btn-sm" disabled={!cust || !wh} onClick={() => post('settings', { providerCode: prov, customerId: Number(cust), warehouseId: Number(wh) })}>Cari/depo kaydet</button>
      <h4>Ürün eşleme (ERP ürünü ↔ pazaryeri ilan kimliği/barkod)</h4>
      <div className="form-grid-2">
        <label>ERP ürünü<select value={prod} onChange={(e) => setProd(e.target.value)}><option value="">Seçin</option>{products.map((p) => <option key={p.id} value={p.id}>{p.label}</option>)}</select></label>
        <label>Pazaryeri kimliği<input value={ext} maxLength={100} onChange={(e) => setExt(e.target.value)} /></label>
      </div>
      <button type="button" className="btn btn-secondary btn-sm" disabled={!prod || !ext.trim()} onClick={() => post('listings', { providerCode: prov, productId: Number(prod), externalId: ext.trim() })}>Eşle</button>
      <ul>{ov.listings.map((l) => <li key={l.id}>{l.providerCode}: {l.externalId} ↔ {l.stockCode} {l.productName} (son gönderilen stok {l.lastPushedQty ?? '-'}, fiyat {l.lastPushedPrice ?? '-'})</li>)}</ul>
    </div>
  )
}

export function ChannelOrdersPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ChannelOrder[]>([])
  const [status, setStatus] = useState('')
  const [detail, setDetail] = useState<ChannelOrder | null>(null)
  const [reason, setReason] = useState('')
  const [shipment, setShipment] = useState<Shipment | null>(null)
  const [ship, setShip] = useState({ carrier: '', trackingNo: '', trackingUrl: '' })
  const [codRows, setCodRows] = useState<CodPending[]>([])
  const [carrier, setCarrier] = useState<{ code?: string; name?: string; simulated?: boolean }>({})
  useEffect(() => { apiClient.get<{ code?: string; name?: string; simulated?: boolean }>('/api/storefront/orders/carrier').then((r) => setCarrier(r.data)).catch(() => undefined) }, [])
  const openLabel = async () => {
    if (!detail) return
    const r = await apiClient.get(`/api/storefront/orders/${detail.id}/shipment/label`, { responseType: 'blob' })
    window.open(URL.createObjectURL(r.data), '_blank')
  }
  const loadCod = () => apiClient.get<CodPending[]>('/api/storefront/orders/cod-pending').then((r) => setCodRows(r.data))
  useEffect(() => { loadCod() }, [])
  const [report, setReport] = useState<StoreReport | null>(null)
  useEffect(() => {
    apiClient.get<StorefrontOpt[]>('/api/storefront/storefronts').then((r) => (r.data[0] ? apiClient.get<StoreReport>('/api/storefront/orders/report', { params: { storefrontId: r.data[0].id } }).then((x) => setReport(x.data)) : null)).catch(() => undefined)
  }, [])
  const [quotes, setQuotes] = useState<QuoteReq[]>([])
  const loadQuotes = () => apiClient.get<QuoteReq[]>('/api/storefront/orders/quotes').then((r) => setQuotes(r.data.filter((x) => ['REQUESTED', 'OFFERED', 'COUNTERED'].includes(x.status))))
  useEffect(() => { loadQuotes() }, [])
  const quoteAct = async (id: number, path: string, body?: unknown) => {
    try {
      const r = await apiClient.post<{ salesOfferId?: number }>(`/api/storefront/orders/quotes/${id}/${path}`, body)
      if (r.data.salesOfferId) showNotification({ type: 'success', title: 'Teklif taslağı oluşturuldu', message: `Satış > Teklifler ekranında #${r.data.salesOfferId} numaralı taslağı düzenleyip gönderin.` })
      loadQuotes()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
    }
  }
  const [returns, setReturns] = useState<ReturnReq[]>([])
  const loadReturns = () => apiClient.get<ReturnReq[]>('/api/storefront/orders/returns').then((r) => setReturns(r.data.filter((x) => ['REQUESTED', 'APPROVED'].includes(x.status))))
  useEffect(() => { loadReturns() }, [])
  const returnAct = async (id: number, path: string, body?: unknown) => {
    try {
      await apiClient.post(`/api/storefront/orders/returns/${id}/${path}`, body)
      loadReturns()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  const load = () => apiClient.get<ChannelOrder[]>('/api/storefront/orders', { params: status ? { status } : {} }).then((r) => setRows(r.data))
  useEffect(() => { load() }, [status])

  const open = (id: number) => apiClient.get<ChannelOrder>(`/api/storefront/orders/${id}`).then(async (r) => {
    setDetail(r.data)
    setReason('')
    const s = await apiClient.get<Shipment | ''>(`/api/storefront/orders/${id}/shipment`)
    const sh = s.data === '' ? null : s.data
    setShipment(sh)
    setShip({ carrier: sh?.carrier ?? '', trackingNo: sh?.trackingNo ?? '', trackingUrl: sh?.trackingUrl ?? '' })
  })

  const shipAct = async (path: string, method: 'put' | 'post', body: unknown) => {
    if (!detail) return
    try {
      const r = await apiClient[method]<Shipment>(`/api/storefront/orders/${detail.id}/shipment${path}`, body)
      setShipment(r.data)
      loadCod()
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  const act = async (action: 'approve' | 'reject' | 'cancel' | 'retry') => {
    if (!detail) return
    try {
      const body = action === 'reject' || action === 'cancel' ? { reason } : undefined
      const r = await apiClient.post<ChannelOrder>(`/api/storefront/orders/${detail.id}/${action}`, body)
      setDetail(r.data)
      setReason('')
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  const money = (n: number, c: string) => `${Number(n).toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`
  const columns: ColumnDef<ChannelOrder>[] = [
    { key: 'channelOrderNo', header: 'Sipariş No', accessor: (r) => r.channelOrderNo, filterType: 'text' },
    { key: 'sourceChannel', header: 'Kanal', accessor: (r) => r.sourceChannel, filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => `${STATUS_LABELS[r.status] ?? r.status}${r.isTest ? ' (TEST)' : ''}`, filterType: 'text' },
    { key: 'paymentMethod', header: 'Ödeme', accessor: (r) => `${METHOD_LABELS[r.paymentMethod ?? ''] ?? '—'} · ${PAYMENT_LABELS[r.paymentStatus]}`, filterType: 'text' },
    { key: 'grandTotal', header: 'Toplam', accessor: (r) => Number(r.grandTotal), filterType: 'numberRange', render: (r) => money(r.grandTotal, r.currency) },
    { key: 'createdAt', header: 'Tarih', accessor: (r) => r.createdAt.replace('T', ' ').slice(0, 16), filterType: 'text' },
  ]
  const awaitingPayment = detail && ['PAYMENT_PENDING', 'PAYMENT_VERIFYING'].includes(detail.status)
  const cancellable = detail && !['PROCESSED', 'CANCELLED'].includes(detail.status)

  return (
    <div>
      <PageHeader breadcrumb={['E-Ticaret', 'Kanal Siparişleri']} title="Kanal Siparişleri" badge={{ icon: ShoppingCart, text: 'Vitrin / Pazaryeri' }} />
      <div className="form-grid-2">
        <label>Durum
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">Tümü</option>
            {Object.entries(STATUS_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
      </div>
      {codRows.length > 0 && (
        <div className="card">
          <strong>Kapıda ödeme tahsilat bekleyenler ({codRows.length})</strong>
          <ul>{codRows.map((c) => <li key={c.channelOrderId}><a href="#" onClick={(e) => { e.preventDefault(); open(c.channelOrderId) }}>{c.orderNo}</a> — {money(c.amount, 'TRY')} · {c.carrier}</li>)}</ul>
        </div>
      )}
      <MarketplacePanel />
      {report && (
        <div className="card">
          <strong>Son {report.days} gün (ilk vitrin, test siparişleri hariç)</strong>
          <p>Sipariş: {report.orders} · Ciro: {money(report.revenue, 'TRY')} · Ortalama sepet: {money(report.averageOrder, 'TRY')} · Terk edilen sepet: {report.abandonedCarts}</p>
          {report.topProducts.length > 0 && <p>En çok satan: {report.topProducts.slice(0, 5).map((t) => `${t.name} (${t.quantity})`).join(', ')}</p>}
        </div>
      )}
      {quotes.length > 0 && (
        <div className="card">
          <strong>Bayi teklif talepleri ({quotes.length})</strong>
          <ul>
            {quotes.map((q) => (
              <li key={q.id}>
                #{q.id} · cari {q.customerId} — {QUOTE_LABELS[q.status]}{q.note ? ` — ${q.note}` : ''}{' '}
                {!q.salesOfferId && <button type="button" className="btn btn-primary btn-sm" onClick={() => quoteAct(q.id, 'create-offer')}>ERP teklifi oluştur</button>}
                {q.salesOfferId && <span>(ERP teklif #{q.salesOfferId})</span>}{' '}
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => { const m = window.prompt('Bayiye mesajınız?'); if (m) quoteAct(q.id, 'reply', { message: m }) }}>Mesaj yaz</button>
              </li>
            ))}
          </ul>
        </div>
      )}
      {returns.length > 0 && (
        <div className="card">
          <strong>İade talepleri ({returns.length})</strong>
          <ul>
            {returns.map((r) => (
              <li key={r.id}>
                {r.orderNo} — {RETURN_LABELS[r.status]} — {r.reason}{' '}
                {r.status === 'REQUESTED' && <><button type="button" className="btn btn-primary btn-sm" onClick={() => returnAct(r.id, 'decide', { decision: 'APPROVE' })}>Onayla</button>{' '}<button type="button" className="btn btn-danger btn-sm" onClick={() => { const note = window.prompt('Ret nedeni?'); if (note) returnAct(r.id, 'decide', { decision: 'REJECT', note }) }}>Reddet</button></>}
                {r.status === 'APPROVED' && <button type="button" className="btn btn-primary btn-sm" onClick={() => returnAct(r.id, 'refund')}>Ürün teslim alındı — geri ödeme yap</button>}
              </li>
            ))}
          </ul>
        </div>
      )}
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        onEdit={(r) => open(r.id)}
        searchPlaceholder="Sipariş ara..."
        storageKey="table_channel_orders_v1"
        emptyMessage="Kanal siparişi yok."
      />
      {detail && (
        <Modal title={`${detail.channelOrderNo} — ${STATUS_LABELS[detail.status] ?? detail.status}${detail.isTest ? ' (TEST)' : ''}`} onClose={() => setDetail(null)}>
          <div className="form-grid-2">
            <label>Kanal<input disabled value={detail.sourceChannel} /></label>
            <label>Ödeme<input disabled value={`${METHOD_LABELS[detail.paymentMethod ?? ''] ?? '—'} · ${PAYMENT_LABELS[detail.paymentStatus]}`} /></label>
            <label>Net<input disabled value={money(detail.netTotal, detail.currency)} /></label>
            <label>KDV<input disabled value={money(detail.vatTotal, detail.currency)} /></label>
            <label>Kargo<input disabled value={money(detail.shippingFee, detail.currency)} /></label>
            <label>Genel Toplam<input disabled value={money(detail.grandTotal, detail.currency)} /></label>
            {detail.salesOrderId && <label>ERP Satış Siparişi<input disabled value={`#${detail.salesOrderId}`} /></label>}
            {detail.errorMessage && <label className="doc-col-2">Hata<input disabled value={detail.errorMessage} /></label>}
          </div>
          <h4>Durum Geçmişi</h4>
          <ul>
            {(detail.events ?? []).map((e, i) => (
              <li key={i}>
                {e.createdAt.replace('T', ' ').slice(0, 16)} — {e.fromStatus ? `${STATUS_LABELS[e.fromStatus] ?? e.fromStatus} → ` : ''}{STATUS_LABELS[e.toStatus] ?? e.toStatus}
                {e.reason ? ` (${e.reason})` : ''}
              </li>
            ))}
          </ul>
          {detail.status === 'PROCESSED' && (
            <>
              <h4>Sevkiyat</h4>
              {shipment && <p>Durum: <strong>{SHIP_LABELS[shipment.status] ?? shipment.status}</strong>{shipment.codAmount ? ` · Kapıda tahsilat: ${money(shipment.codAmount, detail.currency)} ${shipment.codCollectedAt ? '(tahsil edildi)' : '(bekliyor)'}` : ''}</p>}
              {(!shipment || shipment.status === 'SHIPPED') && (
                <div className="form-grid-2">
                  <label>Kargo firması<input value={ship.carrier} maxLength={60} onChange={(e) => setShip({ ...ship, carrier: e.target.value })} /></label>
                  <label>Takip no<input value={ship.trackingNo} maxLength={100} onChange={(e) => setShip({ ...ship, trackingNo: e.target.value })} /></label>
                  <label className="doc-col-2">Takip adresi (https://...)<input value={ship.trackingUrl} maxLength={500} onChange={(e) => setShip({ ...ship, trackingUrl: e.target.value })} /></label>
                </div>
              )}
              <div className="card-actions">
                {!shipment && carrier.code && <button type="button" className="btn btn-primary" onClick={() => shipAct('/auto', 'post', {})}>{carrier.name} ile otomatik gönderi oluştur{carrier.simulated ? ' (SİMÜLASYON)' : ''}</button>}
                {shipment?.hasLabel && <button type="button" className="btn btn-secondary" onClick={openLabel}>Etiketi aç</button>}
                {(!shipment || shipment.status === 'SHIPPED') && <button type="button" className="btn btn-primary" disabled={!ship.carrier.trim()} onClick={() => shipAct('', 'put', ship)}>{shipment ? 'Gönderiyi Güncelle' : 'Kargoya Verildi'}</button>}
                {shipment?.status === 'SHIPPED' && <button type="button" className="btn btn-secondary" onClick={() => shipAct('/status', 'post', { status: 'DELIVERED' })}>Teslim Edildi</button>}
                {shipment?.status === 'SHIPPED' && <button type="button" className="btn btn-secondary" onClick={() => shipAct('/status', 'post', { status: 'RETURNED' })}>İade Döndü</button>}
                {shipment?.status === 'DELIVERED' && shipment.codAmount && !shipment.codCollectedAt && <button type="button" className="btn btn-primary" onClick={() => shipAct('/collect-cod', 'post', { reference: '' })}>Kapıda Tahsilatı İşaretle</button>}
              </div>
            </>
          )}
          {(awaitingPayment || cancellable) && (
            <label>Ret / iptal nedeni<input value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} /></label>
          )}
          <div className="card-actions">
            {awaitingPayment && <button type="button" className="btn btn-primary" onClick={() => act('approve')}>Ödemeyi Onayla</button>}
            {awaitingPayment && <button type="button" className="btn btn-danger" disabled={!reason.trim()} onClick={() => act('reject')}>Ödemeyi Reddet</button>}
            {detail && ['ERROR', 'STOCK_WAITING'].includes(detail.status) && <button type="button" className="btn btn-primary" onClick={() => act('retry')}>Yeniden Dene</button>}
            {cancellable && <button type="button" className="btn btn-secondary" disabled={!reason.trim()} onClick={() => act('cancel')}>Siparişi İptal Et</button>}
            <button type="button" className="btn btn-secondary" onClick={() => setDetail(null)}>Kapat</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
