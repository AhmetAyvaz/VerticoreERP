import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CheckNote, Customer, Payment, Supplier } from '../../api/types'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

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

  const columns: ColumnDef<Row>[] = [
    { key: 'type', header: 'Tip', accessor: (r) => r.type, filterType: 'enum', enumOptions: ['Tahsilat', 'Odeme', 'Cek', 'Senet'] },
    { key: 'party', header: 'Cari', accessor: (r) => r.party, filterType: 'text' },
    { key: 'date', header: 'Tarih', accessor: (r) => r.date, filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (r) => r.amount, filterType: 'numberRange' },
    { key: 'detail', header: 'Durum', accessor: (r) => r.detail, filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yonetimi', 'Islemler', 'Finans Hareketleri']}
        title="Finans Hareketleri"
        badge={{ icon: Repeat, text: `Toplam: ${rows.length} Hareket` }}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.type}-${r.party}-${r.date}-${r.amount}`}
        searchPlaceholder="Hareket ara..."
      />
    </div>
  )
}
