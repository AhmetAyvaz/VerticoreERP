import { Send } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Customer, Invoice } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

const STATUS_LABELS: Record<string, string> = {
  PENDING: 'Onay Bekliyor / GİB Sırasında',
  CONFIRMED: 'Onaylandı',
  REJECTED: 'Reddedildi',
}
const STATUS_BADGE_CLASS: Record<string, string> = {
  PENDING: 'status-draft',
  CONFIRMED: 'status-approved',
  REJECTED: 'status-cancelled',
}

/**
 * bkz. GÖREV bölüm 7.A (madde 46) - "E-Dönüşüm / E-Fatura Yönetimi > Giden e-Faturalar".
 * `Fatura Listesi`nin (bkz. InvoiceListPage.tsx, halen o ekrandan "Onayla &amp; GİB'e Gönder"
 * ile buraya düşer) TAMAMLAYICISI - burası yalnızca GİB'e fiilen GÖNDERİLMİŞ (efaturaStatus
 * != NONE) faturaları listeler ve entegratör simülasyon aksiyonlarını (Onaylandı/Reddedildi)
 * barındırır. Onaylandığı AN arka planda otomatik bir Yevmiye Fişi kesilir (bkz.
 * `SalesInvoiceService.confirmEfatura`) - bu ekran o fişi doğrudan göstermez, kullanıcı
 * Muhasebe > Yevmiye Fişi listesinden doğrulayabilir (kapsam kararı - ayrı bir çapraz-modül
 * önizleme bu görevde bilinçli olarak eklenmedi, bkz. PROGRESS.md madde 46.G).
 */
export function EInvoiceOutboxPage() {
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  const load = () => {
    apiClient.get<Invoice[]>('/api/sales/invoices').then((res) => setInvoices(res.data.filter((i) => i.efaturaStatus && i.efaturaStatus !== 'NONE')))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }, [])

  const customerName = (id?: number) => customers.find((c) => c.id === id)?.companyName ?? (id ? `#${id}` : 'Nihai Tuketici')
  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const withAction = async (id: number, action: () => Promise<void>, fallback: string) => {
    setError(null)
    setBusyId(id)
    try {
      await action()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? fallback)
    } finally {
      setBusyId(null)
    }
  }

  const onConfirm = (invoice: Invoice) =>
    withAction(invoice.id!, async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/efatura/confirm`)
    }, 'GİB onayı işlenemedi')

  const onReject = (invoice: Invoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numaralı fatura GİB tarafından reddedilsin mi? Fatura Taslak durumuna dönecek.`)) return
    withAction(invoice.id!, async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/efatura/reject`)
    }, 'GİB reddi işlenemedi')
  }

  const columns: ColumnDef<Invoice>[] = [
    { key: 'invoiceNumber', header: 'Fatura No', accessor: (i) => i.invoiceNumber, filterType: 'text' },
    { key: 'customer', header: 'Cari', accessor: (i) => customerName(i.customerId), filterType: 'text' },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'text' },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (i) => i.grandTotal ?? 0,
      filterType: 'numberRange',
      render: (i) => `${money(i.grandTotal)} ${i.currency ?? 'TRY'}`,
    },
    {
      key: 'efaturaStatus',
      header: 'GİB Durumu',
      accessor: (i) => i.efaturaStatus ?? '-',
      filterType: 'enum',
      enumOptions: ['PENDING', 'CONFIRMED', 'REJECTED'],
      render: (i) => (
        <span className={`status-badge ${STATUS_BADGE_CLASS[i.efaturaStatus ?? ''] ?? 'status-default'}`}>
          {STATUS_LABELS[i.efaturaStatus ?? ''] ?? i.efaturaStatus}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['E-Dönüşüm', 'E-Fatura Yönetimi', 'Giden e-Faturalar']}
        title="Giden e-Faturalar"
        badge={{ icon: Send, text: `${invoices.filter((i) => i.efaturaStatus === 'PENDING').length} Onay Bekliyor` }}
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={invoices}
        columns={columns}
        getRowId={(i) => i.id!}
        searchPlaceholder="Fatura ara..."
        actionsWidth="260px"
        renderRowActions={(invoice) =>
          invoice.efaturaStatus === 'PENDING' ? (
            <div style={{ display: 'flex', gap: '0.4rem', justifyContent: 'flex-end' }}>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                disabled={busyId === invoice.id}
                onClick={() => onConfirm(invoice)}
              >
                Onaylandı
              </button>
              <button
                type="button"
                className="btn btn-danger btn-sm"
                disabled={busyId === invoice.id}
                onClick={() => onReject(invoice)}
              >
                Reddedildi
              </button>
            </div>
          ) : null
        }
      />
    </div>
  )
}
