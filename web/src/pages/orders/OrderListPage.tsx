import { confirmDialog, promptDialog } from '../../components/ConfirmDialog'
import { CheckCircle2, ClipboardList, FileOutput, FileText, Link2, Pencil, Save, Trash2, Truck, XCircle } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Order } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { ProgressBadge } from '../../components/ProgressBadge'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { type ModuleKind, ORDER_STATUS_LABELS, money, statusBadgeClass } from './orderShared'
import { BulkOrderActionsBar } from './BulkOrderActionsBar'
import { OrderConvertModal, type ConvertExtraFields } from './OrderConvertModal'
import { CHANNEL_FILTER_OPTIONS, CHANNEL_LABELS, ChannelOrdersTable, METHOD_LABELS, PAYMENT_LABELS } from './ChannelOrderPanels'

/** bkz. PROGRESS madde 116/118 - Satış/Satın Alma Siparişi Listesi (ortak bileşen). */
export function OrderListPage({ kind }: { kind: ModuleKind }) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()
  const [rows, setRows] = useState<Order[]>([])
  const [convertModal, setConvertModal] = useState<{ order: Order; target: 'delivery-note' | 'invoice' } | null>(null)
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  // bkz. PROGRESS Faz T / T3 - vitrin siparişleri bu ekranda: ödeme bekleyenler (havale/çek) ve sorunlular ayrı sekmede.
  const canChannel = kind === 'SALES' && hasPermission('STOREFRONT.ORDERS')
  const [tab, setTab] = useState<'orders' | 'awaiting' | 'problem'>('orders')
  const [attention, setAttention] = useState({ awaitingPayment: 0, problem: 0 })
  const loadAttention = useCallback(() => {
    if (canChannel) apiClient.get<{ awaitingPayment: number; problem: number }>('/api/storefront/orders/attention').then((r) => setAttention(r.data)).catch(() => undefined)
  }, [canChannel])
  useEffect(loadAttention, [loadAttention])

  const base = kind === 'SALES' ? '/api/sales/orders' : '/api/purchases/orders'
  const uiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const perm = kind === 'SALES' ? 'SALES.ORDERS' : 'PURCHASE.ORDERS'
  const chainType = kind === 'SALES' ? 'SALES_ORDER' : 'PURCHASE_ORDER'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'
  const title = kind === 'SALES' ? 'Satış Siparişleri' : 'Satın Alma Siparişleri'
  const dnUiBase = kind === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes'
  const invUiBase = kind === 'SALES' ? '/sales/invoices' : '/purchases/invoices'

  const load = useCallback(() => {
    apiClient.get<Order[]>(base).then((res) => setRows(res.data))
  }, [base])

  useEffect(load, [load])

  const runConvert = async (
    o: Order,
    target: 'delivery-note' | 'invoice',
    lines: { orderItemId: number; quantity: number }[],
    extra: ConvertExtraFields,
  ) => {
    const res = await apiClient.post<{ id: number; number: string }>(`${base}/${o.id}/convert-to-${target}`, { lines, ...extra })
    showNotification({ type: 'success', title: 'Taslak Oluşturuldu', message: `${res.data.number} oluşturuldu.` })
    load()
    navigate(target === 'delivery-note' ? dnUiBase : invUiBase)
  }

  const act = async (o: Order, action: string, confirmMsg?: string) => {
    if (confirmMsg && !await confirmDialog(confirmMsg)) return
    try {
      if (action === 'reject-approval') {
        const reason = await promptDialog('Red gerekçesi:')
        if (!reason) return
        await apiClient.post(`${base}/${o.id}/reject-approval`, { reason })
      } else {
        await apiClient.post(`${base}/${o.id}/${action}`)
      }
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: err.response?.data?.message ?? err.response?.data?.error ?? 'İşlem yapılamadı.' })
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
      width: '160px',
      render: (o) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`${uiBase}/${o.id}`)}>
          {o.orderNumber}
        </button>
      ),
    },
    { key: 'partyName', header: partyLabel, accessor: (o) => o.partyName, filterType: 'text' },
    ...(kind === 'SALES'
      ? [
          {
            key: 'source',
            header: 'Kaynak',
            accessor: (o: Order) => CHANNEL_LABELS[o.sourceChannel ?? 'SALES_ORDER'] ?? o.sourceChannel,
            filterType: 'enum',
            enumOptions: CHANNEL_FILTER_OPTIONS,
            width: '130px',
          } as ColumnDef<Order>,
          {
            key: 'payment',
            header: 'Ödeme',
            accessor: (o: Order) => (o.channelOrderNo ? `${METHOD_LABELS[o.paymentMethod ?? ''] ?? '—'} · ${PAYMENT_LABELS[o.paymentStatus ?? ''] ?? '—'}` : '—'),
            width: '190px',
          } as ColumnDef<Order>,
        ]
      : []),
    { key: 'salesRep', header: 'Plasiyer', accessor: (o) => o.salesRepresentativeLabel ?? '-', filterType: 'text', width: '160px' },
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
        // bkz. PROGRESS madde 155 FAZ 6 - sunucu toplamları (short-close farkında) varsa onları kullan.
        const total = o.totalQuantity ?? fulfillmentRatio(o).total
        const done = kind === 'SALES' ? (o.dispatchedQuantityTotal ?? fulfillmentRatio(o).done) : fulfillmentRatio(o).done
        return total === 0 ? '-' : <ProgressBadge done={done} total={total} />
      },
    },
    ...(kind === 'SALES'
      ? [
          {
            key: 'invoiceStatus',
            header: 'Fatura Durumu',
            accessor: (o: Order) =>
              (o.totalQuantity ?? 0) > 0 ? Math.round(((o.invoicedQuantityTotal ?? 0) / (o.totalQuantity ?? 1)) * 100) : 0,
            width: '150px',
            render: (o: Order) =>
              (o.totalQuantity ?? 0) === 0 ? '-' : <ProgressBadge done={o.invoicedQuantityTotal} total={o.totalQuantity} />,
          } as ColumnDef<Order>,
        ]
      : []),
    {
      key: 'relatedDocuments',
      header: 'Bağlı Belgeler',
      accessor: (o) => (o.relatedDocuments ?? []).map((d) => d.number).join(', '),
      width: '160px',
      render: (o) => (
        <RelatedDocsCell docs={o.relatedDocuments} onOpen={() => setChainDrawer({ type: chainType, id: o.id! })} />
      ),
    },
  ]

  const renderRowActions = (o: Order) => {
    const s = o.status
    const canConvert = s === 'APPROVED' || s === 'PARTIALLY_FULFILLED' || s === 'PARTIALLY_RECEIVED'
    const icon = (title: string, Icon: typeof FileText, onClick: () => void, danger = false) => (
      <button type="button" title={title} onClick={onClick} className={danger ? 'icon-btn icon-btn-danger' : 'icon-btn'}>
        <Icon size={16} />
      </button>
    )
    return (
      <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
        {/* bkz. PROGRESS madde 119 bölüm 5 - "Görüntüle" göz ikonu KALDIRILDI (mavi belge no
         * rozeti zaten detaya götürüyor); Fatura listesindeki gibi disk/"Kaydet" ikonu. */}
        {s === 'DRAFT' && hasPermission(`${perm}.UPDATE`) && icon('Düzenle', Pencil, () => navigate(`${uiBase}/${o.id}/edit`))}
        {s === 'DRAFT' && hasPermission(`${perm}.SUBMIT`) && icon('Kaydet', Save, () => act(o, 'submit-for-approval'))}
        {s === 'PENDING_APPROVAL' && hasPermission(`${perm}.APPROVE`) && icon('Onayla', CheckCircle2, () => act(o, 'approve'))}
        {s === 'PENDING_APPROVAL' &&
          hasPermission(`${perm}.APPROVE`) &&
          icon('Reddet (Taslağa Al)', XCircle, () => act(o, 'reject-approval'), true)}
        {canConvert &&
          hasPermission(`${perm}.CONVERT_DESPATCH`) &&
          icon('İrsaliyeye Dönüştür', Truck, () => setConvertModal({ order: o, target: 'delivery-note' }))}
        {canConvert &&
          hasPermission(`${perm}.CONVERT_INVOICE`) &&
          icon('Faturaya Dönüştür', FileOutput, () => setConvertModal({ order: o, target: 'invoice' }))}
        {s !== 'CANCELLED' &&
          s !== 'FULFILLED' &&
          hasPermission(`${perm}.CANCEL`) &&
          icon(
            'İptal Et',
            XCircle,
            () => act(o, 'cancel', 'Sipariş iptal edilecek; sevk edilmemiş rezervasyon/beklenen tedarik çözülecek. Emin misiniz?'),
            true,
          )}
        {(s === 'DRAFT' || s === 'CANCELLED') && hasPermission(`${perm}.DELETE`) && icon('Sil', Trash2, () => onDelete(o), true)}
        {icon('Bağlı Belgeler', Link2, () => setChainDrawer({ type: chainType, id: o.id! }))}
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={[kind === 'SALES' ? 'Satış' : 'Satın Alma', 'İşlemler', title]}
        title={title}
        badge={{ icon: ClipboardList, text: `Toplam: ${rows.length}` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <BulkOrderActionsBar kind={kind} selectedIds={selectedIds} rows={rows} onDone={() => { setSelectedIds(new Set()); load() }} />
            <PermissionGuard permission={`${perm}.CREATE`}>
              <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>
                + Yeni Sipariş
              </button>
            </PermissionGuard>
          </div>
        }
      />
      {canChannel && (
        <div className="pill-tabs" style={{ marginBottom: '0.75rem' }}>
          <button type="button" className={`pill-tab ${tab === 'orders' ? 'pill-tab-active' : ''}`} onClick={() => setTab('orders')}>Siparişler</button>
          <button type="button" className={`pill-tab ${tab === 'awaiting' ? 'pill-tab-active' : ''}`} onClick={() => setTab('awaiting')}>Ödeme Bekleyenler ({attention.awaitingPayment})</button>
          <button type="button" className={`pill-tab ${tab === 'problem' ? 'pill-tab-active' : ''}`} onClick={() => setTab('problem')}>Sorunlu ({attention.problem})</button>
        </div>
      )}
      {canChannel && tab === 'awaiting' && (
        <ChannelOrdersTable statuses="PAYMENT_PENDING,PAYMENT_VERIFYING" storageKey="table_channel_awaiting_v1" emptyMessage="Ödeme bekleyen vitrin siparişi yok." onChanged={() => { load(); loadAttention() }} />
      )}
      {canChannel && tab === 'problem' && (
        <ChannelOrdersTable statuses="ERROR,STOCK_WAITING" storageKey="table_channel_problem_v1" emptyMessage="Sorunlu vitrin siparişi yok." onChanged={() => { load(); loadAttention() }} />
      )}
      {(!canChannel || tab === 'orders') && (
        <DataTable
          rows={rows}
          columns={columns}
          getRowId={(o) => o.id!}
          renderRowActions={renderRowActions}
          actionsWidth="300px"
          selectable
          onSelectionChange={setSelectedIds}
          searchPlaceholder="Sipariş ara..."
          storageKey={`table_order_${kind.toLowerCase()}_v3`}
        />
      )}
      {convertModal && (
        <OrderConvertModal
          order={convertModal.order}
          target={convertModal.target}
          kind={kind}
          onClose={() => setConvertModal(null)}
          onConvert={(lines, extra) => runConvert(convertModal.order, convertModal.target, lines, extra)}
        />
      )}
      {chainDrawer && (
        <RelatedDocumentsDrawer type={chainDrawer.type} id={chainDrawer.id} onClose={() => setChainDrawer(null)} />
      )}
    </div>
  )
}
