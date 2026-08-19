import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CheckNote, Customer, Payment, Supplier } from '../../api/types'

interface Row {
  type: string
  party: string
  date: string
  amount: number
  detail: string
}

/** bkz. serp-spec.md SS4.3 (Finans Hareketleri) - Tahsilat/Odeme + Cek/Senet. */
export function FinanceTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])

  useEffect(() => {
    Promise.all([
      apiClient.get<Payment[]>('/api/finance/payments'),
      apiClient.get<CheckNote[]>('/api/finance/checks'),
      apiClient.get<Customer[]>('/api/sales/customers'),
      apiClient.get<Supplier[]>('/api/purchases/suppliers'),
    ]).then(([payments, checks, customers, suppliers]) => {
      const partyName = (id: number) =>
        [...customers.data, ...suppliers.data].find((p) => p.id === id)?.companyName ?? `#${id}`
      const combined: Row[] = [
        ...payments.data.map((p) => ({
          type: p.paymentType === 'ODEME' ? 'Odeme' : 'Tahsilat',
          party: partyName(p.partyId),
          date: p.paymentDate,
          amount: p.amount,
          detail: '-',
        })),
        ...checks.data.map((c) => ({
          type: c.instrumentType === 'SENET' ? 'Senet' : 'Cek',
          party: partyName(c.partyId),
          date: c.dueDate,
          amount: c.amount,
          detail: c.status ?? '-',
        })),
      ]
      combined.sort((a, b) => (a.date < b.date ? 1 : -1))
      setRows(combined)
    })
  }, [])

  return (
    <div>
      <h2>Finans Hareketleri</h2>
      <table>
        <thead>
          <tr>
            <th>Tip</th>
            <th>Cari</th>
            <th>Tarih</th>
            <th>Tutar</th>
            <th>Durum</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i}>
              <td>{r.type}</td>
              <td>{r.party}</td>
              <td>{r.date}</td>
              <td>{r.amount}</td>
              <td>{r.detail}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
