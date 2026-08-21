import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import { Factory } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SupplierForm } from './SupplierForm'

/**
 * bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 *
 * bkz. PROGRESS.md madde 40 - artik ayri AdvancedDataGrid degil, ortak
 * DataTable (pin + carh ikonuyla kolon gorunurlugu + kolon bazli filtre)
 * kullanilir. Tedarikci Kodu/Unvan varsayilan olarak sola sabit (pinned)
 * baslar, Islemler her zaman sagda sabit. Storage anahtari "table_supp_v1"
 * (eski "grid_supp_v2" AdvancedDataGrid semasiyla uyumsuz).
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

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: ColumnDef<Supplier>[] = [
    { key: 'supplierCode', header: 'Tedarikci Kodu', accessor: (s) => s.supplierCode ?? '-', filterType: 'text', width: '140px' },
    { key: 'companyName', header: 'Unvan', accessor: (s) => s.companyName, filterType: 'text', width: '220px' },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (s) => s.taxOffice ?? '-', filterType: 'text', width: '180px' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (s) => s.taxNumber ?? '-', filterType: 'text', width: '130px' },
    {
      key: 'isEfaturaUser',
      header: 'e-Fatura Mukellefiyeti',
      width: '160px',
      accessor: (s) => (s.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'),
      filterType: 'enum',
      enumOptions: ['e-Fatura', 'e-Arsiv'],
      render: (s) => (
        <span className={`status-badge ${s.isEfaturaUser ? 'status-approved' : 'status-open'}`}>
          {s.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'}
        </span>
      ),
    },
    { key: 'defaultCity', header: 'Il', accessor: (s) => s.defaultCity ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultDistrict', header: 'Ilce', accessor: (s) => s.defaultDistrict ?? '-', filterType: 'text', width: '120px' },
    { key: 'email', header: 'E-Posta', accessor: (s) => s.email ?? '-', filterType: 'text', width: '200px' },
    { key: 'phone', header: 'Telefon', accessor: (s) => s.phone ?? '-', filterType: 'text', width: '140px' },
    {
      key: 'balance',
      header: 'Guncel Bakiye',
      width: '140px',
      accessor: (s) => s.balance ?? 0,
      filterType: 'numberRange',
      render: (s) => {
        const b = s.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    {
      key: 'currency',
      header: 'Para Birimi',
      accessor: (s) => s.currency ?? 'TRY',
      filterType: 'enum',
      enumOptions: ['TRY', 'USD', 'EUR', 'GBP'],
      width: '120px',
    },
    { key: 'iban', header: 'Banka IBAN', accessor: (s) => s.iban ?? '-', filterType: 'text', width: '220px' },
    {
      key: 'paymentTermDays',
      header: 'Odeme Vadesi',
      width: '130px',
      accessor: (s) => s.paymentTermDays ?? undefined,
      filterType: 'numberRange',
      render: (s) => (s.paymentTermDays != null ? `${s.paymentTermDays} gun` : '-'),
    },
    { key: 'creditLimit', header: 'Risk Limiti / Teminat', accessor: (s) => s.creditLimit ?? 0, filterType: 'numberRange', width: '160px', render: (s) => money(s.creditLimit) },
    { key: 'supplierGroupName', header: 'Tedarikci Grubu', accessor: (s) => s.supplierGroupName ?? '-', filterType: 'text', width: '160px' },
    { key: 'abcClass', header: 'ABC Sinifi', accessor: (s) => s.abcClass ?? '-', filterType: 'enum', enumOptions: ['A', 'B', 'C'], width: '110px' },
    {
      key: 'leadTimeDays',
      header: 'Teslimat Suresi',
      width: '140px',
      accessor: (s) => s.leadTimeDays ?? undefined,
      filterType: 'numberRange',
      render: (s) => (s.leadTimeDays != null ? `${s.leadTimeDays} gun` : '-'),
    },
    { key: 'purchasingOwner', header: 'Satin Alma Sorumlusu', accessor: (s) => s.purchasingOwner ?? '-', filterType: 'text', width: '170px' },
    {
      key: 'isActive',
      header: 'Durum',
      width: '100px',
      accessor: (s) => (s.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      render: (s) => <span className={`status-badge ${s.isActive ? 'status-approved' : 'status-default'}`}>{s.isActive ? 'Aktif' : 'Pasif'}</span>,
    },
    {
      key: 'lastTransactionDate',
      header: 'Son Islem Tarihi',
      width: '150px',
      accessor: (s) => (s.lastTransactionDate ? new Date(s.lastTransactionDate).toLocaleDateString('tr-TR') : '-'),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satin Alma Yonetimi', 'Islemler', 'Tedarikci Listesi']}
        title="Tedarikciler"
        badge={{ icon: Factory, text: `Toplam: ${suppliers.length} Kayit` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Ekle
          </button>
        }
      />
      <DataTable
        rows={suppliers}
        columns={columns}
        getRowId={(s) => s.id!}
        storageKey="table_supp_v1"
        onEdit={openEdit}
        onDelete={onDelete}
        selectable
        defaultPinnedKeys={['supplierCode', 'companyName']}
        defaultHiddenKeys={[
          'taxOffice',
          'isEfaturaUser',
          'defaultCity',
          'defaultDistrict',
          'email',
          'phone',
          'iban',
          'paymentTermDays',
          'creditLimit',
          'supplierGroupName',
          'abcClass',
          'leadTimeDays',
          'purchasingOwner',
          'lastTransactionDate',
        ]}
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
