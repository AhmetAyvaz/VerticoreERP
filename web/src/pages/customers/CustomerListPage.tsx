import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'

/** bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi). */
export function CustomerListPage() {
  const [customers, setCustomers] = useState<Customer[]>([])
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/sales/customers', { companyName, taxNumber: taxNumber || undefined })
      setCompanyName('')
      setTaxNumber('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Musteri olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Musteriler</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Ticari Unvan" value={companyName} onChange={(e) => setCompanyName(e.target.value)} required />
        <input placeholder="Vergi No (opsiyonel)" value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} />
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Kod</th>
            <th>Unvan</th>
            <th>Vergi No</th>
            <th>Risk Limiti</th>
            <th>Bakiye</th>
          </tr>
        </thead>
        <tbody>
          {customers.map((c) => (
            <tr key={c.id}>
              <td>{c.customerCode}</td>
              <td>{c.companyName}</td>
              <td>{c.taxNumber ?? '-'}</td>
              <td>{c.riskLimit ?? 0}</td>
              <td>{c.balance ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
