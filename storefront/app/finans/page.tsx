import { redirect } from 'next/navigation'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Finans', robots: { index: false } }

type Summary = {
  balance: number; riskLimit: number; availableLimit: number | null; openOrders: number; portfolioChecks: number; overdueTotal: number; currency: string
  openInvoices: { invoiceNumber: string; dueDate: string; overdueDays: number; remaining: number }[]
}
type Line = { date: string; description: string; debit: number; credit: number; runningBalance: number }

const money = (n: number, c: string) => `${n.toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`

export default async function FinancePage() {
  let s: Summary
  let lines: Line[]
  try {
    s = await storeFetch<Summary>('/finance')
    lines = await storeFetch<Line[]>('/finance/statement')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) return (<><h1>Finans</h1><p className="error" role="alert">{e.message}</p></>)
    throw e
  }
  return (
    <>
      <h1>Finans</h1>
      <p>Bakiye (borcunuz): <strong>{money(s.balance, s.currency)}</strong> · Vadesi geçen: {money(s.overdueTotal, s.currency)}</p>
      <p>Risk limiti: {s.riskLimit > 0 ? money(s.riskLimit, s.currency) : 'Tanımsız'} · Kullanılabilir limit: {s.availableLimit == null ? 'Limitsiz' : money(s.availableLimit, s.currency)}</p>
      <h2>Açık faturalar</h2>
      {s.openInvoices.length === 0 ? <p>Açık fatura yok.</p> : (
        <table>
          <thead><tr><th>Fatura</th><th>Vade</th><th>Gecikme (gün)</th><th>Kalan</th></tr></thead>
          <tbody>{s.openInvoices.map((i) => <tr key={i.invoiceNumber}><td>{i.invoiceNumber}</td><td>{i.dueDate}</td><td>{i.overdueDays > 0 ? i.overdueDays : '-'}</td><td>{money(i.remaining, s.currency)}</td></tr>)}</tbody>
        </table>
      )}
      <h2>Cari ekstre (son 3 ay)</h2>
      <table>
        <thead><tr><th>Tarih</th><th>Açıklama</th><th>Borç</th><th>Alacak</th><th>Bakiye</th></tr></thead>
        <tbody>{lines.map((l, i) => <tr key={i}><td>{l.date}</td><td>{l.description}</td><td>{money(l.debit, s.currency)}</td><td>{money(l.credit, s.currency)}</td><td>{money(l.runningBalance, s.currency)}</td></tr>)}</tbody>
      </table>
    </>
  )
}
