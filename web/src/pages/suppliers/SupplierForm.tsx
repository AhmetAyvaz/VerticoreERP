import { useEffect, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { PartyAddressManager } from '../../components/PartyAddressManager'
import { Tabs } from '../../components/Tabs'
import type { Supplier } from '../../api/types'
import {
  getFieldConstraints,
  isFieldActive,
  isFieldRequired,
  useFieldDefinitions,
} from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'purchases.suppliers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). bkz. serp-spec.md SS0.1/SS1/SS4/SS13 -
 * tum alanlarin gorunurlugu/zorunlulugu field_definitions'tan okunur.
 * bkz. PROGRESS.md madde 34 - genis (min. 800px), Sekmeli (Genel/Iletisim/Adresler/Finans)
 * ve 2'li Grid yerlesimli tanimlama formu standardina gecirildi; adres artik tekil
 * alanlar degil, "Adresler" sekmesindeki PartyAddressManager (party_addresses, coklu
 * adres) ile yonetilir - CustomerForm.tsx ile ayni desen (bkz. V15 migration).
 * bkz. V12/PROGRESS.md madde 32 - "e-Fatura Mukellefi mi?" salt-okunur, debounce'li
 * asenkron sorgu rozeti (READ_ONLY_STATUS). */
export function SupplierForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [iban, setIban] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const companyNameActive = isFieldActive(fields, 'company_name')
  const companyNameRequired = isFieldRequired(fields, 'company_name')
  const taxNumberActive = isFieldActive(fields, 'tax_number')
  const taxNumberRequired = isFieldRequired(fields, 'tax_number')
  const taxOfficeActive = isFieldActive(fields, 'tax_office')
  const taxOfficeRequired = isFieldRequired(fields, 'tax_office')
  const emailActive = isFieldActive(fields, 'email')
  const emailConstraints = getFieldConstraints(fields, 'email')
  const phoneActive = isFieldActive(fields, 'phone')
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
        setEmail(res.data.email ?? '')
        setPhone(res.data.phone ?? '')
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
      setError('Vergi Dairesi alani zorunludur')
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
        email: emailActive ? email || undefined : undefined,
        phone: phoneActive ? phone || undefined : undefined,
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

  const generalTab = (
    <div className="form-grid-2">
      {companyNameActive && (
        <label className="form-col-span-2">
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
      {taxOfficeActive && (
        <label>
          Vergi Dairesi{taxOfficeRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={taxOffice} onChange={(e) => setTaxOffice(e.target.value)} required={taxOfficeRequired} />
        </label>
      )}
      {isEfaturaUserActive && efaturaStatus !== 'idle' && (
        <label className="form-col-span-2">
          e-Fatura Mukellefi mi?
          {efaturaStatus === 'loading' && <span className="status-badge status-default">Sorgulaniyor...</span>}
          {efaturaStatus === 'efatura' && <span className="status-badge status-approved">e-Fatura Mukellefi</span>}
          {efaturaStatus === 'earsiv' && <span className="status-badge status-open">e-Arsiv Mukellefi</span>}
        </label>
      )}
      {id && (
        <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      )}
    </div>
  )

  const contactTab = (
    <div className="form-grid-2">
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
    </div>
  )

  const financeTab = (
    <div className="form-grid-2">
      {ibanActive && (
        <label className="form-col-span-2">
          IBAN{ibanRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input
            value={iban}
            onChange={(e) => setIban(e.target.value.toUpperCase())}
            required={ibanRequired}
            pattern={ibanConstraints.pattern}
          />
        </label>
      )}
    </div>
  )

  return (
    <form onSubmit={onSubmit}>
      {error && <p className="form-error">{error}</p>}
      <Tabs
        tabs={[
          { key: 'general', label: 'Genel Bilgiler', content: generalTab },
          { key: 'contact', label: 'Iletisim', content: contactTab },
          { key: 'addresses', label: 'Adresler', content: <PartyAddressManager partyType="SUPPLIER" partyId={id} /> },
          { key: 'finance', label: 'Finans & Banka', content: financeTab },
        ]}
      />
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
