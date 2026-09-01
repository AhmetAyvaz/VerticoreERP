import { ClipboardList } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Order } from '../../api/types'
import { ActionsMenu } from '../../components/ActionsMenu'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { type ModuleKind, ORDER_STATUS_LABELS, money, qty, statusBadgeClass } from './orderShared'
import { OrderConvertModal } from './OrderConvertModal'

/** bkz. PROGRESS madde 116 bölüm 30 - Satış/Satın Alma Siparişi Listesi (ortak bileşen). */
export function OrderListPage({ kind }: { kind: ModuleKind }) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()
  const [rows, setRows] = useState<Order[]>([])
  const [convertModal, setConvertModal] = useState<{ order: Order; target: 'delivery-note' | 'invoice' } | null>(null)

  const base = kind === 'SALES' ? '/api/sales/orders' : '/api/purchases/orders'
  const uiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const perm = kind === 'SALES' ? 'SALES.ORDERS' : 'PURCHASE.ORDERS'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'
  const title = kind === 'SALES' ? 'Satış Siparişleri' : 'Satın Alma Siparişleri'
  const dnUiBase = kind === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes'
  const invUiBase = kind === 'SALES' ? '/sales/invoices' : '/purchases/invoices'

  const load = useCallback(() => {
    apiClient.get<Order[]>(base).then((res) => setRows(res.data))
  }, [base])

  useEffect(load, [load])

  const runConvert = async (o: Order, target: 'delivery-note' | 'invoice', lines: { orderItemId: number; quantity: number }[]) => {
    const res = await apiClient.post<{ id: number; number: string }>(`${base}/${o.id}/convert-to-${target}`, { lines })
    showNotification({ type: 'success', title: 'Taslak Oluşturuldu', message: `${res.data.number} oluşturuldu.` })
    load()
    navigate(target === 'delivery-note' ? dnUiBase : invUiBase)
  }

  const act = async (o: Order, action: string, confirmMsg?: string) => {
    if (confirmMsg && !window.confirm(confirmMsg)) return
    try {
      if (action === 'reject-approval') {
        const reason = window.prompt('Red gerekçesi:')
        if (!reason) return
        await apiClient.post(`${base}/${o.id}/reject-approval`, { reason })
      } else {
        await apiClient.post(`${base}/${o.id}/${action}`)
      }
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: err.response?.data?.error ?? err.response?.data?.message ?? 'İşlem yapılamadı.' })
    }
  }

  const onDelete = async (o: Order) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`${base}/${o.id}`))
    if (ok) load()
  }

  const fulfillmentRatio = (o: Order) => {
    let total = 0
    let done = 0
    for (const it of o.items ?? []) {
      total += Number(it.quantity ?? 0)
      done += kind === 'SALES' ? Number(it.dispatchedQuantity ?? 0) : Number(it.receivedQuantity ?? 0)
    }
    return { total, done, pct: total === 0 ? 0 : Math.round((done / total) * 100) }
  }

  const columns: ColumnDef<Order>[] = [
    {
      key: 'orderNumber',
      header: 'Sipariş No',
      accessor: (o) => o.orderNumber,
      width: '150px',
      render: (o) => (
        <button type="button" className="table-link" onClick={() => navigate(`${uiBase}/${o.id}`)}>
          {o.orderNumber}
        </button>
      ),
    },
    { key: 'partyName', header: partyLabel, accessor: (o) => o.partyName, filterType: 'text' },
    { key: 'orderDate', header: 'Tarih', accessor: (o) => o.orderDate, filterType: 'dateRange', width: '120px' },
    {
      key: 'deliveryDate',
      header: kind === 'SALES' ? 'Vaat Edilen Teslim' : 'Beklenen Teslim',
      accessor: (o) => o.promisedDeliveryDate ?? o.expectedDeliveryDate,
      filterType: 'dateRange',
      width: '150px',
    },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (o) => o.grandTotal ?? 0,
      render: (o) => `${money(o.grandTotal)} ${o.currency ?? 'TRY'}`,
      width: '150px',
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (o) => ORDER_STATUS_LABELS[o.status ?? ''] ?? o.status,
      filterType: 'enum',
      enumOptions: Object.values(ORDER_STATUS_LABELS),
      width: '160px',
      render: (o) => <span className={statusBadgeClass(o.status)}>{ORDER_STATUS_LABELS[o.status ?? ''] ?? o.status}</span>,
    },
    {
      key: 'fulfillment',
      header: kind === 'SALES' ? 'Sevk Durumu' : 'Mal Kabul Durumu',
      accessor: (o) => fulfillmentRatio(o).pct,
      width: '150px',
      render: (o) => {
        const f = fulfillmentRatio(o)
        return (
          <span title={`${qty(f.done)} / ${qty(f.total)}`}>
            {f.total === 0 ? '-' : `${qty(f.done)} / ${qty(f.total)} (%${f.pct})`}
          </span>
        )
      },
    },
    {
      key: 'linked',
      header: 'Bağlı Belgeler',
      accessor: (o) => `${o.linkedDeliveryNoteCount ?? 0}/${o.linkedInvoiceCount ?? 0}`,
      render: (o) => `İrs: ${o.linkedDeliveryNoteCount ?? 0} · Fat: ${o.linkedInvoiceCount ?? 0}`,
      width: '140px',
    },
  ]

  const renderRowActions = (o: Order) => {
    const s = o.status
    const canConvert = s === 'APPROVED' || s === 'PARTIALLY_FULFILLED' || s === 'PARTIALLY_RECEIVED'
    const items = [
      { key: 'submit', label: 'Onaya Gönder', hidden: s !== 'DRAFT' || !hasPermission(`${perm}.SUBMIT`), onClick: () => act(o, 'submit-for-approval') },
      { key: 'approve', label: 'Onayla', hidden: s !== 'PENDING_APPROVAL' || !hasPermission(`${perm}.APPROVE`), onClick: () => act(o, 'approve') },
      { key: 'reject', label: 'Reddet (Taslağa Al)', hidden: s !== 'PENDING_APPROVAL' || !hasPermission(`${perm}.APPROVE`), onClick: () => act(o, 'reject-approval') },
      {
        key: 'to-dn',
        label: 'İrsaliyeye Dönüştür',
        hidden: !canConvert || !hasPermission(`${perm}.CONVERT_DESPATCH`),
        onClick: () => setConvertModal({ order: o, target: 'delivery-note' }),
      },
      {
        key: 'to-inv',
        label: 'Faturaya Dönüştür',
        hidden: !canConvert || !hasPermission(`${perm}.CONVERT_INVOICE`),
        onClick: () => setConvertModal({ order: o, target: 'invoice' }),
      },
      {
        key: 'edit',
        label: 'Düzenle',
        hidden: s !== 'DRAFT' || !hasPermission(`${perm}.UPDATE`),
        onClick: () => navigate(`${uiBase}/${o.id}/edit`),
      },
      {
        key: 'cancel',
        label: 'İptal Et',
        danger: true,
        hidden: s === 'CANCELLED' || s === 'FULFILLED' || !hasPermission(`${perm}.CANCEL`),
        onClick: () => act(o, 'cancel', 'Sipariş iptal edilecek; sevk edilmemiş rezervasyon/beklenen tedarik çözülecek. Emin misiniz?'),
      },
      {
        key: 'delete',
        label: 'Sil',
        danger: true,
        hidden: (s !== 'DRAFT' && s !== 'CANCELLED') || !hasPermission(`${perm}.DELETE`),
        onClick: () => onDelete(o),
      },
    ]
    return <ActionsMenu items={items} />
  }

  return (
    <div>
      <PageHeader
        breadcrumb={[kind === 'SALES' ? 'Satış' : 'Satın Alma', 'İşlemler', title]}
        title={title}
        badge={{ icon: ClipboardList, text: `Toplam: ${rows.length}` }}
        actions={
          <PermissionGuard permission={`${perm}.CREATE`}>
            <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>
              + Yeni Sipariş
            </button>
          </PermissionGuard>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(o) => o.id!}
        renderRowActions={renderRowActions}
        selectable
        searchPlaceholder="Sipariş ara..."
        storageKey={`table_order_${kind.toLowerCase()}_v1`}
        defaultPinnedKeys={['orderNumber', 'partyName']}
      />
      {convertModal && (
        <OrderConvertModal
          order={convertModal.order}
          target={convertModal.target}
          kind={kind}
          onClose={() => setConvertModal(null)}
          onConvert={(lines) => runConvert(convertModal.order, convertModal.target, lines)}
        />
      )}
    </div>
  )
}
