import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { CreditCard, Pencil, Plus, Power } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

interface Provider {
  id: number
  name: string
  code?: string
  commissionRate: number
  commissionVatRate: number
  receivableAccount: string
  settlementBankAccountId?: number
  settlementDay?: number
  isActive: boolean
}

/**
 * bkz. "UI/UX Standardizasyonu, Sayfa Yapılandırması ve Refactoring Yönergesi" madde F -
 * Yemek Çeki Firma Listesi (`/finance/meal-tickets`). "Firma Ekle" tam sayfa forma yönlendirir;
 * dönem mutabakatı ayrı sayfada (`/finance/meal-tickets/reconciliation`).
 */
export function MealTicketProvidersPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Provider[]>([])

  const load = () => apiClient.get<Provider[]>('/api/finance/meal-tickets/providers').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const toggleActive = async (p: Provider) => {
    try {
      await apiClient.patch(`/api/finance/meal-tickets/providers/${p.id}/status`, null, { params: { active: !p.isActive } })
      showNotification({ type: 'success', title: p.isActive ? 'Pasife Alındı' : 'Aktifleştirildi', message: p.name })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Durum değiştirilemedi' })
    }
  }

  const columns: ColumnDef<Provider>[] = [
    { key: 'name', header: 'Firma', accessor: (p) => p.name, filterType: 'text', searchable: true },
    { key: 'code', header: 'Kod', accessor: (p) => p.code ?? '-', filterType: 'text', searchable: true, width: '120px' },
    { key: 'commissionRate', header: 'Komisyon %', accessor: (p) => p.commissionRate, filterType: 'numberRange', render: (p) => <span style={{ display: 'block', textAlign: 'right' }}>{p.commissionRate}</span>, width: '120px' },
    { key: 'commissionVatRate', header: 'Komisyon KDV %', accessor: (p) => p.commissionVatRate, filterType: 'numberRange', render: (p) => <span style={{ display: 'block', textAlign: 'right' }}>{p.commissionVatRate}</span>, width: '140px' },
    { key: 'receivableAccount', header: 'Alacak Hesabı', accessor: (p) => p.receivableAccount, filterType: 'text', width: '130px' },
    { key: 'settlementDay', header: 'Hakediş Günü', accessor: (p) => p.settlementDay ?? '-', width: '120px' },
    {
      key: 'isActive', header: 'Durum', accessor: (p) => (p.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum', enumOptions: ['Aktif', 'Pasif'],
      render: (p) => <span className={`status-badge ${p.isActive ? 'status-approved' : 'status-cancelled'}`}>{p.isActive ? 'AKTİF' : 'PASİF'}</span>,
    },
  ]

  const renderRowActions = (p: Provider) => (
    <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
      <button type="button" className="icon-btn" title="Düzenle" onClick={() => navigate(`/finance/meal-tickets/providers/${p.id}/edit`)}>
        <Pencil size={16} />
      </button>
      <button type="button" className="icon-btn" title={p.isActive ? 'Pasife Al' : 'Aktifleştir'} onClick={() => toggleActive(p)}>
        <Power size={16} style={{ color: p.isActive ? 'var(--color-success, #16a34a)' : 'var(--color-text-muted)' }} />
      </button>
    </div>
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Kurulum', 'Yemek Çeki Firma Listesi']}
        title="Yemek Çeki Firma Listesi"
        badge={{ icon: CreditCard, text: `${rows.filter((p) => p.isActive).length} Aktif Firma` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/finance/meal-tickets/providers/new')}>
              <Plus size={14} /> Firma Ekle
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(p) => p.id}
        renderRowActions={renderRowActions}
        actionsWidth="110px"
        searchPlaceholder="Firma ara…"
        storageKey="table_meal_ticket_providers_v1"
        emptyMessage="Henüz yemek çeki firması tanımlanmadı."
      />
    </div>
  )
}
