import { Warehouse as WarehouseIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Warehouse } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { WarehouseForm } from './WarehouseForm'

const WAREHOUSE_TYPE_LABELS: Record<string, string> = {
  FIXED: 'Ana Depo / Merkez Depo',
  VEHICLE: 'Saha / Arac Deposu',
  TRANSIT: 'Transit / Sevk Deposu',
  SCRAP: 'Hurda / Zayi Deposu',
  CONSIGNMENT: 'Konsinye Deposu',
}

/** bkz. serp-spec.md SS3.3 (Depo Listesi) ve GÖREV bölüm 4 (Depo Modülü Refactoring) -
 * satir ici ekleme formu kaldirildi, yerine sag ustte "+ Yeni Depo Ekle" + modal (Musteri/
 * Tedarikci/Urun ile ayni Tek Form Kaynagi deseni). */
export function WarehouseListPage() {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [editingId, setEditingId] = useState<number | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }

  useEffect(load, [])

  const openNew = () => {
    setEditingId(undefined)
    setModalOpen(true)
  }

  const openEdit = (warehouse: Warehouse) => {
    setEditingId(warehouse.id)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (warehouse: Warehouse) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/inventory/warehouses/${warehouse.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<Warehouse>[] = [
    { key: 'warehouseCode', header: 'Depo Kodu', accessor: (w) => w.warehouseCode, filterType: 'text', width: '130px' },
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
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Depo Listesi']}
        title="Depo Listesi"
        badge={{ icon: WarehouseIcon, text: `Toplam: ${warehouses.length} Depo` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Depo Ekle
          </button>
        }
      />
      <DataTable
        rows={warehouses}
        columns={columns}
        getRowId={(w) => w.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        selectable
        searchPlaceholder="Depo ara..."
        storageKey="table_warehouse_v1"
        defaultPinnedKeys={['warehouseCode', 'warehouseName']}
      />
      {modalOpen && (
        <Modal title={editingId ? 'Depo Duzenle' : 'Yeni Depo'} onClose={() => setModalOpen(false)}>
          <WarehouseForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
