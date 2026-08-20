import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, CashFlowRow, Payment } from '../../api/types'

/** bkz. serp-spec.md SS4.4 (Finans Raporlari). */
export function FinanceReportsPage() {
  const [dailyCash, setDailyCash] = useState<Payment[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [selectedAccount, setSelectedAccount] = useState('')
  const [statement, setStatement] = useState<Payment[]>([])
  const [cashFlow, setCashFlow] = useState<CashFlowRow[]>([])

  useEffect(() => {
    apiClient.get<Payment[]>('/api/finance/reports/daily-cash').then((res) => setDailyCash(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
    apiClient.get<CashFlowRow[]>('/api/finance/reports/cash-flow-projection').then((res) => setCashFlow(res.data))
  }, [])

  useEffect(() => {
    if (selectedAccount) {
      apiClient
        .get<Payment[]>('/api/finance/reports/account-statement', { params: { accountId: selectedAccount } })
        .then((res) => setStatement(res.data))
    } else {
      setStatement([])
    }
  }, [selectedAccount])

  return (
    <div>
      <h2>Finans Raporlari</h2>

      <h3>Gunluk Kasa Raporu (bugun)</h3>
      <table>
        <thead>
          <tr>
            <th>Tip</th>
            <th>Tutar</th>
            <th>Tarih</th>
          </tr>
        </thead>
        <tbody>
          {dailyCash.map((p) => (
            <tr key={p.id}>
              <td>{p.paymentType === 'ODEME' ? 'Odeme' : 'Tahsilat'}</td>
              <td>{p.amount}</td>
              <td>{p.paymentDate}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3>Banka Hesap Ekstresi</h3>
      <select value={selectedAccount} onChange={(e) => setSelectedAccount(e.target.value)}>
        <option value="">Hesap seciniz</option>
        {accounts.map((a) => (
          <option key={a.id} value={a.id}>
            {a.accountName}
          </option>
        ))}
      </select>
      <table>
        <thead>
          <tr>
            <th>Tip</th>
            <th>Tutar</th>
            <th>Tarih</th>
          </tr>
        </thead>
        <tbody>
          {statement.map((p) => (
            <tr key={p.id}>
              <td>{p.paymentType === 'ODEME' ? 'Odeme' : 'Tahsilat'}</td>
              <td>{p.amount}</td>
              <td>{p.paymentDate}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3>Nakit Akis Projeksiyonu (onumuzdeki 30 gun, portfoydeki cek/senetler)</h3>
      <table>
        <thead>
          <tr>
            <th>Tarih</th>
            <th>Beklenen Giris</th>
            <th>Beklenen Cikis</th>
          </tr>
        </thead>
        <tbody>
          {cashFlow.map((row) => (
            <tr key={row.date}>
              <td>{row.date}</td>
              <td>{row.expectedInflow.toFixed(2)}</td>
              <td>{row.expectedOutflow.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
