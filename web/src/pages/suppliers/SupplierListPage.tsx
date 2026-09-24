import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import { Factory } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

/**
 * bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi) ve
 * docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste Sablonu).
 *
 * bkz. PROGRESS.md madde 40 - artik ayri AdvancedDataGrid degil, ortak
 * DataTable (pin + carh ikonuyla kolon gorunurlugu + kolon bazli filtre)
 * kullanilir. Tedarikci Kodu/Unvan varsayilan olarak sola sabit (pinned)
 * baslar, Islemler her zaman sagda sabit. Storage anahtari "table_supp_v1"
 * (eski "grid_supp_v2" AdvancedDataGrid semasiyla uyumsuz).
 *
 * bkz. GÖREV bölüm 1-2 (madde 44) - "+ Ekle"/"Duzenle" artik Modal ACMAZ,
 * tam sayfa `/purchases/suppliers/new` ve `/purchases/suppliers/:id/edit`
 * rotalarina yonlendirir (bkz. SupplierFormPage.tsx).
 */
export function SupplierListPage() {
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const navigate = useNavigate()

  const load = () => {
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }

  useEffect(load, [])

  const openNew = () => navigate('/purchases/suppliers/new')
  const openEdit = (supplier: Supplier) => navigate(`/purchases/suppliers/${supplier.id}/edit`)

  const onDelete = async (supplier: Supplier) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/purchases/suppliers/${supplier.id}`, { params: { force } }))
    if (ok) load()
  }

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: ColumnDef<Supplier>[] = [
    {
      // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
      // bölüm 3 - tıklanabilir yönlendirme "Unvan" DEĞİL, "Tedarikci Kodu" (bir "kod/numara"
      // alanı) üzerinde standart `.table-link` stiliyle.
      key: 'supplierCode',
      header: 'Tedarikçi Kodu',
      accessor: (s) => s.supplierCode ?? '-',
      filterType: 'text',
      width: '140px',
      // bkz. PROGRESS madde 119 bölüm 1 - kayıt numarası ortak MAVİ `.doc-number-badge`.
      render: (s) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/purchases/suppliers/${s.id}/edit?readOnly=true`)}>
          {s.supplierCode ?? '-'}
        </button>
      ),
    },
    { key: 'companyName', header: 'Unvan', accessor: (s) => s.companyName, filterType: 'text', width: '220px' },
    {
      // bkz. PROGRESS madde 122 bölüm 1 - "E-FATURA TİPİ" kolonu, UNVAN'dan hemen sonra, varsayılan GÖRÜNÜR.
      key: 'isEfaturaUser',
      header: 'E-Fatura Tipi',
      width: '150px',
      accessor: (s) => (s.isEfaturaUser ? 'E-FATURA' : 'E-ARŞİV'),
      filterType: 'enum',
      enumOptions: ['E-FATURA', 'E-ARŞİV'],
      render: (s) => (
        <span className={`status-badge ${s.isEfaturaUser ? 'status-badge-amber' : 'status-badge-cream'}`}>
          {s.isEfaturaUser ? 'E-FATURA' : 'E-ARŞİV'}
        </span>
      ),
    },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (s) => s.taxOffice ?? '-', filterType: 'text', width: '180px' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (s) => s.taxNumber ?? '-', filterType: 'text', width: '130px' },
    { key: 'defaultCity', header: 'Il', accessor: (s) => s.defaultCity ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultDistrict', header: 'İlçe', accessor: (s) => s.defaultDistrict ?? '-', filterType: 'text', width: '120px' },
    { key: 'email', header: 'E-Posta', accessor: (s) => s.email ?? '-', filterType: 'text', width: '200px' },
    { key: 'phone', header: 'Telefon', accessor: (s) => s.phone ?? '-', filterType: 'text', width: '140px' },
    {
      // bkz. test.md ALS-03 (madde 242 FAZ 4) - bu kolon hemen yanındaki "Para Birimi"
      // kolonuyla yan yana durunca bakiyenin O para biriminde olduğu izlenimini veriyordu;
      // gerçekte `balance` HER ZAMAN TL'dir (madde 233 Bölüm G'nin bilinçli kararı - döviz
      // bazlı kırılım detay formunda `CurrencyBalanceBreakdown` ile ayrıca gösteriliyor).
      // Başlık netleştirildi, veri/hesap DEĞİŞMEDİ.
      key: 'balance',
      header: 'Güncel Bakiye (TL)',
      width: '140px',
      accessor: (s) => s.balance ?? 0,
      filterType: 'numberRange',
      render: (s) => {
        const b = s.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    {
      // bkz. test.md ALS-03 - bu kolon bakiyenin DEĞİL, carinin varsayılan/tercih edilen
      // işlem para biriminin (fatura/form varsayılanı) etiketidir - başlık netleştirildi.
      key: 'currency',
      header: 'Varsayılan Para Birimi',
      accessor: (s) => s.currency ?? 'TRY',
      filterType: 'enum',
      enumOptions: ['TRY', 'USD', 'EUR', 'GBP'],
      width: '120px',
    },
    { key: 'iban', header: 'Banka IBAN', accessor: (s) => s.iban ?? '-', filterType: 'text', width: '220px' },
    {
      key: 'paymentTermDays',
      header: 'Ödeme Vadesi',
      width: '130px',
      accessor: (s) => s.paymentTermDays ?? undefined,
      filterType: 'numberRange',
      render: (s) => (s.paymentTermDays != null ? `${s.paymentTermDays} gün` : '-'),
    },
    { key: 'supplierGroupName', header: 'Tedarikçi Grubu', accessor: (s) => s.supplierGroupName ?? '-', filterType: 'text', width: '160px' },
    { key: 'abcClass', header: 'ABC Sınıfı', accessor: (s) => s.abcClass ?? '-', filterType: 'enum', enumOptions: ['A', 'B', 'C'], width: '110px' },
    {
      key: 'leadTimeDays',
      header: 'Teslimat Süresi',
      width: '140px',
      accessor: (s) => s.leadTimeDays ?? undefined,
      filterType: 'numberRange',
      render: (s) => (s.leadTimeDays != null ? `${s.leadTimeDays} gün` : '-'),
    },
    { key: 'purchasingOwner', header: 'Satın Alma Sorumlusu', accessor: (s) => s.purchasingOwner ?? '-', filterType: 'text', width: '170px' },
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
      header: 'Son İşlem Tarihi',
      width: '150px',
      accessor: (s) => (s.lastTransactionDate ? new Date(s.lastTransactionDate).toLocaleDateString('tr-TR') : '-'),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma Yönetimi', 'İşlemler', 'Tedarikçi Listesi']}
        title="Tedarikçiler"
        badge={{ icon: Factory, text: `Toplam: ${suppliers.length} Kayıt` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="SUPPLIERS" entityLabel="Tedarikçi" onImported={load} />
            <PermissionGuard permission="PURCHASE.SUPPLIERS.CREATE">
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={suppliers}
        columns={columns}
        getRowId={(s) => s.id!}
        storageKey="table_supp_v2"
        onEdit={openEdit}
        editPermission="PURCHASE.SUPPLIERS.UPDATE"
        onDelete={onDelete}
        deletePermission="PURCHASE.SUPPLIERS.DELETE"
        selectable
        defaultHiddenKeys={[
          'taxOffice',
          'defaultCity',
          'defaultDistrict',
          'email',
          'phone',
          'iban',
          'paymentTermDays',
          'supplierGroupName',
          'abcClass',
          'leadTimeDays',
          'purchasingOwner',
          'lastTransactionDate',
        ]}
        searchPlaceholder="Tedarikçi ara..."
      />
    </div>
  )
}
