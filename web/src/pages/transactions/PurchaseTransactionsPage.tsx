import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, DeliveryNote, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'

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
  number: string
  date: string
  status: string
  amount: number
  party: string
}

/** bkz. serp-spec.md SS2.4 (Satin Alma Hareketleri). */
export function PurchaseTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])

  useEffect(() => {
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
  }, [])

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
      <h2>Satin Alma Hareketleri</h2>
      <DataTable rows={rows} columns={columns} getRowId={(r) => `${r.type}-${r.number}`} searchPlaceholder="Hareket ara..." />
    </div>
  )
}
