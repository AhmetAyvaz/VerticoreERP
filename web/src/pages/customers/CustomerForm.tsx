import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Musteri icin tek
 * kanonik form - Liste sayfasindaki Ekle (id yok) ve Duzenle (id var)
 * aksiyonlarinin ikisi de bu bileseni Modal icinde acar.
 */
export function CustomerForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [riskLimit, setRiskLimit] = useState('0')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (id) {
      apiClient.get<Customer>(`/api/sales/customers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setRiskLimit(String(res.data.riskLimit ?? 0))
        setIsActive(res.data.isActive ?? true)
      })
    }
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      if (id) {
        await apiClient.put(`/api/sales/customers/${id}`, {
          companyName,
          taxNumber: taxNumber || undefined,
          riskLimit: Number(riskLimit),
          isActive,
        })
      } else {
        await apiClient.post('/api/sales/customers', {
          companyName,
          taxNumber: taxNumber || undefined,
          riskLimit: Number(riskLimit),
        })
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Musteri kaydedilemedi')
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
        Risk Limiti
        <input type="number" value={riskLimit} onChange={(e) => setRiskLimit(e.target.value)} />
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
