import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { SupplierForm } from './SupplierForm'

/**
 * bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 */
export function SupplierListPage() {
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [searchParams, setSearchParams] = useSearchParams()
  const [editingId, setEditingId] = useState<number | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }

  useEffect(load, [])

  useEffect(() => {
    if (searchParams.get('openNew') === '1') {
      setEditingId(undefined)
      setModalOpen(true)
      searchParams.delete('openNew')
      setSearchParams(searchParams, { replace: true })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const openNew = () => {
    setEditingId(undefined)
    setModalOpen(true)
  }

  const openEdit = (supplier: Supplier) => {
    setEditingId(supplier.id)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (supplier: Supplier) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/purchases/suppliers/${supplier.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<Supplier>[] = [
    { key: 'supplierCode', header: 'Kod', accessor: (s) => s.supplierCode, filterType: 'text' },
    { key: 'companyName', header: 'Unvan', accessor: (s) => s.companyName, filterType: 'text' },
    { key: 'taxNumber', header: 'Vergi No', accessor: (s) => s.taxNumber, filterType: 'text' },
    { key: 'iban', header: 'IBAN', accessor: (s) => s.iban, filterType: 'text' },
    { key: 'balance', header: 'Bakiye', accessor: (s) => s.balance ?? 0, filterType: 'numberRange' },
  ]

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2>Tedarikciler</h2>
        <button type="button" className="btn btn-primary" onClick={openNew}>
          + Ekle
        </button>
      </div>
      <DataTable
        rows={suppliers}
        columns={columns}
        getRowId={(s) => s.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Tedarikci ara..."
      />
      {modalOpen && (
        <Modal title={editingId ? 'Tedarikci Duzenle' : 'Yeni Tedarikci'} onClose={() => setModalOpen(false)} wide>
          <SupplierForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
