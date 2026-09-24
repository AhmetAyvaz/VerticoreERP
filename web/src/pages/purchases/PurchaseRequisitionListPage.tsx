import { confirmDialog } from '../../components/ConfirmDialog'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PurchaseRequisition, PurchaseRequisitionStatus } from '../../api/types'
import { CheckCircle2, ClipboardList, Pencil, RotateCcw, Send, ShoppingCart, Trash2, XCircle } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useAuth } from '../../auth/AuthContext'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

// bkz. kullanıcı talebi - tasarım Fatura/Sipariş Listesi ile TUTARLI hale getirildi
// (paylaşılan `.status-badge` sınıf ailesi, inline stil renkleri DEĞİL). PENDING_APPROVAL
// etiketi "Kaydedildi" oldu - Order/Invoice'daki AYNI anlamla (bkz. orderShared.ts
// ORDER_STATUS_LABELS) tutarlı: "Kaydet" artık TÜM belge tiplerinde Taslak'ı atlayıp
// buraya taşıyor, "birinin onayına gönderildi" DEĞİL sadece "kaydedildi" anlamına geliyor.
const STATUS_LABEL: Record<PurchaseRequisitionStatus, string> = {
  DRAFT: 'Taslak',
  PENDING_APPROVAL: 'Kaydedildi',
  APPROVED: 'Onaylandı',
  REJECTED: 'Reddedildi',
  CONVERTED_TO_ORDER: 'Siparişe Dönüştü',
}
const STATUS_BADGE_CLASS: Record<PurchaseRequisitionStatus, string> = {
  DRAFT: 'status-badge status-draft',
  PENDING_APPROVAL: 'status-badge status-default',
  APPROVED: 'status-badge status-approved',
  REJECTED: 'status-badge status-cancelled',
  CONVERTED_TO_ORDER: 'status-badge status-badge-purple',
}
const PRIORITY_LABEL: Record<string, string> = { NORMAL: 'Normal', ACIL: 'Acil', KRITIK: 'Kritik' }

