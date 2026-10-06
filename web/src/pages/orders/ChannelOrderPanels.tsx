import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import { promptDialog } from '../../components/ConfirmDialog'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS Faz T / T3 - vitrin (B2B/B2C) siparişleri Satış Siparişleri ekranında: ödeme bekleyenler, sorunlular ve sevkiyat. */
export interface ChannelOrder {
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
  events?: { fromStatus?: string | null; toStatus: string; reason?: string | null; createdAt: string }[]
}

export const CHANNEL_LABELS: Record<string, string> = { SALES_ORDER: 'ERP Siparişi', POS: 'POS', B2B: 'B2B Portal', B2C: 'B2C Mağaza', MARKETPLACE: 'Pazaryeri (eski)' }
/** Kaynak süzgecinde gösterilen etiketler (kaldırılan pazaryeri yalnız eski kayıtlarda görünür, süzgeçte çıkmaz). */
export const CHANNEL_FILTER_OPTIONS = Object.entries(CHANNEL_LABELS).filter(([k]) => k !== 'MARKETPLACE').map(([, v]) => v)
const STATUS_LABELS: Record<string, string> = {
  RECEIVED: 'Alındı', PAYMENT_PENDING: 'Ödeme Bekliyor', PAYMENT_VERIFYING: 'Ödeme Doğrulanıyor', STOCK_WAITING: 'Stok Bekliyor',
  PROCESSED: 'İşlendi', ERROR: 'Hata', CANCELLED: 'İptal',
}
export const PAYMENT_LABELS: Record<string, string> = { NONE: '—', PENDING: 'Bekliyor', VERIFYING: 'Doğrulanıyor', PAID: 'Ödendi', FAILED: 'Başarısız', REFUNDED: 'İade' }
export const METHOD_LABELS: Record<string, string> = { CREDIT_CARD: 'Kredi Kartı', BANK_TRANSFER: 'Havale/EFT', COD: 'Kapıda Ödeme (eski)', ON_ACCOUNT: 'Cari / Vade', CHEQUE_NOTE: 'Çek / Senet' }

const money = (n: number, c: string) => `${Number(n).toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`
const errMessage = (err: unknown) => (err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'İşlem yapılamadı.'

/** Verilen durumlardaki vitrin siparişleri (virgülle ayrık); satıra tıklayınca detay + onay/ret/yeniden dene/iptal. */
export function ChannelOrdersTable({ statuses, storageKey, emptyMessage, onChanged }: { statuses: string; storageKey: string; emptyMessage: string; onChanged: () => void }) {
  const [rows, setRows] = useState<ChannelOrder[]>([])
  const [openId, setOpenId] = useState<number | null>(null)
  const load = useCallback(() => {
    apiClient.get<ChannelOrder[]>('/api/storefront/orders', { params: { status: statuses } }).then((r) => setRows(r.data)).catch(() => setRows([]))
  }, [statuses])
  useEffect(load, [load])

  const columns: ColumnDef<ChannelOrder>[] = [
    { key: 'channelOrderNo', header: 'Sipariş No', accessor: (r) => r.channelOrderNo, filterType: 'text', width: '170px' },
    { key: 'sourceChannel', header: 'Kaynak', accessor: (r) => CHANNEL_LABELS[r.sourceChannel] ?? r.sourceChannel, filterType: 'text', width: '130px' },
    { key: 'status', header: 'Durum', accessor: (r) => `${STATUS_LABELS[r.status] ?? r.status}${r.isTest ? ' (TEST)' : ''}`, filterType: 'text', width: '170px' },
    { key: 'paymentMethod', header: 'Ödeme', accessor: (r) => `${METHOD_LABELS[r.paymentMethod ?? ''] ?? '—'} · ${PAYMENT_LABELS[r.paymentStatus] ?? r.paymentStatus}`, filterType: 'text', width: '200px' },
    { key: 'reason', header: 'Gerekçe', accessor: (r) => r.errorMessage ?? r.statusReason ?? '' , filterType: 'text' },
    { key: 'grandTotal', header: 'Toplam', accessor: (r) => Number(r.grandTotal), filterType: 'numberRange', render: (r) => money(r.grandTotal, r.currency), width: '150px' },
    { key: 'createdAt', header: 'Tarih', accessor: (r) => r.createdAt.replace('T', ' ').slice(0, 16), filterType: 'text', width: '150px' },
  ]
  return (
    <>
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} onEdit={(r) => setOpenId(r.id)} searchPlaceholder="Sipariş ara..." storageKey={storageKey} emptyMessage={emptyMessage} />
      {openId !== null && <ChannelOrderModal id={openId} onClose={() => setOpenId(null)} onChanged={() => { load(); onChanged() }} />}
    </>
  )
}

