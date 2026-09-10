import { CheckCircle2, FileSignature, GitBranch, Pause, Pencil, Play, Send, Trash2, XCircle } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CommercialAgreement } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS madde 126 FAZ 4 - "Cari Anlaşmalar" (/pricing/agreements). */
const STATUS_LABEL: Record<string, string> = {
  DRAFT: 'Taslak',
  PENDING_APPROVAL: 'Onay Bekliyor',
  ACTIVE: 'Aktif',
  SUSPENDED: 'Askıda',
  EXPIRED: 'Süresi Doldu',
  CANCELLED: 'İptal',
}
const STATUS_CLASS: Record<string, string> = {
  DRAFT: 'status-badge-gray',
  PENDING_APPROVAL: 'status-badge-amber',
  ACTIVE: 'status-badge-green',
  SUSPENDED: 'status-badge-purple',
  EXPIRED: 'status-badge-red',
  CANCELLED: 'status-badge-red',
}

/** bkz. PROGRESS madde 158 — {@code group=true} iken Grup Bazlı Anlaşmalar listelenir. */
export function AgreementsPage({ group = false }: { group?: boolean } = {}) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<CommercialAgreement[]>([])

  const uiBase = group ? '/pricing/group-agreements' : '/pricing/agreements'
  const listTitle = group ? 'Grup Bazlı Anlaşmalar' : 'Cari Anlaşmalar'

  const load = useCallback(() => {
    apiClient
      .get<CommercialAgreement[]>('/api/v1/pricing/agreements', { params: { scope: group ? 'GROUP' : 'PARTY' } })
      .then((res) => setRows(res.data))
  }, [group])
  useEffect(load, [load])

  const act = async (a: CommercialAgreement, action: string) => {
    try {
      await apiClient.post(`/api/v1/pricing/agreements/${a.id}/${action}`)
      load()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'İşlem Başarısız',
        message: err.response?.data?.message ?? 'İşlem yapılamadı.',
      })
    }
  }

  const onDelete = async (a: CommercialAgreement) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/v1/pricing/agreements/${a.id}`))
    if (ok) load()
  }

  const partyTypeLabel = (t: CommercialAgreement['partyType']) =>
    t === 'CUSTOMER' ? 'Müşteri'
      : t === 'SUPPLIER' ? 'Tedarikçi'
        : t === 'CUSTOMER_GROUP' ? 'Müşteri Grubu'
          : 'Tedarikçi Grubu'

  const columns: ColumnDef<CommercialAgreement>[] = [
    {
      key: 'agreementNo',
      header: 'Sözleşme No',
      accessor: (a) => `${a.agreementNo} v${a.version}`,
      filterType: 'text',
      width: '180px',
      render: (a) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`${uiBase}/${a.id}`)}>
          {a.agreementNo} <span style={{ opacity: 0.6 }}>v{a.version}</span>
        </button>
      ),
    },
    {
      key: 'partyType',
      header: group ? 'Grup Tipi' : 'Cari Tipi',
      accessor: (a) => partyTypeLabel(a.partyType),
      filterType: 'enum',
      enumOptions: group ? ['Müşteri Grubu', 'Tedarikçi Grubu'] : ['Müşteri', 'Tedarikçi'],
      width: '150px',
    },
    { key: 'partyName', header: group ? 'Grup' : 'Cari', accessor: (a) => a.partyName ?? `#${a.partyId}`, filterType: 'text', width: 'minmax(180px, 1.4fr)' },
    { key: 'currency', header: 'Para Br.', accessor: (a) => a.currency ?? 'TRY', width: '120px' },
    { key: 'priority', header: 'Öncelik', accessor: (a) => a.priority ?? 100, filterType: 'numberRange', width: '130px' },
    { key: 'validFrom', header: 'Başlangıç', accessor: (a) => (a.validFrom ?? '').slice(0, 10), width: '140px' },
    { key: 'validTo', header: 'Bitiş', accessor: (a) => (a.validTo ?? '').slice(0, 10), width: '130px' },
    {
      key: 'ruleCount',
      header: 'Kural',
      accessor: (a) => (a.rules ?? []).length,
      width: '110px',
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (a) => STATUS_LABEL[a.status ?? ''] ?? a.status,
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      width: '160px',
      render: (a) => (
        <span className={`status-badge ${STATUS_CLASS[a.status ?? ''] ?? 'status-badge-gray'}`}>
          {STATUS_LABEL[a.status ?? ''] ?? a.status}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Fiyat ve İndirimler', listTitle]}
        title={listTitle}
        badge={{ icon: FileSignature, text: `Toplam: ${rows.length}` }}
        actions={
          <PermissionGuard permission="PRICING">
            <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>
              + Yeni Anlaşma
            </button>
          </PermissionGuard>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(a) => a.id!}
        searchPlaceholder="Anlaşma ara..."
        storageKey={group ? 'table_group_agreements_v1' : 'table_agreements_v1'}
        actionsWidth="150px"
        renderRowActions={(a) => (
          <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center', flexWrap: 'wrap' }}>
            {/* bkz. yönerge madde 1.4 / E - metin butonları ikon-only + tooltip. */}
            <button type="button" className="icon-btn" title="Düzenle" onClick={() => navigate(`${uiBase}/${a.id}`)}>
              <Pencil size={16} />
            </button>
            {a.status === 'DRAFT' && (
              <button type="button" className="icon-btn" title="Onaya Gönder" onClick={() => act(a, 'submit')}>
                <Send size={16} />
              </button>
            )}
            {a.status === 'PENDING_APPROVAL' && (
              <>
                <button type="button" className="icon-btn" title="Onayla" onClick={() => act(a, 'approve')}>
                  <CheckCircle2 size={16} />
                </button>
                <button type="button" className="icon-btn icon-btn-danger" title="Reddet" onClick={() => act(a, 'reject')}>
                  <XCircle size={16} />
                </button>
              </>
            )}
            {a.status === 'ACTIVE' && (
              <button type="button" className="icon-btn" title="Askıya Al" onClick={() => act(a, 'suspend')}>
                <Pause size={16} />
              </button>
            )}
            {a.status === 'SUSPENDED' && (
              <button type="button" className="icon-btn" title="Devam Ettir" onClick={() => act(a, 'resume')}>
                <Play size={16} />
              </button>
            )}
            {(a.status === 'ACTIVE' || a.status === 'EXPIRED') && (
              <button type="button" className="icon-btn" title="Yeni Versiyon" onClick={() => act(a, 'new-version')}>
                <GitBranch size={16} />
              </button>
            )}
            {(a.status === 'DRAFT' || a.status === 'CANCELLED') && (
              <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => onDelete(a)}>
                <Trash2 size={16} />
              </button>
            )}
          </div>
        )}
      />
    </div>
  )
}
