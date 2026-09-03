import { ChevronDown, ShoppingCart } from 'lucide-react'
import { useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Offer, Order } from '../../api/types'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'
import type { ModuleKind } from '../orders/orderShared'

/**
 * bkz. PROGRESS madde 123 bölüm 2 - Teklif Listesi "Toplu İşlemler" dropdown'ı. "Tek Siparişte
 * Birleştir": aynı cariye ait KABUL EDİLMİŞ tekliflerin kalemlerini TEK sipariş taslağında toplar
 * (backend `bulk/merge-to-order`; her teklif CONVERTED_TO_ORDER'a çekilir, join satırları kurulur).
 */
export function BulkOfferActionsBar({
  kind,
  selectedIds,
  rows,
  onDone,
}: {
  kind: ModuleKind
  selectedIds: Set<string | number>
  rows: Offer[]
  onDone: () => void
}) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const triggerRef = useRef<HTMLButtonElement>(null)

  const ids = [...selectedIds].map(Number)
  const count = ids.length
  const base = kind === 'SALES' ? '/api/sales/offers' : '/api/purchases/offers'
  const orderUiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const partyOf = (o: Offer) => (kind === 'SALES' ? o.customerId : o.supplierId)
  const selectedRows = rows.filter((o) => o.id != null && selectedIds.has(o.id))

  const onTriggerClick = () => {
    if (count === 0) {
      showNotification({ type: 'warning', title: 'Seçim Gerekli', message: 'Lütfen önce tablodan en az bir teklif seçiniz.' })
      return
    }
    setOpen((v) => !v)
  }

  const mergeToOrder = async () => {
    setOpen(false)
    if (new Set(selectedRows.map(partyOf)).size > 1) {
      showNotification({
        type: 'error',
        title: 'Birleştirilemez',
        message: 'Farklı carilere ait teklifler tek bir siparişte toplanamaz!',
      })
      return
    }
    if (selectedRows.some((o) => o.status !== 'ACCEPTED')) {
      showNotification({
        type: 'error',
        title: 'Birleştirilemez',
        message: 'Yalnızca KABUL EDİLMİŞ teklifler tek bir siparişte birleştirilebilir.',
      })
      return
    }
    setBusy(true)
    try {
      const res = await apiClient.post<Order>(`${base}/bulk/merge-to-order`, { ids })
      showNotification({
        type: 'success',
        title: 'Sipariş Oluşturuldu',
        message: `${res.data.orderNumber ?? ''} — ${count} teklif birleştirildi.`,
      })
      onDone()
      navigate(`${orderUiBase}/${res.data.id}`)
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Birleştirilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Teklifler birleştirilemedi.',
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="no-print" style={{ position: 'relative', display: 'inline-block' }}>
      <button ref={triggerRef} type="button" className="btn btn-secondary" disabled={busy} onClick={onTriggerClick}>
        Toplu İşlemler {count > 0 && `(${count})`} <ChevronDown size={14} />
      </button>
      <PortalMenu open={open && count > 0} anchorRef={triggerRef} onClose={() => setOpen(false)} align="left" minWidth={240}>
        <button type="button" className="dropdown-item" onClick={mergeToOrder}>
          <ShoppingCart size={14} /> Tek Siparişte Birleştir
        </button>
      </PortalMenu>
    </div>
  )
}
