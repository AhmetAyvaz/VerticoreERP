import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, DeliveryNote, Supplier } from '../../api/types'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

interface PurchaseInvoice {
  id?: number
  invoiceNumber?: string
  supplierId?: number
  invoiceDate: string
  status?: string
  grandTotal?: number
}

interface Row {
  type: string
  id?: number
  number: string
  date: string
  status: string
  amount: number
  party: string
}

/** bkz. serp-spec.md SS2.4 (Satin Alma Hareketleri). Fatura satirlarindaki Onayla aksiyonu,
 * docs/ui-patterns.md "Kaldirilacak - gomulu hareketler tablosu" karari geregi
 * PurchaseInvoiceFormPage'den buraya tasindi (ayni kosul/API cagrisi, mantik degismedi). */
export function PurchaseTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices'),
      apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'PURCHASE' } }),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'PURCHASE' } }),
      apiClient.get<Supplier[]>('/api/purchases/suppliers'),
    ]).then(([invoices, deliveryNotes, returns, suppliers]) => {
      const partyName = (id?: number) => suppliers.data.find((s) => s.id === id)?.companyName ?? (id ? `#${id}` : '-')
      const combined: Row[] = [
        ...invoices.data.map((i) => ({
          type: 'Fatura',
          id: i.id,
          number: i.invoiceNumber ?? '-',
          date: i.invoiceDate,
          status: i.status ?? '-',
          amount: i.grandTotal ?? 0,
          party: partyName(i.supplierId),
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
      await apiClient.post(`/api/purchases/invoices/${id}/approve`)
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
        breadcrumb={['Satin Alma Yonetimi', 'Islemler', 'Satin Alma Hareketleri']}
        title="Satin Alma Hareketleri"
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
