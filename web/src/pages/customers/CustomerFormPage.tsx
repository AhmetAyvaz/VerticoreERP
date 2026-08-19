import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'

/** bkz. serp-spec.md SS1.1 (Musteri Tanimlama ve Duzenleme). */
export function CustomerFormPage() {
  const [params] = useSearchParams()
  const id = params.get('id')
  const navigate = useNavigate()

  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [riskLimit, setRiskLimit] = useState('0')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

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
    setSaved(false)
    try {
      if (id) {
        await apiClient.put(`/api/sales/customers/${id}`, {
          companyName,
          taxNumber: taxNumber || undefined,
          riskLimit: Number(riskLimit),
          isActive,
        })
      } else {
        const res = await apiClient.post<Customer>('/api/sales/customers', {
          companyName,
          taxNumber: taxNumber || undefined,
        })
        navigate(`/sales/customers/form?id=${res.data.id}`, { replace: true })
      }
      setSaved(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Musteri kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>{id ? 'Musteri Duzenle' : 'Yeni Musteri'}</h2>
      {error && <p className="form-error">{error}</p>}
      {saved && <p className="saved-hint">Kaydedildi</p>}
      <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column', maxWidth: 420 }}>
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
        <button type="submit">Kaydet</button>
      </form>
    </div>
  )
}