function ChannelOrderModal({ id, onClose, onChanged }: { id: number; onClose: () => void; onChanged: () => void }) {
  const { showNotification } = useNotification()
  const [order, setOrder] = useState<ChannelOrder | null>(null)
  useEffect(() => { apiClient.get<ChannelOrder>(`/api/storefront/orders/${id}`).then((r) => setOrder(r.data)) }, [id])
  if (!order) return null

  const act = async (action: 'approve' | 'reject' | 'cancel' | 'retry') => {
    let body: { reason: string } | undefined
    if (action === 'reject' || action === 'cancel') {
      const reason = await promptDialog(action === 'reject' ? 'Ödemeyi reddetme nedeni:' : 'İptal nedeni:')
      if (!reason?.trim()) return
      body = { reason }
    }
    try {
      const r = await apiClient.post<ChannelOrder>(`/api/storefront/orders/${id}/${action}`, body)
      setOrder(r.data)
      onChanged()
    } catch (err) {
      showNotification({ type: 'error', title: 'İşlem başarısız', message: errMessage(err) })
    }
  }

  const awaitingPayment = ['PAYMENT_PENDING', 'PAYMENT_VERIFYING'].includes(order.status)
  const cancellable = !['PROCESSED', 'CANCELLED'].includes(order.status)
  return (
    <Modal title={`${order.channelOrderNo} — ${STATUS_LABELS[order.status] ?? order.status}${order.isTest ? ' (TEST)' : ''}`} onClose={onClose}>
      <div className="form-grid-2">
        <label>Kaynak<input disabled value={CHANNEL_LABELS[order.sourceChannel] ?? order.sourceChannel} /></label>
        <label>Ödeme<input disabled value={`${METHOD_LABELS[order.paymentMethod ?? ''] ?? '—'} · ${PAYMENT_LABELS[order.paymentStatus] ?? order.paymentStatus}`} /></label>
        <label>Net<input disabled value={money(order.netTotal, order.currency)} /></label>
        <label>KDV<input disabled value={money(order.vatTotal, order.currency)} /></label>
        <label>Kargo<input disabled value={money(order.shippingFee, order.currency)} /></label>
        <label>Genel Toplam<input disabled value={money(order.grandTotal, order.currency)} /></label>
        {order.errorMessage && <label className="doc-col-2">Hata gerekçesi<input disabled value={order.errorMessage} /></label>}
      </div>
      <h4>Durum Geçmişi</h4>
      <ul>
        {(order.events ?? []).map((e, i) => (
          <li key={i}>
            {e.createdAt.replace('T', ' ').slice(0, 16)} — {e.fromStatus ? `${STATUS_LABELS[e.fromStatus] ?? e.fromStatus} → ` : ''}{STATUS_LABELS[e.toStatus] ?? e.toStatus}
            {e.reason ? ` (${e.reason})` : ''}
          </li>
        ))}
      </ul>
      <div className="card-actions">
        {awaitingPayment && <button type="button" className="btn btn-primary" onClick={() => act('approve')}>Ödemeyi Onayla</button>}
        {awaitingPayment && <button type="button" className="btn btn-danger" onClick={() => act('reject')}>Ödemeyi Reddet</button>}
        {['ERROR', 'STOCK_WAITING'].includes(order.status) && <button type="button" className="btn btn-primary" onClick={() => act('retry')}>Yeniden Dene</button>}
        {cancellable && <button type="button" className="btn btn-secondary" onClick={() => act('cancel')}>Siparişi İptal Et</button>}
        <button type="button" className="btn btn-secondary" onClick={onClose}>Kapat</button>
      </div>
    </Modal>
  )
}

interface Shipment { hasLabel?: boolean; carrier: string; trackingNo?: string | null; trackingUrl?: string | null; status: string }
const SHIP_LABELS: Record<string, string> = { SHIPPED: 'Yolda', DELIVERED: 'Teslim edildi', RETURNED: 'İade döndü' }

