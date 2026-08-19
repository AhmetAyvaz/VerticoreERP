import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount } from '../../api/types'

/** bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani). */
export function ChartOfAccountsPage() {
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [accountCode, setAccountCode] = useState('')
  const [accountName, setAccountName] = useState('')
  const [parentCode, setParentCode] = useState('')
  const [accountType, setAccountType] = useState('AKTIF')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/accounting/chart-of-accounts', {
        accountCode,
        accountName,
        parentCode: parentCode || undefined,
        accountType,
      })
      setAccountCode('')
      setAccountName('')
      setParentCode('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Hesap olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Tek Duzen Hesap Plani</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Hesap Kodu (orn. 120.01)" value={accountCode} onChange={(e) => setAccountCode(e.target.value)} required />
        <input placeholder="Hesap Adi" value={accountName} onChange={(e) => setAccountName(e.target.value)} required />
        <input placeholder="Ust Hesap Kodu (opsiyonel)" value={parentCode} onChange={(e) => setParentCode(e.target.value)} />
        <select value={accountType} onChange={(e) => setAccountType(e.target.value)}>
          <option value="AKTIF">Aktif</option>
          <option value="PASIF">Pasif</option>
          <option value="GELIR">Gelir</option>
          <option value="GIDER">Gider</option>
        </select>
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Kod</th>
            <th>Ad</th>
            <th>Ust Kod</th>
            <th>Tip</th>
          </tr>
        </thead>
        <tbody>
          {accounts.map((a) => (
            <tr key={a.id}>
              <td>{a.accountCode}</td>
              <td>{a.accountName}</td>
              <td>{a.parentCode ?? '-'}</td>
              <td>{a.accountType ?? '-'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
