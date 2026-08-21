import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, Customer, DeliveryNote, Invoice } from '../../api/types'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

interface Row {
  type: string
  id?: number
  number: string
  date: string
  status: string
  amount: number
  party: string
}

/** bkz. serp-spec.md SS1.5 (Satis Hareketleri) - Fatura/Irsaliye/Iade tek dokum ve docs/ui-patterns.md SS3/SS4.
 * Fatura satirlarindaki Onayla aksiyonu, docs/ui-patterns.md "Kaldirilacak - gomulu hareketler tablosu"
 * karari geregi SalesInvoiceFormPage'den buraya tasindi (ayni kosul/API cagrisi, mantik degismedi). */
export function SalesTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<Invoice[]>('/api/sales/invoices'),
      apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'SALES' } }),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'SALES' } }),
      apiClient.get<Customer[]>('/api/sales/customers'),
    ]).then(([invoices, deliveryNotes, returns, customers]) => {
      const partyName = (id?: number) => customers.data.find((c) => c.id === id)?.companyName ?? (id ? `#${id}` : '-')
      const combined: Row[] = [
        ...invoices.data.map((i) => ({
          type: 'Fatura',
          id: i.id,
          number: i.invoiceNumber ?? '-',
          date: i.invoiceDate,
          status: i.status ?? '-',
          amount: i.grandTotal ?? 0,
          party: partyName(i.customerId),
        })),
        ...deliveryNotes.data.map((d) => ({
          type: 'Irsaliye',
          number: d.deliveryNoteNumber ?? '-',
          date: d.deliveryDate,
          status: d.status ?? '-',
          amount: 0,
          party: partyName(d.partyId),
        })),
        ...returns.data.map((r) => ({
          type: 'Iade',
          number: r.creditNoteNumber ?? '-',
          date: r.creditNoteDate,
          status: r.status ?? '-',
          amount: r.grandTotal ?? 0,
          party: partyName(r.partyId),
        })),
      ]
      combined.sort((a, b) => (a.date < b.date ? 1 : -1))
      setRows(combined)
    })
  }

  useEffect(load, [])

  const onApprove = async (id?: number) => {
    if (!id) return
    setError(null)
    try {
      await apiClient.post(`/api/sales/invoices/${id}/approve`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura onaylanamadi')
    }
  }

  const columns: ColumnDef<Row>[] = [
    { key: 'type', header: 'Tip', accessor: (r) => r.type, filterType: 'enum', enumOptions: ['Fatura', 'Irsaliye', 'Iade'] },
    { key: 'number', header: 'No', accessor: (r) => r.number, filterType: 'text' },
    { key: 'party', header: 'Cari', accessor: (r) => r.party, filterType: 'text' },
    { key: 'date', header: 'Tarih', accessor: (r) => r.date, filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => r.status, filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (r) => r.amount, filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satis Yonetimi', 'Islemler', 'Satis Hareketleri']}
        title="Satis Hareketleri"
        badge={{ icon: Repeat, text: `Toplam: ${rows.length} Hareket` }}
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.type}-${r.number}`}
        searchPlaceholder="Hareket ara..."
        renderRowActions={(r) =>
          r.type === 'Fatura' && r.status === 'DRAFT' && r.id != null ? (
            <button type="button" className="btn btn-primary btn-sm" onClick={() => onApprove(r.id)}>
              Onayla
            </button>
          ) : null
        }
      />
    </div>
  )
}
