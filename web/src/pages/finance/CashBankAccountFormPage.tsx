import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { getFieldConstraints, isFieldActive, useFieldDefinitions } from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'finance.accounts.form'

/** bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama), SS0.1/SS1/SS4/SS13.
 * bkz. PROGRESS.md madde 34 - alanlar 2'li Grid yerlesimine gecirildi, Para
 * Birimi artik serbest metin degil Kurulum'daki dropdown_options'tan
 * beslenen standart ISO kod listesi (bkz. V15 migration). */
export function CashBankAccountFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [accountName, setAccountName] = useState('')
  const [accountType, setAccountType] = useState<'KASA' | 'BANKA'>('KASA')
  const [currency, setCurrency] = useState('TRY')
  const [bankName, setBankName] = useState('')
  const [iban, setIban] = useState('')
  const [accountCode, setAccountCode] = useState('')
  const [error, setError] = useState<string | null>(null)

  const accountNameActive = isFieldActive(fields, 'account_name')
  const accountTypeActive = isFieldActive(fields, 'account_type')
  const currencyActive = isFieldActive(fields, 'currency')
  const currencyConstraints = getFieldConstraints(fields, 'currency')
  const bankNameActive = isFieldActive(fields, 'bank_name')
  const ibanActive = isFieldActive(fields, 'iban')
  const accountCodeActive = isFieldActive(fields, 'account_code')

  const load = () => {
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/finance/accounts', {
        accountName: accountNameActive ? accountName : undefined,
        accountType: accountTypeActive ? accountType : undefined,
        currency: currencyActive ? currency : undefined,
        bankName: bankNameActive ? bankName || undefined : undefined,
        iban: ibanActive ? iban || undefined : undefined,
        accountCode: accountCodeActive ? accountCode || undefined : undefined,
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
      <form onSubmit={onCreate}>
        <div className="form-grid-2">
          {accountNameActive && (
            <label>
              Hesap Adi
              <input value={accountName} onChange={(e) => setAccountName(e.target.value)} required />
            </label>
          )}
          {accountTypeActive && (
            <label>
              Hesap Tipi
              <select value={accountType} onChange={(e) => setAccountType(e.target.value as 'KASA' | 'BANKA')}>
                <option value="KASA">Kasa</option>
                <option value="BANKA">Banka</option>
              </select>
            </label>
          )}
          {currencyActive && (
            <label>
              Para Birimi
              {currencyConstraints.dropdownOptions ? (
                <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  {currencyConstraints.dropdownOptions.map((o) => (
                    <option key={o} value={o}>
                      {o}
                    </option>
                  ))}
                </select>
              ) : (
                <input value={currency} onChange={(e) => setCurrency(e.target.value)} maxLength={3} />
              )}
            </label>
          )}
          {accountCodeActive && (
            <label>
              TDHP Hesap Kodu
              <input value={accountCode} onChange={(e) => setAccountCode(e.target.value)} placeholder="orn. 100.01" />
            </label>
          )}
          {bankNameActive && (
            <label>
              Banka Adi
              <input value={bankName} onChange={(e) => setBankName(e.target.value)} placeholder="opsiyonel" />
            </label>
          )}
          {ibanActive && (
            <label>
              IBAN
              <input value={iban} onChange={(e) => setIban(e.target.value)} placeholder="opsiyonel" />
            </label>
          )}
        </div>
        <div className="card-actions">
          <button type="submit" className="btn btn-primary">
            Ekle
          </button>
        </div>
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
