import { Pencil, Tag, ToggleLeft, ToggleRight, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Campaign } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'

const TYPE_LABEL: Record<string, string> = {
  PERCENTAGE: 'Yüzde İndirim',
  AMOUNT: 'Tutar İndirim',
  TIERED: 'Kademeli',
  PROMOTION: 'Hediye Ürün',
  BASKET: 'Sepet Kampanyası',
}

/** bkz. PROGRESS madde 143 - Kampanyalar (`/pricing/campaigns`). Mevcut "Fiyat ve İndirimler"
 * (madde 126 - Cari Anlaşmalar/Fiyat Listeleri) motoruna additive katman: kod-tabanlı, cari-özel
 * OLMAYAN, kullanım limitli promosyonlar. */
export function CampaignsPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Campaign[]>([])

  const load = useCallback(() => {
    // bkz. UI/UX Yeniden Tasarım Paketi madde 8 - bitiş tarihi geçmiş kampanyalar artık bu listede
    // DEĞİL, Fiyat Override Geçmişi'nin "Süresi Dolan Tanımlar" bölümünde ("Yeniden Kullan" ile
    // yeni tarihle buraya geri döner).
    const today = new Date(); today.setHours(0, 0, 0, 0)
    apiClient.get<Campaign[]>('/api/v1/pricing/campaigns').then((res) =>
      setRows(res.data.filter((c) => !c.endDate || new Date(c.endDate) >= today)))
  }, [])
  useEffect(load, [load])

  const toggleActive = async (c: Campaign) => {
    try {
      await apiClient.post(`/api/v1/pricing/campaigns/${c.id}/status`, { isActive: !c.isActive })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: err.response?.data?.message ?? 'İşlem yapılamadı.' })
    }
  }

  const onDelete = async (c: Campaign) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/v1/pricing/campaigns/${c.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<Campaign>[] = [
    {
      key: 'code',
      header: 'Kod',
      accessor: (c) => c.code,
      filterType: 'text',
      width: '140px',
      render: (c) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/pricing/campaigns/${c.id}`)}>
          {c.code}
        </button>
      ),
    },
    { key: 'name', header: 'Kampanya Adı', accessor: (c) => c.name, filterType: 'text', width: 'minmax(200px, 1.4fr)' },
    {
      key: 'campaignType',
      header: 'Tür',
      accessor: (c) => TYPE_LABEL[c.campaignType] ?? c.campaignType,
      filterType: 'enum',
      enumOptions: Object.values(TYPE_LABEL),
      width: '170px',
    },
    { key: 'priority', header: 'Öncelik', accessor: (c) => c.priority ?? 1, filterType: 'numberRange', width: '130px' },
    {
      key: 'isStackable',
      header: 'Birleşir mi?',
      accessor: (c) => (c.isStackable ? 'Evet' : 'Hayır'),
      width: '165px',
    },
    { key: 'startDate', header: 'Başlangıç', accessor: (c) => (c.startDate ?? '').slice(0, 10), width: '140px' },
    { key: 'endDate', header: 'Bitiş', accessor: (c) => (c.endDate ?? '').slice(0, 10), width: '130px' },
    {
      key: 'usage',
      header: 'Kullanım',
      accessor: (c) => `${c.currentUsageCount ?? 0}${c.maxUsageLimit ? '/' + c.maxUsageLimit : ''}`,
      width: '130px',
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (c) => (c.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '130px',
      render: (c) => <span className={`status-badge ${c.isActive ? 'status-badge-green' : 'status-badge-gray'}`}>{c.isActive ? 'Aktif' : 'Pasif'}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Fiyat ve İndirimler', 'İşlemler', 'Kampanyalar']}
        title="Kampanyalar"
        badge={{ icon: Tag, text: `Toplam: ${rows.length}` }}
        actions={
          <PermissionGuard permission="PRICING">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/pricing/campaigns/new')}>
              + Yeni Kampanya
            </button>
          </PermissionGuard>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(c) => c.id!}
        searchPlaceholder="Kampanya ara..."
        storageKey="table_campaigns_v1"
        actionsWidth="120px"
        renderRowActions={(c) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', alignItems: 'center' }}>
            {/* bkz. PROGRESS madde 144/9 + yönerge madde E - çifte "Pasif Al/Aktif Yap" yerine
                mevcut duruma göre dinamik değişen TEK toggle (ToggleRight=aktif / ToggleLeft=pasif). */}
            <button type="button" className="icon-btn icon-btn-edit" title="Düzenle" onClick={() => navigate(`/pricing/campaigns/${c.id}`)}>
              <Pencil size={15} />
            </button>
            <button type="button" className="icon-btn" title={c.isActive ? 'Pasif Yap' : 'Aktif Yap'} onClick={() => toggleActive(c)}>
              {c.isActive
                ? <ToggleRight size={17} style={{ color: 'var(--color-success, #16a34a)' }} />
                : <ToggleLeft size={17} style={{ color: 'var(--color-text-muted)' }} />}
            </button>
            {(c.currentUsageCount ?? 0) === 0 && (
              <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => onDelete(c)}>
                <Trash2 size={15} />
              </button>
            )}
          </div>
        )}
      />
    </div>
  )
}
