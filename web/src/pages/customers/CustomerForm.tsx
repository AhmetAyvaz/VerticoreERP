import { useEffect, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Customer } from '../../api/types'
import {
  getFieldConstraints,
  isFieldActive,
  isFieldRequired,
  isFieldRequiredEffective,
  useFieldDefinitions,
} from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'sales.customers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Musteri icin tek
 * kanonik form - Liste sayfasindaki Ekle (id yok) ve Duzenle (id var)
 * aksiyonlarinin ikisi de bu bileseni Modal icinde acar.
 *
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - Kurulum > Alan Ayarlari'ndaki
 * field_definitions kurallari (gorunurluk/zorunluluk/kisit) burada
 * useFieldDefinitions ile dinamik olarak uygulanir. Vergi Dairesi'nin
 * zorunlulugu, tax_number 10 hane (VKN/kurumsal) girildiginde zorunlu,
 * 11 hane (TCKN/bireysel) girildiginde opsiyonel olacak sekilde
 * KOSULLU calisir (bkz. V11 conditional_on_field_key).
 *
 * bkz. V12/PROGRESS.md madde 32 - "e-Fatura Mukellefi mi?" artik elle
 * secilen bir DROPDOWN degil, VKN/TCKN tam 10/11 haneye ulastiginda
 * (her tus vurusunda DEGIL) debounce ile GET /api/config/efatura-status'a
 * sorulan salt-okunur bir durum rozeti (READ_ONLY_STATUS) - kullanici bu
 * degeri hicbir sekilde elle degistiremez, kaydedilen deger de ayrica
 * sunucu tarafinda (CustomerController) yeniden hesaplanir.
 */
export function CustomerForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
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
  const [iban, setIban] = useState('')
  const [postalCode, setPostalCode] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [riskLimit, setRiskLimit] = useState('0')
  const [salesmanCode, setSalesmanCode] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (id) {
      apiClient.get<Customer>(`/api/sales/customers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setTaxOffice(res.data.taxOffice ?? '')
        setCountry(res.data.country ?? 'Turkiye')
        setCity(res.data.city ?? '')
        setDistrict(res.data.district ?? '')
        setFullAddress(res.data.fullAddress ?? '')
        setEmail(res.data.email ?? '')
        setPhone(res.data.phone ?? '')
        setIban(res.data.iban ?? '')
        setPostalCode(res.data.postalCode ?? '')
        setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
        setRiskLimit(String(res.data.riskLimit ?? 0))
        setSalesmanCode(res.data.salesmanCode ?? '')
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
  const ibanActive = isFieldActive(fields, 'iban')
  const ibanConstraints = getFieldConstraints(fields, 'iban')
  const postalCodeActive = isFieldActive(fields, 'postal_code')
  const postalCodeConstraints = getFieldConstraints(fields, 'postal_code')
  const isEfaturaUserActive = isFieldActive(fields, 'is_efaktura_user')
  const riskLimitActive = isFieldActive(fields, 'risk_limiti')
  const riskLimitConstraints = getFieldConstraints(fields, 'risk_limiti')
  const salesmanActive = isFieldActive(fields, 'plasiyer_kodu')
  const salesmanRequired = isFieldRequired(fields, 'plasiyer_kodu')

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (companyNameActive && companyNameRequired && !companyName.trim()) {
      setError('Ticaret Unvani / Musteri Adi Soyadi alani zorunludur')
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
        taxOffice: taxOfficeActive ? taxOffice || undefined : undefined,
        country: countryActive ? country || undefined : undefined,
        city: cityActive ? city || undefined : undefined,
        district: districtActive ? district || undefined : undefined,
        fullAddress: fullAddressActive ? fullAddress || undefined : undefined,
        email: emailActive ? email || undefined : undefined,
        phone: phoneActive ? phone || undefined : undefined,
        iban: ibanActive ? iban || undefined : undefined,
        postalCode: postalCodeActive ? postalCode || undefined : undefined,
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
          Ticaret Unvani / Musteri Adi Soyadi{companyNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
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
      {ibanActive && (
        <label>
          Banka IBAN Numarasi
          <input value={iban} onChange={(e) => setIban(e.target.value.toUpperCase())} pattern={ibanConstraints.pattern} placeholder="TR.." />
        </label>
      )}
      {postalCodeActive && (
        <label>
          Posta Kodu
          <input value={postalCode} onChange={(e) => setPostalCode(e.target.value)} maxLength={postalCodeConstraints.exactLength} />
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