export function PurchaseRequisitionListPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { role } = useAuth()
  const isAdminOrManager = role === 'ADMIN' || role === 'MANAGER'
  const [rows, setRows] = useState<PurchaseRequisition[]>([])
  const [loading, setLoading] = useState(true)
  const [rejectTarget, setRejectTarget] = useState<PurchaseRequisition | null>(null)
  const [rejectReason, setRejectReason] = useState('')

  const load = useCallback(() => {
    setLoading(true)
    apiClient
      .get<PurchaseRequisition[]>('/api/purchases/requisitions')
      .then((r) => setRows(r.data))
      .catch(() => showNotification({ type: 'error', title: 'Yüklenemedi', message: 'Satınalma talepleri alınamadı' }))
      .finally(() => setLoading(false))
  }, [showNotification])

  useEffect(load, [load])

  const act = async (id: number, path: string, body?: unknown) => {
    try {
      await apiClient.post(`/api/purchases/requisitions/${id}/${path}`, body)
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem başarısız', message: err.response?.data?.message ?? 'Hata' })
    }
  }

  const doDelete = async (id: number) => {
    if (!await confirmDialog('Bu taslak talep silinsin mi?')) return
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/purchases/requisitions/${id}`))
    if (ok) load()
  }

  const pending = useMemo(() => rows.filter((r) => r.status === 'PENDING_APPROVAL').length, [rows])

  const columns: ColumnDef<PurchaseRequisition>[] = [
    {
      key: 'requisitionNo',
      header: 'Talep No',
      accessor: (r) => r.requisitionNo ?? '-',
      filterType: 'text',
      searchable: true,
      width: '150px',
      // bkz. kullanıcı talebi - ayrı bir "Detay" butonu yerine (Fatura/İrsaliye Listesi'ndeki
      // AYNI `.doc-number-badge` deseni) belge numarasının kendisi tıklanabilir link.
      render: (r) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/purchases/requisitions/${r.id}`)}>
          {r.requisitionNo ?? '-'}
        </button>
      ),
    },
    { key: 'requestDate', header: 'Talep Tarihi', accessor: (r) => r.requestDate ?? '-', filterType: 'dateRange', width: '130px' },
    { key: 'requester', header: 'Talep Eden', accessor: (r) => r.requesterUserName ?? '-' },
    { key: 'dept', header: 'Birim', accessor: (r) => r.requesterDept ?? '-' },
    {
      key: 'priority',
      header: 'Öncelik',
      accessor: (r) => PRIORITY_LABEL[r.priority ?? 'NORMAL'] ?? r.priority ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(PRIORITY_LABEL),
      width: '100px',
      render: (r) => (
        <span style={{ color: r.priority === 'KRITIK' ? '#dc2626' : r.priority === 'ACIL' ? '#d97706' : undefined, fontWeight: r.priority && r.priority !== 'NORMAL' ? 700 : 400 }}>
          {PRIORITY_LABEL[r.priority ?? 'NORMAL']}
        </span>
      ),
    },
    { key: 'neededBy', header: 'İhtiyaç Tarihi', accessor: (r) => r.neededByDate ?? '-', filterType: 'dateRange', width: '130px' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => STATUS_LABEL[r.status ?? 'DRAFT'],
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      width: '150px',
      render: (r) => <span className={STATUS_BADGE_CLASS[r.status ?? 'DRAFT']}>{STATUS_LABEL[r.status ?? 'DRAFT']}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma Yönetimi', 'İşlemler', 'Satınalma Talepleri']}
        title="Satınalma Talepleri"
        subtitle="Departmanların ihtiyaç talepleri — tedarikçi/maliyet bilgisi olmadan girilir, onaylandıktan sonra siparişe dönüştürülür."
        badge={{ icon: ClipboardList, text: `${pending} onay bekliyor / ${rows.length} toplam` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/purchases/requisitions/new')}>
              + Yeni Talep
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        emptyMessage={loading ? 'Yükleniyor…' : 'Henüz talep yok.'}
        renderRowActions={(r) => (
          <div style={{ display: 'flex', gap: 4 }}>
            {r.status === 'DRAFT' && (
              <>
                <button type="button" title="Düzenle" onClick={() => navigate(`/purchases/requisitions/${r.id}`)}>
                  <Pencil size={16} />
                </button>
                <button type="button" title="Onaya Gönder" onClick={() => act(r.id!, 'submit')}>
                  <Send size={16} />
                </button>
                <button type="button" title="Sil" onClick={() => doDelete(r.id!)}>
                  <Trash2 size={16} />
                </button>
              </>
            )}
            {r.status === 'PENDING_APPROVAL' && (
              <>
                {isAdminOrManager && (
                  <>
                    <button type="button" title="Onayla" onClick={() => act(r.id!, 'approve')}>
                      <CheckCircle2 size={16} color="#16a34a" />
                    </button>
                    <button type="button" title="Reddet" onClick={() => { setRejectTarget(r); setRejectReason('') }}>
                      <XCircle size={16} color="#dc2626" />
                    </button>
                  </>
                )}
                <button type="button" title="Taslağa Geri Al" onClick={() => act(r.id!, 'revert-to-draft')}>
                  <RotateCcw size={16} />
                </button>
              </>
            )}
            {r.status === 'APPROVED' && (
              <button
                type="button"
                title="Siparişe Dönüştür"
                onClick={() => navigate(`/purchases/orders/new?fromRequisition=${r.id}`)}
              >
                <ShoppingCart size={16} color="#0369a1" />
              </button>
            )}
            {r.status === 'REJECTED' && (
              <button type="button" title="Taslağa Geri Al (revize et)" onClick={() => act(r.id!, 'revert-to-draft')}>
                <RotateCcw size={16} />
              </button>
            )}
          </div>
        )}
      />

      {rejectTarget && (
        <Modal title={`Talebi Reddet — ${rejectTarget.requisitionNo}`} onClose={() => setRejectTarget(null)}>
          <div style={{ display: 'grid', gap: 12 }}>
            <label>
              Red Gerekçesi
              <textarea value={rejectReason} onChange={(e) => setRejectReason(e.target.value)} rows={3} />
            </label>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
              <button type="button" onClick={() => setRejectTarget(null)}>Vazgeç</button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={async () => {
                  await act(rejectTarget.id!, 'reject', { reason: rejectReason || undefined })
                  setRejectTarget(null)
                }}
              >
                Reddet
              </button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  )
}
