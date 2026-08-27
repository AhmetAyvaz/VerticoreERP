import { Plus, Repeat } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Payment, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 3 - "Tahsilat/Ödeme Giriş Listesi": eskiden `PaymentFormPage.tsx`nin İÇİNE
 * gömülü form + liste ayrıştırıldı - bu sayfa YALNIZCA listeyi + `[ + Yeni Tahsilat/Ödeme
 * Ekle ]` butonunu gösterir (ayrı forma yönlendirir), İptal Et aksiyonu burada kalır (liste
 * satırına özgü bir işlem, form ekranına ait değil).
 */
export function PaymentListPage() {
  const navigate = useNavigate()
  const [payments, setPayments] = useState<Payment[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<Payment[]>('/api/finance/payments').then((res) => setPayments(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }, [])

  const partyName = (id: number) => [...customers, ...suppliers].find((p) => p.id === id)?.companyName ?? `#${id}`
  const accountName = (id?: number) => accounts.find((a) => a.id === id)?.accountName ?? '-'

  const onCancelPayment = async (id?: number) => {
    if (!id || !window.confirm('Bu ödeme iptal edilsin mi? Ters kayıt atılacak.')) return
    try {
      await apiClient.post(`/api/finance/payments/${id}/cancel`)
      showNotification({ type: 'success', title: 'Ödeme İptal Edildi', message: 'Ödeme iptal edildi, ters kayıt oluşturuldu.' })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ödeme İptal Edilemedi', message: err.response?.data?.message ?? 'Ödeme iptal edilemedi' })
    }
  }

  const columns: ColumnDef<Payment>[] = [
    { key: 'paymentType', header: 'Tip', accessor: (p) => (p.paymentType === 'ODEME' ? 'Ödeme' : 'Tahsilat'), filterType: 'enum', enumOptions: ['TAHSILAT', 'ODEME'] },
    { key: 'paymentMethod', header: 'Yöntem', accessor: (p) => p.paymentMethod ?? '-', filterType: 'text' },
    { key: 'party', header: 'Cari', accessor: (p) => partyName(p.partyId), filterType: 'text' },
    { key: 'account', header: 'Hesap', accessor: (p) => accountName(p.cashBankAccountId), filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (p) => p.grossAmount ?? p.amount, render: (p) => money(p.grossAmount ?? p.amount), filterType: 'numberRange' },
    { key: 'paymentDate', header: 'Tarih', accessor: (p) => p.paymentDate, filterType: 'text' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (p) => (p.status === 'CANCELLED' ? 'İptal' : 'Aktif'),
      filterType: 'enum',
      enumOptions: ['ACTIVE', 'CANCELLED'],
      render: (p) => <span className={`status-badge ${p.status === 'CANCELLED' ? 'status-cancelled' : 'status-approved'}`}>{p.status === 'CANCELLED' ? 'İptal' : 'Aktif'}</span>,
    },
    { key: 'journalEntryNumber', header: 'Fiş No', accessor: (p) => p.journalEntryNumber ?? '-', filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'İşlemler', 'Tahsilat/Ödeme Giriş Listesi']}
        title="Tahsilat/Ödeme Giriş Listesi"
        badge={{ icon: Repeat, text: `Toplam: ${payments.length} Kayıt` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => navigate('/finance/transactions/form')}>
            <Plus size={16} /> Yeni Tahsilat/Ödeme Ekle
          </button>
        }
      />
      <DataTable
        rows={payments}
        columns={columns}
        getRowId={(p) => p.id!}
        searchPlaceholder="Tahsilat/Ödeme ara..."
        actionsWidth="100px"
        renderRowActions={(p) =>
          p.status !== 'CANCELLED' ? (
            <button className="icon-btn" onClick={() => onCancelPayment(p.id)} title="İptal Et / Ters Kayıt">
              İptal Et
            </button>
          ) : null
        }
      />
    </div>
  )
}
