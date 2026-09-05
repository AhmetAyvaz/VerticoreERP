import { Warehouse as WarehouseIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Warehouse } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

const WAREHOUSE_TYPE_LABELS: Record<string, string> = {
  FIXED: 'Ana Depo / Merkez Depo',
  VEHICLE: 'Saha / Arac Deposu',
  TRANSIT: 'Transit / Sevk Deposu',
  SCRAP: 'Hurda / Zayi Deposu',
  CONSIGNMENT: 'Konsinye Deposu',
}

/** bkz. serp-spec.md SS3.3 (Depo Listesi) ve GÖREV bölüm 1 (madde 46) - eski Modal
 * (`WarehouseForm.tsx`) TAMAMEN kaldırıldı, yerine Müşteri/Tedarikçi/Ürün Kartı ile AYNI
 * (bkz. madde 44) tam sayfa, rotalanmış form (`WarehouseFormPage.tsx`,
 * `/inventory/warehouses/new` | `/:id/edit`) kondu. */
export function WarehouseListPage() {
  const navigate = useNavigate()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])

  const load = () => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }

  useEffect(load, [])

  const onDelete = async (warehouse: Warehouse) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/inventory/warehouses/${warehouse.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<Warehouse>[] = [
    {
      key: 'warehouseCode',
      header: 'Depo Kodu',
      accessor: (w) => w.warehouseCode,
      filterType: 'text',
      width: '140px',
      // bkz. PROGRESS madde 119 bölüm 1 - kayıt numarası ortak MAVİ `.doc-number-badge`.
      render: (w) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/inventory/warehouses/${w.id}/edit`)}>
          {w.warehouseCode}
        </button>
      ),
    },
    { key: 'warehouseName', header: 'Depo Adi', accessor: (w) => w.warehouseName, filterType: 'text' },
    {
      key: 'warehouseType',
      header: 'Tip',
      accessor: (w) => w.warehouseType,
      render: (w) => WAREHOUSE_TYPE_LABELS[w.warehouseType ?? ''] ?? w.warehouseType,
      filterType: 'enum',
      enumOptions: Object.keys(WAREHOUSE_TYPE_LABELS),
    },
    { key: 'responsibleName', header: 'Sorumlu', accessor: (w) => w.responsibleName, filterType: 'text' },
    { key: 'responsiblePhone', header: 'Telefon', accessor: (w) => w.responsiblePhone, filterType: 'text' },
    {
      key: 'isDefault',
      header: 'Varsayilan',
      accessor: (w) => (w.isDefault ? 'Evet' : 'Hayir'),
      filterType: 'enum',
      enumOptions: ['Evet', 'Hayir'],
      render: (w) => (w.isDefault ? <span className="status-badge status-approved">Varsayilan</span> : '-'),
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (w) => (w.isActive === false ? 'Pasif' : 'Aktif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      render: (w) => (
        <span className={`status-badge ${w.isActive === false ? 'status-default' : 'status-approved'}`}>
          {w.isActive === false ? 'Pasif' : 'Aktif'}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Depo Listesi']}
        title="Depo Listesi"
        badge={{ icon: WarehouseIcon, text: `Toplam: ${warehouses.length} Depo` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="WAREHOUSES" entityLabel="Depo" onImported={load} />
            <PermissionGuard permission="INVENTORY.WAREHOUSES.CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/inventory/warehouses/new')}>
                + Yeni Depo Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={warehouses}
        columns={columns}
        getRowId={(w) => w.id!}
        onEdit={(w) => navigate(`/inventory/warehouses/${w.id}/edit`)}
        editPermission="INVENTORY.WAREHOUSES.UPDATE"
        onDelete={onDelete}
        deletePermission="INVENTORY.WAREHOUSES.DELETE"
        selectable
        searchPlaceholder="Depo ara..."
        storageKey="table_warehouse_v1"
      />
    </div>
  )
}
