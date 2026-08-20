import { useEffect, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Supplier } from '../../api/types'
import {
  getFieldConstraints,
  isFieldActive,
  isFieldRequired,
  isFieldRequiredEffective,
  useFieldDefinitions,
} from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'purchases.suppliers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). bkz. serp-spec.md SS0.1/SS1/SS4/SS13 -
 * tum alanlarin gorunurlugu/zorunlulugu field_definitions'tan okunur. Vergi Dairesi'nin
 * zorunlulugu tax_number 10/11 hane kosuluna gore dinamiktir (bkz. V11, CustomerForm ile ayni desen).
 * bkz. V12/PROGRESS.md madde 32 - "e-Fatura Mukellefi mi?" CustomerForm ile ayni desende
 * salt-okunur, debounce'li asenkron sorgu rozeti (READ_ONLY_STATUS). */
export function SupplierForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [country, setCountry] = useState('Turkiye')
  const [city, setCity] = useState('')
  const [district, setDistrict] = useState('')
  const [fullAddress, setFullAddress] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [postalCode, setPostalCode] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [iban, setIban] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const companyNameActive = isFieldActive(fields, 'company_name')
  const companyNameRequired = isFieldRequired(fields, 'company_name')
  const taxNumberActive = isFieldActive(fields, 'tax_number')
  const taxNumberRequired = isFieldRequired(fields, 'tax_number')
  const currentValues = { tax_number: taxNumber }
  const taxOfficeActive = isFieldActive(fields, 'tax_office')
  const taxOfficeRequired = isFieldRequiredEffective(fields, 'tax_office', currentValues)
  const countryActive = isFieldActive(fields, 'country')
  const countryRequired = isFieldRequired(fields, 'country')
  const cityActive = isFieldActive(fields, 'city')
  const cityRequired = isFieldRequired(fields, 'city')
  const districtActive = isFieldActive(fields, 'district')
  const districtRequired = isFieldRequired(fields, 'district')
  const fullAddressActive = isFieldActive(fields, 'full_address')
  const fullAddressRequired = isFieldRequired(fields, 'full_address')
  const emailActive = isFieldActive(fields, 'email')
  const emailConstraints = getFieldConstraints(fields, 'email')
  const phoneActive = isFieldActive(fields, 'phone')
  const postalCodeActive = isFieldActive(fields, 'postal_code')
  const postalCodeConstraints = getFieldConstraints(fields, 'postal_code')
  const isEfaturaUserActive = isFieldActive(fields, 'is_efaktura_user')
  const ibanActive = isFieldActive(fields, 'iban')
  const ibanRequired = isFieldRequired(fields, 'iban')
  const ibanConstraints = getFieldConstraints(fields, 'iban')

  useEffect(() => {
    if (id) {
      apiClient.get<Supplier>(`/api/purchases/suppliers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setTaxOffice(res.data.taxOffice ?? '')
        setCountry(res.data.country ?? 'Turkiye')
        setCity(res.data.city ?? '')
        setDistrict(res.data.district ?? '')
        setFullAddress(res.data.fullAddress ?? '')
        setEmail(res.data.email ?? '')
        setPhone(res.data.phone ?? '')
        setPostalCode(res.data.postalCode ?? '')
        setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
        setIban(res.data.iban ?? '')
        setIsActive(res.data.isActive ?? true)
      })
    }
  }, [id])

  // bkz. V12/PROGRESS.md madde 32 - yalnizca VKN (10) ya da TCKN (11) tam
  // haneye ulastiginda, debounce ile bir kez sorgulanir (her tus vurusunda degil).
  const efaturaRequestId = useRef(0)
  useEffect(() => {
    const trimmed = taxNumber.trim()
    if (trimmed.length !== 10 && trimmed.length !== 11) {
      setEfaturaStatus('idle')
      return
    }
    setEfaturaStatus('loading')
    const requestId = ++efaturaRequestId.current
    const timer = setTimeout(() => {
      apiClient
        .get<{ isEfaturaUser: boolean }>('/api/config/efatura-status', { params: { taxNumber: trimmed } })
        .then((res) => {
          if (efaturaRequestId.current === requestId) {
            setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
          }
        })
        .catch(() => {
          if (efaturaRequestId.current === requestId) {
            setEfaturaStatus('idle')
          }
        })
    }, 400)
    return () => clearTimeout(timer)
  }, [taxNumber])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (companyNameActive && companyNameRequired && !companyName.trim()) {
      setError('Ticaret Unvani alani zorunludur')
      return
    }
    if (taxNumberActive && taxNumberRequired && !taxNumber.trim()) {
      setError('VKN/TCKN alani zorunludur')
      return
    }
    if (taxOfficeActive && taxOfficeRequired && !taxOffice.trim()) {
      setError('Vergi Dairesi alani zorunludur (kurumsal VKN icin)')
      return
    }
    if (countryActive && countryRequired && !country.trim()) {
      setError('Ulke alani zorunludur')
      return
    }
    if (cityActive && cityRequired && !city.trim()) {
      setError('Il alani zorunludur')
      return
    }
    if (districtActive && districtRequired && !district.trim()) {
      setError('Ilce alani zorunludur')
      return
    }
    if (fullAddressActive && fullAddressRequired && !fullAddress.trim()) {
      setError('Acik Adres alani zorunludur')
      return
    }
    if (ibanActive && ibanRequired && !iban.trim()) {
      setError('IBAN alani zorunludur')
      return
    }
    try {
      const payload = {
        companyName: companyNameActive ? companyName : undefined,
        taxNumber: taxNumberActive ? taxNumber || undefined : undefined,
        taxOffice: taxOfficeActive ? taxOffice || undefined : undefined,
        country: countryActive ? country || undefined : undefined,
        city: cityActive ? city || undefined : undefined,
        district: districtActive ? district || undefined : undefined,
        fullAddress: fullAddressActive ? fullAddress || undefined : undefined,
        email: emailActive ? email || undefined : undefined,
        phone: phoneActive ? phone || undefined : undefined,
        postalCode: postalCodeActive ? postalCode || undefined : undefined,
        iban: ibanActive ? iban || undefined : undefined,
      }
      if (id) {
        await apiClient.put(`/api/purchases/suppliers/${id}`, { ...payload, isActive })
      } else {
        await apiClient.post('/api/purchases/suppliers', payload)
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Tedarikci kaydedilemedi')
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {error && <p className="form-error">{error}</p>}
      {companyNameActive && (
        <label>
          Ticaret Unvani{companyNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={companyName} onChange={(e) => setCompanyName(e.target.value)} required={companyNameRequired} />
        </label>
      )}
      {taxNumberActive && (
        <label>
          VKN / TCKN{taxNumberRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input
            value={taxNumber}
            onChange={(e) => setTaxNumber(e.target.value)}
            required={taxNumberRequired}
            placeholder="10 haneli VKN ya da 11 haneli TCKN"
          />
        </label>
      )}
      {isEfaturaUserActive && efaturaStatus !== 'idle' && (
        <label>
          e-Fatura Mukellefi mi?
          {efaturaStatus === 'loading' && <span className="status-badge status-default">Sorgulaniyor...</span>}
          {efaturaStatus === 'efatura' && <span className="status-badge status-approved">e-Fatura Mukellefi</span>}
          {efaturaStatus === 'earsiv' && <span className="status-badge status-open">e-Arsiv Mukellefi</span>}
        </label>
      )}
      {taxOfficeActive && (
        <label>
          Vergi Dairesi{taxOfficeRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={taxOffice} onChange={(e) => setTaxOffice(e.target.value)} required={taxOfficeRequired} />
        </label>
      )}
      {countryActive && (
        <label>
          Ulke{countryRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={country} onChange={(e) => setCountry(e.target.value)} required={countryRequired} />
        </label>
      )}
      {cityActive && (
        <label>
          Il{cityRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={city} onChange={(e) => setCity(e.target.value)} required={cityRequired} />
        </label>
      )}
      {districtActive && (
        <label>
          Ilce{districtRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={district} onChange={(e) => setDistrict(e.target.value)} required={districtRequired} />
        </label>
      )}
      {fullAddressActive && (
        <label>
          Acik Adres{fullAddressRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <textarea value={fullAddress} onChange={(e) => setFullAddress(e.target.value)} required={fullAddressRequired} rows={2} />
        </label>
      )}
      {emailActive && (
        <label>
          E-Posta Adresi
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} pattern={emailConstraints.pattern} />
        </label>
      )}
      {phoneActive && (
        <label>
          Telefon Numarasi
          <input value={phone} onChange={(e) => setPhone(e.target.value)} />
        </label>
      )}
      {postalCodeActive && (
        <label>
          Posta Kodu
          <input value={postalCode} onChange={(e) => setPostalCode(e.target.value)} maxLength={postalCodeConstraints.exactLength} />
        </label>
      )}
      {ibanActive && (
        <label>
          IBAN{ibanRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={iban} onChange={(e) => setIban(e.target.value.toUpperCase())} required={ibanRequired} pattern={ibanConstraints.pattern} />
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
