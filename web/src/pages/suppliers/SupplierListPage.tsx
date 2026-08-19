import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'

/** bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi). */
export function SupplierListPage() {
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [iban, setIban] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/purchases/suppliers', { companyName, taxNumber: taxNumber || undefined, iban: iban || undefined })
      setCompanyName('')
      setTaxNumber('')
      setIban('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Tedarikci olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Tedarikciler</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Ticari Unvan" value={companyName} onChange={(e) => setCompanyName(e.target.value)} required />
        <input placeholder="Vergi No (opsiyonel)" value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} />
        <input placeholder="IBAN (opsiyonel)" value={iban} onChange={(e) => setIban(e.target.value)} />
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Kod</th>
            <th>Unvan</th>
            <th>Vergi No</th>
            <th>IBAN</th>
            <th>Bakiye</th>
          </tr>
        </thead>
        <tbody>
          {suppliers.map((s) => (
            <tr key={s.id}>
              <td>{s.supplierCode}</td>
              <td>{s.companyName}</td>
              <td>{s.taxNumber ?? '-'}</td>
              <td>{s.iban ?? '-'}</td>
              <td>{s.balance ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
