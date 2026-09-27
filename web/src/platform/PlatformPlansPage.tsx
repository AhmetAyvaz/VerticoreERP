import { Package, Pencil, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { PageHeader } from '../components/PageHeader'
import { confirmDialog } from '../components/ConfirmDialog'
import { useNotification } from '../layout/NotificationContext'
import { MODULE_LABEL } from './platformLabels'

export interface WorkflowOverride { documentType: string; fromState: string; toState: string; active: boolean }
export interface Plan { code: string; name: string; description: string | null; modules: string[]; parameters: Record<string, string>; workflowOverrides: WorkflowOverride[] }
export const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

/** Paketler: şirketlere uygulanan modül + varsayılan parametre setleri. Oluşturma/düzenleme uzun sürdüğü için ayrı sayfada (bkz. PlatformPlanFormPage). */
export function PlatformPlansPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Plan[]>([])

  const load = useCallback(() => {
    apiClient.get<Plan[]>('/api/platform/plans').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])

  const remove = async (p: Plan) => {
    if (!(await confirmDialog(`"${p.name}" paketini silmek istediğinize emin misiniz?`))) return
    try {
      await apiClient.delete(`/api/platform/plans/${p.code}`)
      load()
      showNotification({ type: 'success', title: 'Silindi', message: `${p.name} paketi silindi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Silinemedi', message: errMsg(e, 'Bu paket bir şirkette kullanımda olabilir.') })
    }
  }

  const columns: ColumnDef<Plan>[] = [
    {
      key: 'name',
      header: 'Paket',
      accessor: (p) => p.name,
      filterType: 'text',
      searchable: true,
      render: (p) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/platform/plans/${p.code}/edit`)}>
          {p.name}
        </button>
      ),
    },
    { key: 'code', header: 'Kod', accessor: (p) => p.code, filterType: 'text', width: '140px' },
    { key: 'modules', header: 'Modüller', accessor: (p) => p.modules.map((m) => MODULE_LABEL[m] ?? m).join(', '), filterType: 'text' },
    {
      key: 'params',
      header: 'Parametre Varsayılanı',
      accessor: (p) => String(Object.keys(p.parameters).length),
      filterType: 'text',
      width: '170px',
      render: (p) => (Object.keys(p.parameters).length ? `${Object.keys(p.parameters).length} parametre` : '—'),
    },
  ]

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Paketler']}
        title="Paketler"
        subtitle="Şirketlere uygulanan modül + varsayılan parametre setleri. Bir şirkete paket uygulamak için Şirketler > Paket & Erişim'i kullanın."
        badge={{ icon: Package, text: `${rows.length} paket` }}
        actions={<button type="button" className="btn btn-primary" onClick={() => navigate('/platform/plans/new')}>+ Paket Oluştur</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(p) => p.code}
        searchPlaceholder="Paket ara..."
        storageKey="table_platform_plans_v1"
        emptyMessage="Henüz paket tanımlanmadı."
        renderRowActions={(p) => (
          <>
            <button type="button" title="Düzenle" onClick={() => navigate(`/platform/plans/${p.code}/edit`)}>
              <Pencil size={16} />
            </button>
            <button type="button" title="Sil" onClick={() => remove(p)}>
              <Trash2 size={16} />
            </button>
          </>
        )}
      />
    </div>
  )
}
