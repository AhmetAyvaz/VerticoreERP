import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { LedgerLine, TrialBalanceRow } from '../../api/types'

/** bkz. serp-spec.md SS5.5 (Muhasebe Raporlari). Yevmiye Defteri icin
 * /accounting/transactions'a bakiniz. */
export function AccountingReportsPage() {
  const [trialBalance, setTrialBalance] = useState<TrialBalanceRow[]>([])
  const [balanceSheet, setBalanceSheet] = useState<Record<string, number>>({})
  const [incomeStatement, setIncomeStatement] = useState<Record<string, number>>({})
  const [ledgerAccountCode, setLedgerAccountCode] = useState('')
  const [ledgerLines, setLedgerLines] = useState<LedgerLine[]>([])

  useEffect(() => {
    apiClient.get<TrialBalanceRow[]>('/api/accounting/reports/trial-balance').then((res) => setTrialBalance(res.data))
    apiClient.get<Record<string, number>>('/api/accounting/reports/balance-sheet').then((res) => setBalanceSheet(res.data))
    apiClient.get<Record<string, number>>('/api/accounting/reports/income-statement').then((res) => setIncomeStatement(res.data))
  }, [])

  const loadLedger = () => {
    if (!ledgerAccountCode) return
    apiClient
      .get<LedgerLine[]>('/api/accounting/reports/ledger', { params: { accountCode: ledgerAccountCode } })
      .then((res) => setLedgerLines(res.data))
  }

  return (
    <div>
      <h2>Muhasebe Raporlari</h2>
      <p>
        Yevmiye Defteri icin <Link to="/accounting/transactions">Muhasebe Hareketleri</Link> sayfasina bakiniz.
      </p>

      <h3>Mizan</h3>
      <table>
        <thead>
          <tr>
            <th>Hesap Kodu</th>
            <th>Hesap Adi</th>
            <th>Borc</th>
            <th>Alacak</th>
            <th>Bakiye</th>
          </tr>
        </thead>
        <tbody>
          {trialBalance.map((row) => (
            <tr key={row.accountCode}>
              <td>{row.accountCode}</td>
              <td>{row.accountName}</td>
              <td>{row.totalDebit.toFixed(2)}</td>
              <td>{row.totalCredit.toFixed(2)}</td>
              <td>{row.balance.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3>Bilanco (Aktif/Pasif Ozet)</h3>
      <table>
        <thead>
          <tr>
            <th>Aktif</th>
            <th>Pasif</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td>{(balanceSheet.AKTIF ?? 0).toFixed(2)}</td>
            <td>{(balanceSheet.PASIF ?? 0).toFixed(2)}</td>
          </tr>
        </tbody>
      </table>

      <h3>Gelir Tablosu (Ozet)</h3>
      <table>
        <thead>
          <tr>
            <th>Gelir</th>
            <th>Gider</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td>{(incomeStatement.GELIR ?? 0).toFixed(2)}</td>
            <td>{(incomeStatement.GIDER ?? 0).toFixed(2)}</td>
          </tr>
        </tbody>
      </table>

      <h3>Muavin Defter (Hesap Bazli Dokum)</h3>
      <div className="inline-form">
        <input placeholder="Hesap Kodu (orn. 120.01)" value={ledgerAccountCode} onChange={(e) => setLedgerAccountCode(e.target.value)} />
        <button onClick={loadLedger}>Getir</button>
      </div>
      <table>
        <thead>
          <tr>
            <th>Fis No</th>
            <th>Tarih</th>
            <th>Aciklama</th>
            <th>Borc</th>
            <th>Alacak</th>
          </tr>
        </thead>
        <tbody>
          {ledgerLines.map((line, i) => (
            <tr key={i}>
              <td>{line.entryNumber}</td>
              <td>{line.entryDate}</td>
              <td>{line.description ?? '-'}</td>
              <td>{line.debit.toFixed(2)}</td>
              <td>{line.credit.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
