import { ListTree, Pencil, ToggleLeft, ToggleRight, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PriceList } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

/**
 * bkz. PROGRESS madde 126 FAZ 4 - "Fiyat Listeleri" (/pricing/price-lists). VertiCore Indigo/Blue
 * standardı: PageHeader + DataTable + status rozetleri. Satır -> detay/düzenleme sayfası.
 */
const STATUS_LABEL: Record<string, string> = {
  DRAFT: 'Taslak',
  ACTIVE: 'Aktif',
  PASSIVE: 'Pasif',
  EXPIRED: 'Süresi Doldu',
}
const STATUS_CLASS: Record<string, string> = {
  DRAFT: 'status-badge-gray',
  ACTIVE: 'status-badge-green',
  PASSIVE: 'status-badge-amber',
  EXPIRED: 'status-badge-red',
}

/** bkz. PROGRESS madde 158 F8 (spec §4.1) - ACTIVE listede valid_to 7 gün içindeyse "Bitişe X Gün Var".
 * Döner: kalan gün sayısı (0..7) veya null (rozet gösterilmez). */
function daysUntilExpiry(pl: PriceList): number | null {
  if (pl.status !== 'ACTIVE' || !pl.validTo) return null
  const end = new Date(pl.validTo).getTime()
  if (Number.isNaN(end)) return null
  const days = Math.ceil((end - Date.now()) / 86_400_000)
  return days >= 0 && days <= 7 ? days : null
}

export function PriceListsPage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState<PriceList[]>([])

  const load = useCallback(() => {
    // bkz. UI/UX Yeniden Tasarım Paketi madde 8 - süresi dolmuş (EXPIRED) fiyat listeleri artık bu
    // listede DEĞİL, Fiyat ve İndirimler > Raporlar > Fiyat Override Geçmişi'nin "Süresi Dolan
    // Tanımlar" bölümünde görünür ("Yeniden Kullan" ile yeni tarihle buraya geri dönebilirler).
    apiClient.get<PriceList[]>('/api/v1/pricing/price-lists').then((res) => setRows(res.data.filter((r) => r.status !== 'EXPIRED')))
  }, [])
  useEffect(load, [load])

  const onDelete = async (pl: PriceList) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/v1/pricing/price-lists/${pl.id}`))
    if (ok) load()
  }

  const setStatus = async (pl: PriceList, status: string) => {
    await apiClient.post(`/api/v1/pricing/price-lists/${pl.id}/status`, { status })
    load()
  }

  const columns: ColumnDef<PriceList>[] = [
    {
      key: 'code',
      header: 'Kod',
      accessor: (r) => r.code,
      filterType: 'text',
      width: '160px',
      render: (r) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/pricing/price-lists/${r.id}`)}>
          {r.code}
        </button>
      ),
    },
    { key: 'name', header: 'Ad', accessor: (r) => r.name, filterType: 'text', width: 'minmax(200px, 1.4fr)' },
    {
      key: 'priceType',
      header: 'Tip',
      accessor: (r) => (r.priceType === 'SALES' ? 'Satış' : 'Satın Alma'),
      filterType: 'enum',
      enumOptions: ['Satış', 'Satın Alma'],
      width: '150px',
      render: (r) => (
        <span className={`status-badge ${r.priceType === 'SALES' ? 'status-badge-blue' : 'status-badge-purple'}`}>
          {r.priceType === 'SALES' ? 'Satış' : 'Satın Alma'}
        </span>
      ),
    },
    { key: 'currency', header: 'Para Birimi', accessor: (r) => r.currency ?? 'TRY', width: '150px' },
    { key: 'priority', header: 'Öncelik', accessor: (r) => r.priority ?? 10, filterType: 'numberRange', width: '130px' },
    { key: 'itemCount', header: 'Satır', accessor: (r) => r.itemCount ?? 0, filterType: 'numberRange', width: '110px' },
    {
      key: 'isDefault',
      header: 'Varsayılan',
      accessor: (r) => (r.isDefault ? 'Evet' : 'Hayır'),
      filterType: 'enum',
      enumOptions: ['Evet', 'Hayır'],
      width: '150px',
      render: (r) => (r.isDefault ? <span className="status-badge status-badge-green">Varsayılan</span> : '-'),
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => STATUS_LABEL[r.status ?? ''] ?? r.status,
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      width: '210px',
      render: (r) => {
        const d = daysUntilExpiry(r)
        return (
          <span style={{ display: 'inline-flex', gap: 4, flexWrap: 'wrap' }}>
            <span className={`status-badge ${STATUS_CLASS[r.status ?? ''] ?? 'status-badge-gray'}`}>
              {STATUS_LABEL[r.status ?? ''] ?? r.status}
            </span>
            {d !== null && (
              <span className="status-badge status-badge-amber" title={`Geçerlilik bitiş: ${r.validTo?.slice(0, 10)}`}>
                ⚠️ Bitişe {d === 0 ? 'bugün' : `${d} gün`} var
              </span>
            )}
          </span>
        )
      },
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Fiyat ve İndirimler', 'İşlemler', 'Fiyat Listeleri']}
        title="Fiyat Listeleri"
        badge={{ icon: ListTree, text: `Toplam: ${rows.length}` }}
        actions={
          <PermissionGuard permission="PRICING">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/pricing/price-lists/new')}>
              + Yeni Fiyat Listesi
            </button>
          </PermissionGuard>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        searchPlaceholder="Fiyat listesi ara..."
        storageKey="table_price_lists_v1"
        renderRowActions={(r) => (
          <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
            {/* bkz. yönerge madde 1.4 / E - metin butonları ikon-only + tooltip; Aktif/Pasif tek toggle. */}
            <button type="button" className="icon-btn" title="Düzenle" onClick={() => navigate(`/pricing/price-lists/${r.id}`)}>
              <Pencil size={16} />
            </button>
            <button type="button" className="icon-btn" title={r.status === 'ACTIVE' ? 'Pasifleştir' : 'Aktifleştir'}
              onClick={() => setStatus(r, r.status === 'ACTIVE' ? 'PASSIVE' : 'ACTIVE')}>
              {r.status === 'ACTIVE'
                ? <ToggleRight size={17} style={{ color: 'var(--color-success, #16a34a)' }} />
                : <ToggleLeft size={17} style={{ color: 'var(--color-text-muted)' }} />}
            </button>
            <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => onDelete(r)}>
              <Trash2 size={16} />
            </button>
          </div>
        )}
        actionsWidth="120px"
      />
    </div>
  )
}
