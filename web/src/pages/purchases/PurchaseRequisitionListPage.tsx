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

const STATUS_LABEL: Record<PurchaseRequisitionStatus, string> = {
  DRAFT: 'Taslak',
  PENDING_APPROVAL: 'Onaya Gönderildi',
  APPROVED: 'Onaylandı',
  REJECTED: 'Reddedildi',
  CONVERTED_TO_ORDER: 'Siparişe Dönüştü',
}
const STATUS_COLOR: Record<PurchaseRequisitionStatus, string> = {
  DRAFT: '#6b7280',
  PENDING_APPROVAL: '#d97706',
  APPROVED: '#16a34a',
  REJECTED: '#dc2626',
  CONVERTED_TO_ORDER: '#7c3aed',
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
    if (!window.confirm('Bu taslak talep silinsin mi?')) return
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/purchases/requisitions/${id}`))
    if (ok) load()
  }

  const pending = useMemo(() => rows.filter((r) => r.status === 'PENDING_APPROVAL').length, [rows])

  const columns: ColumnDef<PurchaseRequisition>[] = [
    { key: 'requisitionNo', header: 'Talep No', accessor: (r) => r.requisitionNo ?? '-', filterType: 'text', searchable: true, width: '150px' },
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
      render: (r) => (
        <span style={{ padding: '2px 8px', borderRadius: 999, fontSize: 12, color: '#fff', background: STATUS_COLOR[r.status ?? 'DRAFT'] }}>
          {STATUS_LABEL[r.status ?? 'DRAFT']}
        </span>
      ),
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
          <button type="button" className="btn btn-primary" onClick={() => navigate('/purchases/requisitions/new')}>
            + Yeni Talep
          </button>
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
                  <Pencil size={15} />
                </button>
                <button type="button" title="Onaya Gönder" onClick={() => act(r.id!, 'submit')}>
                  <Send size={15} />
                </button>
                <button type="button" title="Sil" onClick={() => doDelete(r.id!)}>
                  <Trash2 size={15} />
                </button>
              </>
            )}
            {r.status === 'PENDING_APPROVAL' && (
              <>
                <button type="button" title="Detay" onClick={() => navigate(`/purchases/requisitions/${r.id}`)}>
                  <ClipboardList size={15} />
                </button>
                {isAdminOrManager && (
                  <>
                    <button type="button" title="Onayla" onClick={() => act(r.id!, 'approve')}>
                      <CheckCircle2 size={15} color="#16a34a" />
                    </button>
                    <button type="button" title="Reddet" onClick={() => { setRejectTarget(r); setRejectReason('') }}>
                      <XCircle size={15} color="#dc2626" />
                    </button>
                  </>
                )}
                <button type="button" title="Taslağa Geri Al" onClick={() => act(r.id!, 'revert-to-draft')}>
                  <RotateCcw size={15} />
                </button>
              </>
            )}
            {(r.status === 'APPROVED' || r.status === 'CONVERTED_TO_ORDER') && (
              <button type="button" title="Detay" onClick={() => navigate(`/purchases/requisitions/${r.id}`)}>
                <ClipboardList size={15} />
              </button>
            )}
            {r.status === 'APPROVED' && (
              <button
                type="button"
                title="Siparişe Dönüştür"
                onClick={() => navigate(`/purchases/orders/new?fromRequisition=${r.id}`)}
              >
                <ShoppingCart size={15} color="#7c3aed" />
              </button>
            )}
            {r.status === 'REJECTED' && (
              <button type="button" title="Taslağa Geri Al (revize et)" onClick={() => act(r.id!, 'revert-to-draft')}>
                <RotateCcw size={15} />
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
