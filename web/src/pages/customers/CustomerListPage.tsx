import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import { Users } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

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
 *
 * bkz. GÖREV bölüm 1-2 (madde 44) - "+ Ekle"/"Duzenle" artik Modal ACMAZ,
 * tam sayfa `/sales/customers/new` ve `/sales/customers/:id/edit`
 * rotalarina yonlendirir (bkz. CustomerFormPage.tsx).
 */
export function CustomerListPage() {
  const [customers, setCustomers] = useState<Customer[]>([])
  const navigate = useNavigate()

  const load = () => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }

  useEffect(load, [])

  const openNew = () => navigate('/sales/customers/new')
  const openEdit = (customer: Customer) => navigate(`/sales/customers/${customer.id}/edit`)

  const onDelete = async (customer: Customer) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/sales/customers/${customer.id}`, { params: { force } }))
    if (ok) load()
  }

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: ColumnDef<Customer>[] = [
    {
      // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
      // bölüm 3 - "Tıklanabilir yönlendirme linkleri SADECE Belge/Kayıt Numaralarında
      // (Fatura No, Cari Kodu, ...) yer alacaktır" - eskiden tıklanabilir olan "Unvan"
      // DEĞİL, "Cari Kodu" artık salt-okunur detaya giden standart link.
      key: 'customerCode',
      header: 'Cari Kodu',
      accessor: (c) => c.customerCode ?? '-',
      filterType: 'text',
      width: '120px',
      // bkz. PROGRESS madde 119 bölüm 1 - kayıt numarası ortak MAVİ `.doc-number-badge`.
      render: (c) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/sales/customers/${c.id}/edit?readOnly=true`)}>
          {c.customerCode ?? '-'}
        </button>
      ),
    },
    { key: 'companyName', header: 'Unvan', accessor: (c) => c.companyName, filterType: 'text', width: '220px' },
    {
      // bkz. PROGRESS madde 122 bölüm 1 - "E-FATURA TİPİ" kolonu, UNVAN'dan hemen sonra, varsayılan
      // GÖRÜNÜR. E-FATURA mükellefi = amber rozet (Fatura Listesi stiliyle uyumlu), aksi = E-ARŞİV krem.
      key: 'isEfaturaUser',
      header: 'E-Fatura Tipi',
      width: '150px',
      accessor: (c) => (c.isEfaturaUser ? 'E-FATURA' : 'E-ARŞİV'),
      filterType: 'enum',
      enumOptions: ['E-FATURA', 'E-ARŞİV'],
      render: (c) => (
        <span className={`status-badge ${c.isEfaturaUser ? 'status-badge-amber' : 'status-badge-cream'}`}>
          {c.isEfaturaUser ? 'E-FATURA' : 'E-ARŞİV'}
        </span>
      ),
    },
    { key: 'taxOffice', header: 'Vergi Dairesi', accessor: (c) => c.taxOffice ?? '-', filterType: 'text', width: '180px' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (c) => c.taxNumber ?? '-', filterType: 'text', width: '130px' },
    { key: 'defaultCity', header: 'Il', accessor: (c) => c.defaultCity ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultDistrict', header: 'Ilce', accessor: (c) => c.defaultDistrict ?? '-', filterType: 'text', width: '120px' },
    { key: 'defaultCountry', header: 'Ulke', accessor: (c) => c.defaultCountry ?? '-', filterType: 'text', width: '110px' },
    { key: 'email', header: 'E-Posta', accessor: (c) => c.email ?? '-', filterType: 'text', width: '200px' },
    { key: 'phone', header: 'Telefon', accessor: (c) => c.phone ?? '-', filterType: 'text', width: '140px' },
    {
      // bkz. test.md ALS-03 (madde 242 FAZ 4) - bu kolon hemen yanındaki "Para Birimi"
      // kolonuyla yan yana durunca bakiyenin O para biriminde olduğu izlenimini veriyordu;
      // gerçekte `balance` HER ZAMAN TL'dir (madde 233 Bölüm G'nin bilinçli kararı - döviz
      // bazlı kırılım detay formunda `CurrencyBalanceBreakdown` ile ayrıca gösteriliyor).
      // Başlık netleştirildi, veri/hesap DEĞİŞMEDİ.
      key: 'balance',
      header: 'Güncel Bakiye (TL)',
      width: '140px',
      accessor: (c) => c.balance ?? 0,
      filterType: 'numberRange',
      render: (c) => {
        const b = c.balance ?? 0
        return <span style={{ color: b > 0 ? 'var(--color-danger)' : b < 0 ? 'var(--color-success)' : undefined }}>{money(b)}</span>
      },
    },
    {
      // bkz. test.md ALS-03 - bu kolon bakiyenin DEĞİL, carinin varsayılan/tercih edilen
      // işlem para biriminin (fatura/form varsayılanı) etiketidir - başlık netleştirildi.
      key: 'currency',
      header: 'Varsayılan Para Birimi',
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
        breadcrumb={['Satış Yönetimi', 'İşlemler', 'Müşteri Listesi']}
        title="Müşteriler"
        badge={{ icon: Users, text: `Toplam: ${customers.length} Kayit` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="CUSTOMERS" entityLabel="Müşteri" onImported={load} />
            <PermissionGuard permission="SALES.CUSTOMERS.CREATE">
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />
      <DataTable
        rows={customers}
        columns={columns}
        getRowId={(c) => c.id!}
        storageKey="table_cust_v2"
        onEdit={openEdit}
        editPermission="SALES.CUSTOMERS.UPDATE"
        onDelete={onDelete}
        deletePermission="SALES.CUSTOMERS.DELETE"
        selectable
        defaultHiddenKeys={[
          'taxOffice',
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
    </div>
  )
}
