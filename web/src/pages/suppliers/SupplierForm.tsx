import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). */
export function SupplierForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [iban, setIban] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (id) {
      apiClient.get<Supplier>(`/api/purchases/suppliers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setIban(res.data.iban ?? '')
        setIsActive(res.data.isActive ?? true)
      })
    }
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      if (id) {
        await apiClient.put(`/api/purchases/suppliers/${id}`, {
          companyName,
          taxNumber: taxNumber || undefined,
          iban: iban || undefined,
          isActive,
        })
      } else {
        await apiClient.post('/api/purchases/suppliers', { companyName, taxNumber: taxNumber || undefined, iban: iban || undefined })
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Tedarikci kaydedilemedi')
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {error && <p className="form-error">{error}</p>}
      <label>
        Ticari Unvan
        <input value={companyName} onChange={(e) => setCompanyName(e.target.value)} required />
      </label>
      <label>
        Vergi No
        <input value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} />
      </label>
      <label>
        IBAN
        <input value={iban} onChange={(e) => setIban(e.target.value)} />
      </label>
      {id && (
        <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      )}
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
