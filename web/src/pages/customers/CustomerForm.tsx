import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'sales.customers.form'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Musteri icin tek
 * kanonik form - Liste sayfasindaki Ekle (id yok) ve Duzenle (id var)
 * aksiyonlarinin ikisi de bu bileseni Modal icinde acar.
 *
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - Kurulum > Alan Ayarlari'ndaki
 * field_definitions kurallari (gorunurluk/zorunluluk/kisit) burada
 * useFieldDefinitions ile dinamik olarak uygulanir (Faz 2 pilot ekrani).
 */
export function CustomerForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [riskLimit, setRiskLimit] = useState('0')
  const [salesmanCode, setSalesmanCode] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (id) {
      apiClient.get<Customer>(`/api/sales/customers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setRiskLimit(String(res.data.riskLimit ?? 0))
        setSalesmanCode(res.data.salesmanCode ?? '')
        setIsActive(res.data.isActive ?? true)
      })
    }
  }, [id])

  const companyNameActive = isFieldActive(fields, 'company_name')
  const companyNameRequired = isFieldRequired(fields, 'company_name')
  const riskLimitActive = isFieldActive(fields, 'risk_limiti')
  const riskLimitConstraints = getFieldConstraints(fields, 'risk_limiti')
  const taxNumberActive = isFieldActive(fields, 'tckn_vergi_no')
  const taxNumberRequired = isFieldRequired(fields, 'tckn_vergi_no')
  const salesmanActive = isFieldActive(fields, 'plasiyer_kodu')
  const salesmanRequired = isFieldRequired(fields, 'plasiyer_kodu')

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (companyNameActive && companyNameRequired && !companyName.trim()) {
      setError('Ticari Unvan alani zorunludur')
      return
    }
    if (taxNumberActive && taxNumberRequired && !taxNumber.trim()) {
      setError('TCKN/Vergi No alani zorunludur')
      return
    }
    if (salesmanActive && salesmanRequired && !salesmanCode.trim()) {
      setError('Plasiyer Kodu alani zorunludur')
      return
    }
    if (riskLimitActive && riskLimitConstraints.max != null && Number(riskLimit) > riskLimitConstraints.max) {
      setError(`Risk Limiti en fazla ${riskLimitConstraints.max} olabilir`)
      return
    }
    try {
      const payload = {
        companyName: companyNameActive ? companyName : undefined,
        taxNumber: taxNumberActive ? taxNumber || undefined : undefined,
        riskLimit: riskLimitActive ? Number(riskLimit) : undefined,
        salesmanCode: salesmanActive ? salesmanCode || undefined : undefined,
      }
      if (id) {
        await apiClient.put(`/api/sales/customers/${id}`, { ...payload, isActive })
      } else {
        await apiClient.post('/api/sales/customers', payload)
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Musteri kaydedilemedi')
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {error && <p className="form-error">{error}</p>}
      {companyNameActive && (
        <label>
          Ticari Unvan{companyNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={companyName} onChange={(e) => setCompanyName(e.target.value)} required={companyNameRequired} />
        </label>
      )}
      {taxNumberActive && (
        <label>
          TCKN/Vergi No{taxNumberRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} required={taxNumberRequired} />
        </label>
      )}
      {riskLimitActive && (
        <label>
          Risk Limiti
          <input
            type="number"
            value={riskLimit}
            onChange={(e) => setRiskLimit(e.target.value)}
            min={riskLimitConstraints.min}
            max={riskLimitConstraints.max}
          />
        </label>
      )}
      {salesmanActive && (
        <label>
          Plasiyer Kodu{salesmanRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={salesmanCode} onChange={(e) => setSalesmanCode(e.target.value)} required={salesmanRequired} />
        </label>
      )}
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
