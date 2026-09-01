import { CheckCircle2, FileText, Link2, Pencil, Send, ShoppingCart, Trash2, XCircle } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Offer } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { type ModuleKind, OFFER_STATUS_LABELS, money, statusBadgeClass } from '../orders/orderShared'

/** bkz. PROGRESS madde 116/118 - Satış/Satın Alma Teklifi Listesi (ortak bileşen). */
export function OfferListPage({ kind }: { kind: ModuleKind }) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()
  const [rows, setRows] = useState<Offer[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)

  const base = kind === 'SALES' ? '/api/sales/offers' : '/api/purchases/offers'
  const uiBase = kind === 'SALES' ? '/sales/offers' : '/purchases/offers'
  const perm = kind === 'SALES' ? 'SALES.OFFERS' : 'PURCHASE.OFFERS'
  const chainType = kind === 'SALES' ? 'SALES_OFFER' : 'PURCHASE_OFFER'
  const orderUiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'
  const title = kind === 'SALES' ? 'Satış Teklifleri' : 'Satın Alma Teklifleri'

  const load = useCallback(() => {
    apiClient.get<Offer[]>(base).then((res) => setRows(res.data))
  }, [base])

  useEffect(load, [load])

  const act = async (o: Offer, action: string, confirmMsg?: string) => {
    if (confirmMsg && !window.confirm(confirmMsg)) return
    try {
      if (action === 'convert-to-order') {
        const res = await apiClient.post<{ id: number }>(`${base}/${o.id}/convert-to-order`, {})
        showNotification({ type: 'success', title: 'Siparişe Dönüştürüldü', message: `Sipariş oluşturuldu (#${res.data.id}).` })
        navigate(`${orderUiBase}/${res.data.id}`)
        return
      }
      await apiClient.post(`${base}/${o.id}/${action}`)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: err.response?.data?.error ?? err.response?.data?.message ?? 'İşlem yapılamadı.' })
    }
  }

  const onDelete = async (o: Offer) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`${base}/${o.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<Offer>[] = [
    {
      key: 'offerNumber',
      header: 'Teklif No',
      accessor: (o) => o.offerNumber,
      width: '160px',
      render: (o) => (
        <button
          type="button"
          className="doc-number-badge"
          onClick={() => navigate(`${uiBase}/${o.id}`)}
        >
          {o.offerNumber}
        </button>
      ),
    },
    { key: 'partyName', header: partyLabel, accessor: (o) => o.partyName, filterType: 'text' },
    { key: 'salesRep', header: 'Plasiyer', accessor: (o) => o.salesRepresentativeLabel ?? '-', filterType: 'text', width: '160px' },
    { key: 'offerDate', header: 'Tarih', accessor: (o) => o.offerDate, filterType: 'dateRange', width: '120px' },
    { key: 'validUntilDate', header: 'Son Geçerlilik', accessor: (o) => o.validUntilDate, filterType: 'dateRange', width: '130px' },
    { key: 'revisionNo', header: 'Rev.', accessor: (o) => o.revisionNo ?? 0, width: '70px' },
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
      accessor: (o) => OFFER_STATUS_LABELS[o.status ?? ''] ?? o.status,
      filterType: 'enum',
      enumOptions: Object.values(OFFER_STATUS_LABELS),
      width: '150px',
      render: (o) => <span className={statusBadgeClass(o.status)}>{OFFER_STATUS_LABELS[o.status ?? ''] ?? o.status}</span>,
    },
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

  const renderRowActions = (o: Offer) => {
    const s = o.status
    const icon = (title: string, Icon: typeof FileText, onClick: () => void, danger = false) => (
      <button type="button" title={title} onClick={onClick} className={danger ? 'icon-btn icon-btn-danger' : 'icon-btn'}>
        <Icon size={16} />
      </button>
    )
    return (
      <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
        {icon('Görüntüle', FileText, () => navigate(`${uiBase}/${o.id}`))}
        {s === 'DRAFT' && hasPermission(`${perm}.UPDATE`) && icon('Düzenle', Pencil, () => navigate(`${uiBase}/${o.id}/edit`))}
        {s === 'DRAFT' && hasPermission(`${perm}.SEND`) && icon('Kaydet', Send, () => act(o, 'send'))}
        {s === 'SENT' && hasPermission(`${perm}.ACCEPT`) && icon('Kabul Et', CheckCircle2, () => act(o, 'accept'))}
        {s === 'SENT' && hasPermission(`${perm}.REJECT`) && icon('Reddet', XCircle, () => act(o, 'reject'), true)}
        {s === 'ACCEPTED' &&
          hasPermission(`${perm}.CONVERT_ORDER`) &&
          icon('Siparişe Dönüştür', ShoppingCart, () => act(o, 'convert-to-order'))}
        {s !== 'CONVERTED_TO_ORDER' &&
          s !== 'CANCELLED' &&
          hasPermission(`${perm}.CANCEL`) &&
          icon('İptal Et', XCircle, () => act(o, 'cancel', 'Teklif iptal edilecek. Emin misiniz?'), true)}
        {s === 'DRAFT' && !o.convertedOrderId && hasPermission(`${perm}.DELETE`) && icon('Sil', Trash2, () => onDelete(o), true)}
        {icon('Bağlı Belgeler', Link2, () => setChainDrawer({ type: chainType, id: o.id! }))}
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={[kind === 'SALES' ? 'Satış' : 'Satın Alma', 'İşlemler', title]}
        title={title}
        badge={{ icon: FileText, text: `Toplam: ${rows.length}` }}
        actions={
          <PermissionGuard permission={`${perm}.CREATE`}>
            <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>
              + Yeni Teklif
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
        searchPlaceholder="Teklif ara..."
        storageKey={`table_offer_${kind.toLowerCase()}_v2`}
        defaultPinnedKeys={['offerNumber', 'partyName']}
      />
      {chainDrawer && (
        <RelatedDocumentsDrawer type={chainDrawer.type} id={chainDrawer.id} onClose={() => setChainDrawer(null)} />
      )}
    </div>
  )
}
