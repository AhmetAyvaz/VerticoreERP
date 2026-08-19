import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'

/** bkz. serp-spec.md SS2.1 (Tedarikci Tanimlama ve Duzenleme). */
export function SupplierFormPage() {
  const [params] = useSearchParams()
  const id = params.get('id')
  const navigate = useNavigate()

  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [iban, setIban] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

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
    setSaved(false)
    try {
      if (id) {
        await apiClient.put(`/api/purchases/suppliers/${id}`, {
          companyName,
          taxNumber: taxNumber || undefined,
          iban: iban || undefined,
          isActive,
        })
      } else {
        const res = await apiClient.post<Supplier>('/api/purchases/suppliers', {
          companyName,
          taxNumber: taxNumber || undefined,
          iban: iban || undefined,
        })
        navigate(`/purchases/suppliers/form?id=${res.data.id}`, { replace: true })
      }
      setSaved(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Tedarikci kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>{id ? 'Tedarikci Duzenle' : 'Yeni Tedarikci'}</h2>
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
          IBAN
          <input value={iban} onChange={(e) => setIban(e.target.value)} />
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
