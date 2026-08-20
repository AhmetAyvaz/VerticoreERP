import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import { AdvancedDataGrid, type GridColumnDef } from '../../components/AdvancedDataGrid'
import { deleteWithConfirm } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { CustomerForm } from './CustomerForm'

/**
 * bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 *
 * bkz. PROGRESS.md madde 37 - AdvancedDataGrid'e (TanStack Table, kolon
 * gorunurlugu + surukle-birak siralama + localStorage kalicilik) gecirildi.
 * Tum kolonlar madde 37'de tanimlanan "MUSTERI TABLOSU KOLONLARI" listesiyle
 * birebir eslesir - "Son Islem Tarihi" haric hepsi (o da CustomerController.
 * list()'te ayrica hesaplanip embed edilir). Storage anahtari "grid_cust_v1" -
 * kolon kumesi degisirse (yeni alan eklenirse) surum yukseltilmeli (orn. v2),
 * boylece eski/uyumsuz localStorage cache'i otomatik gecersiz sayilir.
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

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: GridColumnDef<Customer>[] = [
    // --- Temel Bilgiler ---
    { key: 'customerCode', header: 'Cari Kodu', accessor: (c) => c.customerCode ?? '-' },
    { key: 'companyName', header: 'Unvan / Cari Adi', accessor: (c) => c.companyName },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (c) => c.taxOffice ?? '-' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (c) => c.taxNumber ?? '-' },
    {
      key: 'isEfaturaUser',
      header: 'e-Fatura Tipi',
      accessor: (c) => (
        <span className={`status-badge ${c.isEfaturaUser ? 'status-approved' : 'status-open'}`}>
          {c.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'}
        </span>
      ),
    },
    { key: 'defaultCity', header: 'Il', accessor: (c) => c.defaultCity ?? '-' },
    { key: 'defaultDistrict', header: 'Ilce', accessor: (c) => c.defaultDistrict ?? '-' },
    { key: 'defaultCountry', header: 'Ulke', accessor: (c) => c.defaultCountry ?? '-' },
    { key: 'email', header: 'E-Posta', accessor: (c) => c.email ?? '-' },
    { key: 'phone', header: 'Telefon', accessor: (c) => c.phone ?? '-' },
    // --- Finansal (sag hizali) ---
    {
      key: 'balance',
      header: 'Guncel Bakiye',
      align: 'right',
      accessor: (c) => {
        const b = c.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    { key: 'currency', header: 'Para Birimi', align: 'right', accessor: (c) => c.currency ?? 'TRY' },
    { key: 'riskLimit', header: 'Kredi Limiti', align: 'right', accessor: (c) => money(c.riskLimit) },
    { key: 'availableLimit', header: 'Kullanilabilir Limit', align: 'right', accessor: (c) => money(c.availableLimit) },
    {
      key: 'paymentTermDays',
      header: 'Odeme Vadesi',
      align: 'right',
      accessor: (c) => (c.paymentTermDays != null ? `${c.paymentTermDays} gun` : '-'),
    },
    // --- Operasyonel ---
    { key: 'customerGroup', header: 'Musteri Grubu', accessor: (c) => c.customerGroup ?? '-' },
    { key: 'salesmanCode', header: 'Satis Temsilcisi', accessor: (c) => c.salesmanCode ?? '-' },
    { key: 'specialCode', header: 'Ozel Kod', accessor: (c) => c.specialCode ?? '-' },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (c) => (
        <span className={`status-badge ${c.isActive ? 'status-approved' : 'status-default'}`}>{c.isActive ? 'Aktif' : 'Pasif'}</span>
      ),
    },
    {
      key: 'lastTransactionDate',
      header: 'Son Islem Tarihi',
      accessor: (c) => (c.lastTransactionDate ? new Date(c.lastTransactionDate).toLocaleDateString('tr-TR') : '-'),
    },
  ]

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2>Musteriler</h2>
        <button type="button" className="btn btn-primary" onClick={openNew}>
          + Ekle
        </button>
      </div>
      <AdvancedDataGrid data={customers} columns={columns} storageKey="grid_cust_v1" onEdit={openEdit} onDelete={onDelete} />
      {modalOpen && (
        <Modal title={editingId ? 'Musteri Duzenle' : 'Yeni Musteri'} onClose={() => setModalOpen(false)} wide>
          <CustomerForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
