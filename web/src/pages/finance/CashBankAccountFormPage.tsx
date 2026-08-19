import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'

/** bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama). */
export function CashBankAccountFormPage() {
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [accountName, setAccountName] = useState('')
  const [accountType, setAccountType] = useState<'KASA' | 'BANKA'>('KASA')
  const [bankName, setBankName] = useState('')
  const [iban, setIban] = useState('')
  const [accountCode, setAccountCode] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/finance/accounts', {
        accountName,
        accountType,
        bankName: bankName || undefined,
        iban: iban || undefined,
        accountCode: accountCode || undefined,
      })
      setAccountName('')
      setBankName('')
      setIban('')
      setAccountCode('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Hesap olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Kasa / Banka Hesaplari</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Hesap Adi" value={accountName} onChange={(e) => setAccountName(e.target.value)} required />
        <select value={accountType} onChange={(e) => setAccountType(e.target.value as 'KASA' | 'BANKA')}>
          <option value="KASA">Kasa</option>
          <option value="BANKA">Banka</option>
        </select>
        <input placeholder="Banka Adi (opsiyonel)" value={bankName} onChange={(e) => setBankName(e.target.value)} />
        <input placeholder="IBAN (opsiyonel)" value={iban} onChange={(e) => setIban(e.target.value)} />
        <input placeholder="TDHP Hesap Kodu (orn. 100.01)" value={accountCode} onChange={(e) => setAccountCode(e.target.value)} />
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Hesap Adi</th>
            <th>Tip</th>
            <th>Banka</th>
            <th>IBAN</th>
            <th>Hesap Kodu</th>
            <th>Bakiye</th>
          </tr>
        </thead>
        <tbody>
          {accounts.map((a) => (
            <tr key={a.id}>
              <td>{a.accountName}</td>
              <td>{a.accountType === 'BANKA' ? 'Banka' : 'Kasa'}</td>
              <td>{a.bankName ?? '-'}</td>
              <td>{a.iban ?? '-'}</td>
              <td>{a.accountCode ?? '-'}</td>
              <td>{a.currentBalance ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
