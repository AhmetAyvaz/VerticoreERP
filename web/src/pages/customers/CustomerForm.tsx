import { useEffect, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { PartyAddressManager } from '../../components/PartyAddressManager'
import { Tabs } from '../../components/Tabs'
import type { Customer, PartyAddress } from '../../api/types'
import {
  getFieldConstraints,
  isFieldActive,
  isFieldRequired,
  isFieldRequiredEffective,
  useFieldDefinitions,
} from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { partyGroupLabel, usePartyGroups } from '../../hooks/usePartyGroups'

const SCREEN_KEY = 'sales.customers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Musteri icin tek
 * kanonik form - Liste sayfasindaki Ekle (id yok) ve Duzenle (id var)
 * aksiyonlarinin ikisi de bu bileseni Modal icinde acar.
 *
 * bkz. PROGRESS.md madde 34 - genis (min. 800px), Sekmeli (Genel/Iletisim/
 * Adresler/Finans) ve 2'li Grid yerlesimli tanimlama formu standardina
 * gecirildi. Adres artik tekil alanlar degil, "Adresler" sekmesindeki
 * PartyAddressManager (party_addresses, coklu adres) ile yonetilir - V11'de
 * eklenen country/city/district/full_address/postal_code kolonlari V15'te
 * DROP edildi (bkz. serp-spec.md SS0.1/SS1/SS4/SS13, V15 migration).
 *
 * bkz. PROGRESS.md madde 36 - PartyAddressManager artik KONTROLLU: adresler
 * bu formun kendi state'inde tutulur, ayri API cagrisi yapilmaz - Kaydet'e
 * basmadan da adres eklenebilir/duzenlenebilir/silinebilir, tumu TEK bir
 * POST/PUT isteginde (`addresses[]`) musteri verisiyle AYNI transaction'da
 * backend'e yazilir (bkz. CustomerController, PartyAddressUpsertService).
 *
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - Kurulum > Alan Ayarlari'ndaki
 * field_definitions kurallari (gorunurluk/zorunluluk/kisit) burada
 * useFieldDefinitions ile dinamik olarak uygulanir.
 *
 * bkz. V12/PROGRESS.md madde 32 - "e-Fatura Mukellefi mi?" artik elle
 * secilen bir DROPDOWN degil, VKN/TCKN tam 10/11 haneye ulastiginda
 * (her tus vurusunda DEGIL) debounce ile GET /api/config/efatura-status'a
 * sorulan salt-okunur bir durum rozeti (READ_ONLY_STATUS).
 */
export function CustomerForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  // bkz. PROGRESS.md madde 38 - Vergi Dairesi/Musteri Grubu/Para Birimi artik
  // "Sistem Tanimlamalari" master verisinden beslenir (field_definitions.
  // dropdown_options='MASTER:<CATEGORY>' sentinel'i - bkz. useMasterData).
  const { items: taxOfficeItems } = useMasterData('TAX_OFFICE')
  // bkz. GÖREV bölüm 1-2 (V20) - Musteri Grubu artik master_data_items'tan degil,
  // hiyerarsik party_groups'tan (SATIS > Kurulum > Musteri Grup Listesi) beslenir.
  const { items: customerGroupItems } = usePartyGroups('CUSTOMER')
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [iban, setIban] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [riskLimit, setRiskLimit] = useState('0')
  const [salesmanCode, setSalesmanCode] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [paymentTermDays, setPaymentTermDays] = useState('')
  const [customerGroupId, setCustomerGroupId] = useState('')
  const [specialCode, setSpecialCode] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [addresses, setAddresses] = useState<PartyAddress[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (id) {
      apiClient.get<Customer>(`/api/sales/customers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setTaxOffice(res.data.taxOffice ?? '')
        setEmail(res.data.email ?? '')
        setPhone(res.data.phone ?? '')
        setIban(res.data.iban ?? '')
        setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
        setRiskLimit(String(res.data.riskLimit ?? 0))
        setSalesmanCode(res.data.salesmanCode ?? '')
        setCurrency(res.data.currency ?? 'TRY')
        setPaymentTermDays(res.data.paymentTermDays != null ? String(res.data.paymentTermDays) : '')
        setCustomerGroupId(res.data.customerGroupId != null ? String(res.data.customerGroupId) : '')
        setSpecialCode(res.data.specialCode ?? '')
        setIsActive(res.data.isActive ?? true)
      })
      apiClient
        .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId: id } })
        .then((res) => setAddresses(res.data))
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
  const taxOfficeActive = isFieldActive(fields, 'tax_office')
  // bkz. V11 conditional_on_field_key - VKN (10 hane) icin zorunlu, TCKN (11 hane) icin opsiyonel.
  const taxOfficeRequired = isFieldRequiredEffective(fields, 'tax_office', { tax_number: taxNumber })
  const emailActive = isFieldActive(fields, 'email')
  const emailConstraints = getFieldConstraints(fields, 'email')
  const phoneActive = isFieldActive(fields, 'phone')
  const ibanActive = isFieldActive(fields, 'iban')
  const ibanConstraints = getFieldConstraints(fields, 'iban')
  const isEfaturaUserActive = isFieldActive(fields, 'is_efaktura_user')
  const riskLimitActive = isFieldActive(fields, 'risk_limiti')
  const riskLimitConstraints = getFieldConstraints(fields, 'risk_limiti')
  const salesmanActive = isFieldActive(fields, 'plasiyer_kodu')
  const salesmanRequired = isFieldRequired(fields, 'plasiyer_kodu')
  const currencyActive = isFieldActive(fields, 'currency')
  const paymentTermDaysActive = isFieldActive(fields, 'payment_term_days')
  const customerGroupActive = isFieldActive(fields, 'customer_group_id')
  const specialCodeActive = isFieldActive(fields, 'special_code')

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
      setError('Vergi Dairesi alani zorunludur')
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
        email: emailActive ? email || undefined : undefined,
        phone: phoneActive ? phone || undefined : undefined,
        iban: ibanActive ? iban || undefined : undefined,
        riskLimit: riskLimitActive ? Number(riskLimit) : undefined,
        salesmanCode: salesmanActive ? salesmanCode || undefined : undefined,
        currency: currencyActive ? currency || undefined : undefined,
        paymentTermDays: paymentTermDaysActive && paymentTermDays ? Number(paymentTermDays) : undefined,
        customerGroupId: customerGroupActive && customerGroupId ? Number(customerGroupId) : undefined,
        specialCode: specialCodeActive ? specialCode || undefined : undefined,
        addresses,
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

  const generalTab = (
    <div className="form-grid-2">
      {companyNameActive && (
        <label className="form-col-span-2">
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
      {taxOfficeActive && (
        <label>
          Vergi Dairesi{taxOfficeRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <select value={taxOffice} onChange={(e) => setTaxOffice(e.target.value)} required={taxOfficeRequired}>
            <option value="">Seciniz</option>
            {withPreservedValue(taxOfficeItems, taxOffice).map((it) => (
              <option key={masterDataValue(it)} value={masterDataValue(it)}>
                {it.name}
              </option>
            ))}
          </select>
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
      {salesmanActive && (
        <label>
          Plasiyer Kodu{salesmanRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={salesmanCode} onChange={(e) => setSalesmanCode(e.target.value)} required={salesmanRequired} />
        </label>
      )}
      {customerGroupActive && (
        <label>
          Musteri Grubu
          <select value={customerGroupId} onChange={(e) => setCustomerGroupId(e.target.value)}>
            <option value="">Seciniz</option>
            {customerGroupItems.map((g) => (
              <option key={g.id} value={g.id}>
                {partyGroupLabel(g)}
              </option>
            ))}
          </select>
        </label>
      )}
      {specialCodeActive && (
        <label>
          Ozel Kod
          <input value={specialCode} onChange={(e) => setSpecialCode(e.target.value)} />
        </label>
      )}
      {id && (
        <label className="field-checkbox">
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
          Banka IBAN Numarasi
          <input value={iban} onChange={(e) => setIban(e.target.value.toUpperCase())} pattern={ibanConstraints.pattern} placeholder="TR.." />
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
      {currencyActive && (
        <label>
          Para Birimi
          <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
            {withPreservedValue(currencyItems, currency).map((it) => (
              <option key={masterDataValue(it)} value={masterDataValue(it)}>
                {masterDataValue(it)} - {it.name}
              </option>
            ))}
          </select>
        </label>
      )}
      {paymentTermDaysActive && (
        <label>
          Odeme Vadesi (Gun)
          <input type="number" value={paymentTermDays} onChange={(e) => setPaymentTermDays(e.target.value)} min={0} />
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
          { key: 'addresses', label: 'Adresler', content: <PartyAddressManager value={addresses} onChange={setAddresses} /> },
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
