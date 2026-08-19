import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, Customer, DeliveryNote, Invoice } from '../../api/types'

interface Row {
  type: string
  number: string
  date: string
  status: string
  amount: number
  party: string
}

/** bkz. serp-spec.md SS1.5 (Satis Hareketleri) - Fatura/Irsaliye/Iade tek dokum. */
export function SalesTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])

  useEffect(() => {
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
  }, [])

  return (
    <div>
      <h2>Satis Hareketleri</h2>
      <table>
        <thead>
          <tr>
            <th>Tip</th>
            <th>No</th>
            <th>Cari</th>
            <th>Tarih</th>
            <th>Durum</th>
            <th>Tutar</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i}>
              <td>{r.type}</td>
              <td>{r.number}</td>
              <td>{r.party}</td>
              <td>{r.date}</td>
              <td>{r.status}</td>
              <td>{r.amount}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