/** ERP satış siparişi vitrinden geldiyse sipariş ekranında gösterilen sevkiyat paneli (kargo firması API'si ya da elle takip no). */
export function ChannelShipmentPanel({ salesOrderId }: { salesOrderId: number }) {
  const { showNotification } = useNotification()
  const [order, setOrder] = useState<ChannelOrder | null>(null)
  const [shipment, setShipment] = useState<Shipment | null>(null)
  const [ship, setShip] = useState({ carrier: '', trackingNo: '', trackingUrl: '' })
  const [carrier, setCarrier] = useState<{ code?: string; name?: string; simulated?: boolean }>({})

  useEffect(() => {
    apiClient.get<ChannelOrder | ''>(`/api/storefront/orders/by-sales-order/${salesOrderId}`).then(async (r) => {
      if (r.data === '') return
      setOrder(r.data)
      const s = await apiClient.get<Shipment | ''>(`/api/storefront/orders/${r.data.id}/shipment`)
      const sh = s.data === '' ? null : s.data
      setShipment(sh)
      setShip({ carrier: sh?.carrier ?? '', trackingNo: sh?.trackingNo ?? '', trackingUrl: sh?.trackingUrl ?? '' })
    }).catch(() => undefined) // vitrin izni yok ya da vitrin siparişi değil: panel gösterilmez
    apiClient.get<{ code?: string; name?: string; simulated?: boolean }>('/api/storefront/orders/carrier').then((r) => setCarrier(r.data)).catch(() => undefined)
  }, [salesOrderId])

  if (!order || order.status !== 'PROCESSED') return null

  const shipAct = async (path: string, method: 'put' | 'post', body: unknown) => {
    try {
      const r = await apiClient[method]<Shipment>(`/api/storefront/orders/${order.id}/shipment${path}`, body)
      setShipment(r.data)
    } catch (err) {
      showNotification({ type: 'error', title: 'İşlem başarısız', message: errMessage(err) })
    }
  }
  const openLabel = async () => {
    const r = await apiClient.get(`/api/storefront/orders/${order.id}/shipment/label`, { responseType: 'blob' })
    window.open(URL.createObjectURL(r.data), '_blank')
  }
  const editable = !shipment || shipment.status === 'SHIPPED'
  return (
    <div className="card">
      <h4>Vitrin Sevkiyatı — {order.channelOrderNo}</h4>
      {shipment && <p>Durum: <strong>{SHIP_LABELS[shipment.status] ?? shipment.status}</strong>{shipment.trackingNo ? ` · Takip no: ${shipment.trackingNo}` : ''}</p>}
      {editable && (
        <div className="form-grid-2">
          <label>Kargo firması<input value={ship.carrier} maxLength={60} onChange={(e) => setShip({ ...ship, carrier: e.target.value })} /></label>
          <label>Takip no<input value={ship.trackingNo} maxLength={100} onChange={(e) => setShip({ ...ship, trackingNo: e.target.value })} /></label>
          <label className="doc-col-2">Takip adresi (https://...)<input value={ship.trackingUrl} maxLength={500} onChange={(e) => setShip({ ...ship, trackingUrl: e.target.value })} /></label>
        </div>
      )}
      <div className="card-actions">
        {!shipment && carrier.code && <button type="button" className="btn btn-primary" onClick={() => shipAct('/auto', 'post', {})}>{carrier.name} ile otomatik gönderi oluştur{carrier.simulated ? ' (SİMÜLASYON)' : ''}</button>}
        {shipment?.hasLabel && <button type="button" className="btn btn-secondary" onClick={openLabel}>Etiketi aç</button>}
        {editable && <button type="button" className="btn btn-primary" disabled={!ship.carrier.trim()} onClick={() => shipAct('', 'put', ship)}>{shipment ? 'Gönderiyi Güncelle' : 'Kargoya Verildi'}</button>}
        {shipment?.status === 'SHIPPED' && <button type="button" className="btn btn-secondary" onClick={() => shipAct('/status', 'post', { status: 'DELIVERED' })}>Teslim Edildi</button>}
        {shipment?.status === 'SHIPPED' && <button type="button" className="btn btn-secondary" onClick={() => shipAct('/status', 'post', { status: 'RETURNED' })}>İade Döndü</button>}
      </div>
    </div>
  )
}
