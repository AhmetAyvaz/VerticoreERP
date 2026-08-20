import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import { AdvancedDataGrid, type GridColumnDef } from '../../components/AdvancedDataGrid'
import { deleteWithConfirm } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { SupplierForm } from './SupplierForm'

/**
 * bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 *
 * bkz. PROGRESS.md madde 37 - AdvancedDataGrid'e gecirildi (CustomerListPage
 * ile ayni desen). "Banka Adi" kolonu icin Supplier'da hicbir zaman bir
 * "bankName" alani olmadigi (yalnizca IBAN var, CashBankAccount'un aksine)
 * denetimde bulundu - fabrikasyon bir alan eklemek yerine kolon yalnizca
 * IBAN gosterir (dogru/gercek veriye sadik kalindi).
 *
 * bkz. PROGRESS.md madde 38 - Tedarikci Kodu/Unvan sola, Islemler saga sabit
 * (sticky); ilk acilista yalnizca 7 kolon gorunur. Storage anahtari
 * "grid_supp_v2"ye yukseltildi.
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

  const columns: GridColumnDef<Supplier>[] = [
    // --- Temel Bilgiler (sabit/sticky kolonlar - bkz. PROGRESS.md madde 38) ---
    { key: 'supplierCode', header: 'Tedarikci Kodu', accessor: (s) => s.supplierCode ?? '-', sticky: 'left', width: '140px' },
    { key: 'companyName', header: 'Unvan', accessor: (s) => s.companyName, sticky: 'left', width: '220px' },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (s) => s.taxOffice ?? '-', width: '180px' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (s) => s.taxNumber ?? '-', width: '130px' },
    {
      key: 'isEfaturaUser',
      header: 'e-Fatura Mukellefiyeti',
      width: '160px',
      accessor: (s) => (
        <span className={`status-badge ${s.isEfaturaUser ? 'status-approved' : 'status-open'}`}>
          {s.isEfaturaUser ? 'e-Fatura' : 'e-Arsiv'}
        </span>
      ),
    },
    { key: 'defaultCity', header: 'Il', accessor: (s) => s.defaultCity ?? '-', width: '120px' },
    { key: 'defaultDistrict', header: 'Ilce', accessor: (s) => s.defaultDistrict ?? '-', width: '120px' },
    { key: 'email', header: 'E-Posta', accessor: (s) => s.email ?? '-', width: '200px' },
    { key: 'phone', header: 'Telefon', accessor: (s) => s.phone ?? '-', width: '140px' },
    // --- Finansal (sag hizali) ---
    {
      key: 'balance',
      header: 'Guncel Bakiye',
      align: 'right',
      width: '140px',
      accessor: (s) => {
        const b = s.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    { key: 'currency', header: 'Para Birimi', align: 'right', accessor: (s) => s.currency ?? 'TRY', width: '120px' },
    { key: 'iban', header: 'Banka IBAN', accessor: (s) => s.iban ?? '-', width: '220px' },
    {
      key: 'paymentTermDays',
      header: 'Odeme Vadesi',
      align: 'right',
      width: '130px',
      accessor: (s) => (s.paymentTermDays != null ? `${s.paymentTermDays} gun` : '-'),
    },
    { key: 'creditLimit', header: 'Risk Limiti / Teminat', align: 'right', accessor: (s) => money(s.creditLimit), width: '160px' },
    // --- Satin Alma ---
    { key: 'supplierCategory', header: 'Kategori / Sektor', accessor: (s) => s.supplierCategory ?? '-', width: '160px' },
    { key: 'abcClass', header: 'ABC Sinifi', accessor: (s) => s.abcClass ?? '-', width: '110px' },
    {
      key: 'leadTimeDays',
      header: 'Teslimat Suresi',
      align: 'right',
      width: '140px',
      accessor: (s) => (s.leadTimeDays != null ? `${s.leadTimeDays} gun` : '-'),
    },
    { key: 'purchasingOwner', header: 'Satin Alma Sorumlusu', accessor: (s) => s.purchasingOwner ?? '-', width: '170px' },
    {
      key: 'isActive',
      header: 'Durum',
      width: '100px',
      accessor: (s) => (
        <span className={`status-badge ${s.isActive ? 'status-approved' : 'status-default'}`}>{s.isActive ? 'Aktif' : 'Pasif'}</span>
      ),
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
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2>Tedarikciler</h2>
        <button type="button" className="btn btn-primary" onClick={openNew}>
          + Ekle
        </button>
      </div>
      <AdvancedDataGrid
        data={suppliers}
        columns={columns}
        storageKey="grid_supp_v2"
        onEdit={openEdit}
        onDelete={onDelete}
        defaultVisibleKeys={['taxNumber', 'balance', 'currency', 'isActive']}
      />
      {modalOpen && (
        <Modal title={editingId ? 'Tedarikci Duzenle' : 'Yeni Tedarikci'} onClose={() => setModalOpen(false)} wide>
          <SupplierForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
