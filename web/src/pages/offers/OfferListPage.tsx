import { FileText } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Offer } from '../../api/types'
import { ActionsMenu } from '../../components/ActionsMenu'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { type ModuleKind, OFFER_STATUS_LABELS, money, statusBadgeClass } from '../orders/orderShared'

/** bkz. PROGRESS madde 116 bölüm 32 - Satış/Satın Alma Teklifi Listesi (ortak bileşen). */
export function OfferListPage({ kind }: { kind: ModuleKind }) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()
  const [rows, setRows] = useState<Offer[]>([])

  const base = kind === 'SALES' ? '/api/sales/offers' : '/api/purchases/offers'
  const uiBase = kind === 'SALES' ? '/sales/offers' : '/purchases/offers'
  const perm = kind === 'SALES' ? 'SALES.OFFERS' : 'PURCHASE.OFFERS'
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
        navigate(`${kind === 'SALES' ? '/sales/orders' : '/purchases/orders'}/${res.data.id}`)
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
      width: '150px',
      render: (o) => (
        <button type="button" className="table-link" onClick={() => navigate(`${uiBase}/${o.id}`)}>
          {o.offerNumber}
        </button>
      ),
    },
    { key: 'partyName', header: partyLabel, accessor: (o) => o.partyName, filterType: 'text' },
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
      key: 'convertedOrderId',
      header: 'Bağlı Sipariş',
      accessor: (o) => o.convertedOrderId ?? '',
      render: (o) =>
        o.convertedOrderId ? (
          <button
            type="button"
            className="table-link"
            onClick={() => navigate(`${kind === 'SALES' ? '/sales/orders' : '/purchases/orders'}/${o.convertedOrderId}`)}
          >
            #{o.convertedOrderId}
          </button>
        ) : (
          '-'
        ),
      width: '120px',
    },
  ]

  const renderRowActions = (o: Offer) => {
    const s = o.status
    const items = [
      { key: 'send', label: 'Gönder', hidden: s !== 'DRAFT' || !hasPermission(`${perm}.SEND`), onClick: () => act(o, 'send') },
      { key: 'accept', label: 'Kabul Et', hidden: s !== 'SENT' || !hasPermission(`${perm}.ACCEPT`), onClick: () => act(o, 'accept') },
      { key: 'reject', label: 'Reddet', hidden: s !== 'SENT' || !hasPermission(`${perm}.REJECT`), onClick: () => act(o, 'reject') },
      {
        key: 'convert',
        label: 'Siparişe Dönüştür',
        hidden: s !== 'ACCEPTED' || !hasPermission(`${perm}.CONVERT_ORDER`),
        onClick: () => act(o, 'convert-to-order'),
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
        hidden: s === 'CONVERTED_TO_ORDER' || s === 'CANCELLED' || !hasPermission(`${perm}.CANCEL`),
        onClick: () => act(o, 'cancel', 'Teklif iptal edilecek. Emin misiniz?'),
      },
      {
        key: 'delete',
        label: 'Sil',
        danger: true,
        hidden: !!o.convertedOrderId || !hasPermission(`${perm}.DELETE`),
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
        storageKey={`table_offer_${kind.toLowerCase()}_v1`}
        defaultPinnedKeys={['offerNumber', 'partyName']}
      />
    </div>
  )
}
