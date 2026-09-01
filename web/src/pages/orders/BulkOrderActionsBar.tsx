import { CheckCircle2, ChevronDown, FileOutput, Truck } from 'lucide-react'
import { useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Order } from '../../api/types'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import type { ModuleKind } from './orderShared'

interface BulkActionResult {
  succeeded: number[]
  failed: { id: number; reason: string }[]
}

/**
 * bkz. PROGRESS madde 123 bölüm 1 - Sipariş Listesi "Toplu İşlemler" dropdown'ı.
 *  - Tek İrsaliyede / Tek Faturada Birleştir: aynı cariye ait ONAYLI siparişlerin kalan
 *    kalemlerini TEK belge taslağında toplar (backend `bulk/merge-to-*`, join satırları kurulur).
 *  - Toplu Onayla: seçili taslak/onay-bekleyen siparişleri topluca ONAYLI'ya çeker.
 * Farklı cari kontrolü hem burada (hızlı geri bildirim) hem backend'de zorlanır.
 */
export function BulkOrderActionsBar({
  kind,
  selectedIds,
  rows,
  onDone,
}: {
  kind: ModuleKind
  selectedIds: Set<string | number>
  rows: Order[]
  onDone: () => void
}) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const triggerRef = useRef<HTMLButtonElement>(null)

  const ids = [...selectedIds].map(Number)
  const count = ids.length
  const base = kind === 'SALES' ? '/api/sales/orders' : '/api/purchases/orders'
  const partyOf = (o: Order) => (kind === 'SALES' ? o.customerId : o.supplierId)
  const selectedRows = rows.filter((o) => o.id != null && selectedIds.has(o.id))

  const onTriggerClick = () => {
    if (count === 0) {
      showNotification({ type: 'warning', title: 'Seçim Gerekli', message: 'Lütfen önce tablodan en az bir sipariş seçiniz.' })
      return
    }
    setOpen((v) => !v)
  }

  const merge = async (target: 'invoice' | 'delivery-note') => {
    setOpen(false)
    if (new Set(selectedRows.map(partyOf)).size > 1) {
      showNotification({
        type: 'error',
        title: 'Birleştirilemez',
        message: 'Farklı carilere ait siparişler tek bir irsaliye veya faturada birleştirilemez!',
      })
      return
    }
    setBusy(true)
    try {
      const res = await apiClient.post<{ id: number; number: string }>(`${base}/bulk/merge-to-${target}`, {
        ids,
        documentDate: todayLocalDate(),
      })
      showNotification({
        type: 'success',
        title: 'Taslak Oluşturuldu',
        message: `${res.data.number} — ${count} sipariş birleştirildi.`,
      })
      onDone()
      navigate(
        target === 'invoice'
          ? kind === 'SALES'
            ? '/sales/invoices'
            : '/purchases/invoices'
          : kind === 'SALES'
            ? '/sales/delivery-notes'
            : '/purchases/delivery-notes',
      )
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Birleştirilemedi',
        message: err.response?.data?.error ?? err.response?.data?.message ?? 'Siparişler birleştirilemedi.',
      })
    } finally {
      setBusy(false)
    }
  }

  const bulkApprove = async () => {
    setOpen(false)
    setBusy(true)
    try {
      const res = await apiClient.post<BulkActionResult>(`${base}/bulk/approve`, { ids })
      const parts = [`${res.data.succeeded.length} sipariş onaylandı`]
      if (res.data.failed.length > 0) {
        parts.push(`${res.data.failed.length} başarısız (${res.data.failed.map((f) => `#${f.id}: ${f.reason}`).join('; ')})`)
      }
      showNotification({
        type: res.data.failed.length > 0 ? 'warning' : 'success',
        title: 'Toplu Onaylama Tamamlandı',
        message: parts.join(' — '),
      })
      onDone()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Toplu Onaylama Başarısız',
        message: err.response?.data?.message ?? 'Toplu onaylama sırasında hata oluştu.',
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
      <PortalMenu open={open && count > 0} anchorRef={triggerRef} onClose={() => setOpen(false)} align="left" minWidth={260}>
        <button type="button" className="dropdown-item" onClick={() => merge('delivery-note')}>
          <Truck size={14} /> Tek İrsaliyede Birleştir
        </button>
        <button type="button" className="dropdown-item" onClick={() => merge('invoice')}>
          <FileOutput size={14} /> Tek Faturada Birleştir
        </button>
        <button type="button" className="dropdown-item" onClick={bulkApprove}>
          <CheckCircle2 size={14} /> Toplu Onayla
        </button>
      </PortalMenu>
    </div>
  )
}
