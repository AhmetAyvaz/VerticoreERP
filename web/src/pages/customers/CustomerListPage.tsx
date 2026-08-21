import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import { Users } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { CustomerForm } from './CustomerForm'

/**
 * bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 *
 * bkz. PROGRESS.md madde 40 - artik ayri AdvancedDataGrid degil, ortak
 * DataTable (pin + carh ikonuyla kolon gorunurlugu + kolon bazli filtre)
 * kullanilir. Cari Kodu/Unvan varsayilan olarak sola sabit (pinned) baslar,
 * Islemler her zaman sagda sabit. Storage anahtari "table_cust_v1" (eski
 * "grid_cust_v2" AdvancedDataGrid semasiyla uyumsuz - yeni sema
 * {visibility,pinned} seklinde).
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

  const columns: ColumnDef<Customer>[] = [
    { key: 'customerCode', header: 'Cari Kodu', accessor: (c) => c.customerCode ?? '-', filterType: 'text', width: '120px' },
    { key: 'companyName', header: 'Unvan', accessor: (c) => c.companyName, filterType: 'text', width: '220px' },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (c) => c.taxOffice ?? '-', filterType: 'text', width: '180px' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (c) => c.taxNumber ?? '-', filterType: 'text', width: '130px' },
    {
      key: 'isEfaturaUser',
      header: 'e-Fatura Tipi',
      width: '140px',
      accessor: (c) => (c.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'),
      filterType: 'enum',
      enumOptions: ['e-Fatura', 'e-Arsiv'],
      render: (c) => (
        <span className={`status-badge ${c.isEfaturaUser ? 'status-approved' : 'status-open'}`}>
          {c.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'}
        </span>
      ),
    },
    { key: 'defaultCity', header: 'Il', accessor: (c) => c.defaultCity ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultDistrict', header: 'Ilce', accessor: (c) => c.defaultDistrict ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultCountry', header: 'Ulke', accessor: (c) => c.defaultCountry ?? '-', filterType: 'text', width: '110px' },
    { key: 'email', header: 'E-Posta', accessor: (c) => c.email ?? '-', filterType: 'text', width: '200px' },
    { key: 'phone', header: 'Telefon', accessor: (c) => c.phone ?? '-', filterType: 'text', width: '140px' },
    {
      key: 'balance',
      header: 'Guncel Bakiye',
      width: '140px',
      accessor: (c) => c.balance ?? 0,
      filterType: 'numberRange',
      render: (c) => {
        const b = c.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    {
      key: 'currency',
      header: 'Para Birimi',
      accessor: (c) => c.currency ?? 'TRY',
      filterType: 'enum',
      enumOptions: ['TRY', 'USD', 'EUR', 'GBP'],
      width: '120px',
    },
    { key: 'riskLimit', header: 'Kredi Limiti', accessor: (c) => c.riskLimit ?? 0, filterType: 'numberRange', width: '140px', render: (c) => money(c.riskLimit) },
    {
      key: 'availableLimit',
      header: 'Kullanilabilir Limit',
      accessor: (c) => c.availableLimit ?? 0,
      filterType: 'numberRange',
      width: '160px',
      render: (c) => money(c.availableLimit),
    },
    {
      key: 'paymentTermDays',
      header: 'Odeme Vadesi',
      width: '130px',
      accessor: (c) => c.paymentTermDays ?? undefined,
      filterType: 'numberRange',
      render: (c) => (c.paymentTermDays != null ? `${c.paymentTermDays} gun` : '-'),
    },
    { key: 'customerGroupName', header: 'Musteri Grubu', accessor: (c) => c.customerGroupName ?? '-', filterType: 'text', width: '150px' },
    { key: 'salesmanCode', header: 'Satis Temsilcisi', accessor: (c) => c.salesmanCode ?? '-', filterType: 'text', width: '150px' },
    { key: 'specialCode', header: 'Ozel Kod', accessor: (c) => c.specialCode ?? '-', filterType: 'text', width: '120px' },
    {
      key: 'isActive',
      header: 'Durum',
      width: '100px',
      accessor: (c) => (c.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      render: (c) => <span className={`status-badge ${c.isActive ? 'status-approved' : 'status-default'}`}>{c.isActive ? 'Aktif' : 'Pasif'}</span>,
    },
    {
      key: 'lastTransactionDate',
      header: 'Son Islem Tarihi',
      width: '150px',
      accessor: (c) => (c.lastTransactionDate ? new Date(c.lastTransactionDate).toLocaleDateString('tr-TR') : '-'),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satis Yonetimi', 'Islemler', 'Musteri Listesi']}
        title="Musteriler"
        badge={{ icon: Users, text: `Toplam: ${customers.length} Kayit` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Ekle
          </button>
        }
      />
      <DataTable
        rows={customers}
        columns={columns}
        getRowId={(c) => c.id!}
        storageKey="table_cust_v1"
        onEdit={openEdit}
        onDelete={onDelete}
        selectable
        defaultPinnedKeys={['customerCode', 'companyName']}
        defaultHiddenKeys={[
          'taxOffice',
          'isEfaturaUser',
          'defaultCity',
          'defaultDistrict',
          'defaultCountry',
          'email',
          'phone',
          'riskLimit',
          'availableLimit',
          'paymentTermDays',
          'customerGroupName',
          'salesmanCode',
          'specialCode',
          'lastTransactionDate',
        ]}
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
