import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { CustomerForm } from './CustomerForm'

/**
 * bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 */
export function CustomerListPage() {
  const [customers, setCustomers] = useState<Customer[]>([])
  const [searchParams, setSearchParams] = useSearchParams()
  const [editingId, setEditingId] = useState<number | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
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

  const openEdit = (customer: Customer) => {
    setEditingId(customer.id)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (customer: Customer) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/sales/customers/${customer.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<Customer>[] = [
    { key: 'customerCode', header: 'Kod', accessor: (c) => c.customerCode, filterType: 'text' },
    { key: 'companyName', header: 'Unvan', accessor: (c) => c.companyName, filterType: 'text' },
    { key: 'taxNumber', header: 'Vergi No', accessor: (c) => c.taxNumber, filterType: 'text' },
    { key: 'riskLimit', header: 'Risk Limiti', accessor: (c) => c.riskLimit ?? 0, filterType: 'numberRange' },
    { key: 'balance', header: 'Bakiye', accessor: (c) => c.balance ?? 0, filterType: 'numberRange' },
  ]

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2>Musteriler</h2>
        <button type="button" className="btn btn-primary" onClick={openNew}>
          + Ekle
        </button>
      </div>
      <DataTable
        rows={customers}
        columns={columns}
        getRowId={(c) => c.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Musteri ara..."
      />
      {modalOpen && (
        <Modal title={editingId ? 'Musteri Duzenle' : 'Yeni Musteri'} onClose={() => setModalOpen(false)} wide>
          <CustomerForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
