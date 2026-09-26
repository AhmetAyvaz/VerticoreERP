import { UserRound } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { SalesRepresentative } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

const EMPLOYMENT_LABELS: Record<string, string> = {
  INTERNAL: 'Bordrolu',
  EXTERNAL: 'Acente',
}

/** bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi Listesi (Müşteri Listesi deseni). */
export function SalesRepresentativeListPage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState<SalesRepresentative[]>([])

  const load = () => {
    apiClient.get<SalesRepresentative[]>('/api/sales-representatives').then((res) => setRows(res.data))
  }
  useEffect(load, [])

  const onDelete = async (r: SalesRepresentative) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/sales-representatives/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<SalesRepresentative>[] = [
    {
      key: 'code',
      header: 'Plasiyer Kodu',
      accessor: (r) => r.code,
      filterType: 'text',
      width: '150px',
      // bkz. PROGRESS madde 119 bölüm 1 - kayıt numarası ortak MAVİ `.doc-number-badge`.
      render: (r) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/sales/representatives/${r.id}/edit`)}>
          {r.code}
        </button>
      ),
    },
    {
      key: 'fullName',
      header: 'Ad Soyad',
      accessor: (r) => r.fullName ?? `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim(),
      filterType: 'text',
    },
    {
      key: 'employmentType',
      header: 'Tip',
      accessor: (r) => EMPLOYMENT_LABELS[r.employmentType ?? ''] ?? r.employmentType,
      filterType: 'enum',
      enumOptions: Object.values(EMPLOYMENT_LABELS),
      width: '120px',
    },
    { key: 'phone', header: 'Telefon', accessor: (r) => r.phone ?? '-', filterType: 'text', width: '140px' },
    { key: 'email', header: 'E-posta', accessor: (r) => r.email ?? '-', filterType: 'text' },
    { key: 'region', header: 'Bölge', accessor: (r) => r.region ?? '-', filterType: 'text', width: '150px' },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (r) => (r.isActive === false ? 'Pasif' : 'Aktif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '110px',
      render: (r) => (
        <span className={`status-badge ${r.isActive === false ? 'status-default' : 'status-approved'}`}>
          {r.isActive === false ? 'Pasif' : 'Aktif'}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satış Yönetimi', 'Kurulum', 'Plasiyer Listesi']}
        title="Plasiyer Listesi"
        badge={{ icon: UserRound, text: `Toplam: ${rows.length}` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="SALES_REPS" entityLabel="Plasiyer" onImported={load} />
            <PermissionGuard permission="SALES.REPS.CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/sales/representatives/new')}>
                + Yeni Plasiyer Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={(r) => navigate(`/sales/representatives/${r.id}/edit`)}
        editPermission="SALES.REPS.UPDATE"
        onDelete={onDelete}
        deletePermission="SALES.REPS.DELETE"
        selectable
        searchPlaceholder="Plasiyer ara..."
        storageKey="table_sales_reps_v1"
      />
    </div>
  )
}
