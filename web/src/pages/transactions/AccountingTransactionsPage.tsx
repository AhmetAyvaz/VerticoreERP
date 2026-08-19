import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'

/** bkz. serp-spec.md SS5.4 (Muhasebe Hareketleri). */
export function AccountingTransactionsPage() {
  const [entries, setEntries] = useState<JournalEntry[]>([])

  useEffect(() => {
    apiClient.get<JournalEntry[]>('/api/accounting/journal-entries').then((res) => setEntries(res.data))
  }, [])

  return (
    <div>
      <h2>Muhasebe Hareketleri</h2>
      <table>
        <thead>
          <tr>
            <th>Fis No</th>
            <th>Tarih</th>
            <th>Tip</th>
            <th>Aciklama</th>
            <th>Toplam Borc</th>
            <th>Toplam Alacak</th>
          </tr>
        </thead>
        <tbody>
          {entries.map((e) => {
            const totalDebit = e.lines.reduce((sum, l) => sum + l.debit, 0)
            const totalCredit = e.lines.reduce((sum, l) => sum + l.credit, 0)
            return (
              <tr key={e.id}>
                <td>{e.entryNumber}</td>
                <td>{e.entryDate}</td>
                <td>{e.entryType}</td>
                <td>{e.description ?? '-'}</td>
                <td>{totalDebit.toFixed(2)}</td>
                <td>{totalCredit.toFixed(2)}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
