import { Briefcase, CreditCard, Link2, Mail, MapPin, User, Users } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { FormPageHeader } from '../../components/FormPageHeader'
import { CurrencyBalanceBreakdown } from '../../components/CurrencyBalanceBreakdown'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PartyAddressManager } from '../../components/PartyAddressManager'
import { PartyBankAccountManager } from '../../components/PartyBankAccountManager'
import { PartyCommunicationChannelManager } from '../../components/PartyCommunicationChannelManager'
import { PartyContactManager } from '../../components/PartyContactManager'
import type {
  AccountMappingRule,
  ChartOfAccount,
  PartyAddress,
  PartyBankAccount,
  PartyCommunicationChannel,
  PartyContact,
  Supplier,
} from '../../api/types'
import {
  getFieldConstraints,
  isFieldActive,
  isFieldRequired,
  isFieldRequiredEffective,
  useFieldDefinitions,
} from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { partyGroupLabel, usePartyGroups } from '../../hooks/usePartyGroups'

const SCREEN_KEY = 'purchases.suppliers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/**
 * bkz. GÖREV bölüm 1-3 (madde 44) - Tam Sayfa Form Donusumu: `CustomerFormPage`
 * ile AYNI desen (bkz. o dosyadaki yorumlar). Rotalar: `/purchases/suppliers/new`
 * ve `/purchases/suppliers/:id/edit`.
 */
export function SupplierFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  // bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 3 -
  // CustomerFormPage.tsx ile AYNI desen.
  const readOnly = searchParams.get('readOnly') === 'true'
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const { items: taxOfficeItems } = useMasterData('TAX_OFFICE')
  const { items: supplierGroupItems } = usePartyGroups('SUPPLIER')
  const { items: currencyItems } = useMasterData('CURRENCY')

  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [currency, setCurrency] = useState('TRY')
  const [paymentTermDays, setPaymentTermDays] = useState('')
  const [specialCode, setSpecialCode] = useState('')
  const [supplierGroupId, setSupplierGroupId] = useState('')
  // bkz. CustomerFormPage.tsx - "Hesap Eşleştirme Kuralları" Faz 2 AYNI desen.
  const [accountCode, setAccountCode] = useState('')
  const [chartOfAccounts, setChartOfAccounts] = useState<ChartOfAccount[]>([])
  const [groupAccountMappings, setGroupAccountMappings] = useState<AccountMappingRule[]>([])
  const accountCodeTouchedRef = useRef(false)
  const [abcClass, setAbcClass] = useState('')
  const [leadTimeDays, setLeadTimeDays] = useState('')
  const [purchasingOwner, setPurchasingOwner] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [addresses, setAddresses] = useState<PartyAddress[]>([])
  const [contacts, setContacts] = useState<PartyContact[]>([])
  // bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7 - bkz.
  // CustomerFormPage.tsx aynı yorum.
  const [bankAccounts, setBankAccounts] = useState<PartyBankAccount[]>([])
  const [communicationChannels, setCommunicationChannels] = useState<PartyCommunicationChannel[]>([])
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)

  const companyNameRef = useRef<HTMLInputElement>(null)
  const taxNumberRef = useRef<HTMLInputElement>(null)
  const taxOfficeRef = useRef<HTMLSelectElement>(null)
  const contactsCardRef = useRef<HTMLDivElement>(null)
  const addressesCardRef = useRef<HTMLDivElement>(null)
  const bankAccountsCardRef = useRef<HTMLDivElement>(null)
  const accountCodeCardRef = useRef<HTMLDivElement>(null)

  const scrollToAndFocus = (el: HTMLElement | null) => {
    if (!el) return
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    el.focus({ preventScroll: true })
  }

  const companyNameActive = isFieldActive(fields, 'company_name')
  const companyNameRequired = isFieldRequired(fields, 'company_name')
  const taxNumberActive = isFieldActive(fields, 'tax_number')
  const taxNumberRequired = isFieldRequired(fields, 'tax_number')
  const taxOfficeActive = isFieldActive(fields, 'tax_office')
  const taxOfficeRequired = isFieldRequiredEffective(fields, 'tax_office', { tax_number: taxNumber })
  const isEfaturaUserActive = isFieldActive(fields, 'is_efaktura_user')
  const ibanRequired = isFieldRequired(fields, 'iban')
  const currencyActive = isFieldActive(fields, 'currency')
  const paymentTermDaysActive = isFieldActive(fields, 'payment_term_days')
  const specialCodeActive = isFieldActive(fields, 'special_code')
  const supplierGroupActive = isFieldActive(fields, 'supplier_group_id')
  const abcClassActive = isFieldActive(fields, 'abc_class')
  const abcClassConstraints = getFieldConstraints(fields, 'abc_class')
  const leadTimeDaysActive = isFieldActive(fields, 'lead_time_days')
  const purchasingOwnerActive = isFieldActive(fields, 'purchasing_owner')

  useEffect(() => {
    if (id) {
      apiClient.get<Supplier>(`/api/purchases/suppliers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setTaxOffice(res.data.taxOffice ?? '')
        setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
        setCurrency(res.data.currency ?? 'TRY')
        setPaymentTermDays(res.data.paymentTermDays != null ? String(res.data.paymentTermDays) : '')
        setSpecialCode(res.data.specialCode ?? '')
        setSupplierGroupId(res.data.supplierGroupId != null ? String(res.data.supplierGroupId) : '')
        if (res.data.accountCode) {
          setAccountCode(res.data.accountCode)
          accountCodeTouchedRef.current = true
        }
        setAbcClass(res.data.abcClass ?? '')
        setLeadTimeDays(res.data.leadTimeDays != null ? String(res.data.leadTimeDays) : '')
        setPurchasingOwner(res.data.purchasingOwner ?? '')
        setIsActive(res.data.isActive ?? true)
        setLoaded(true)
      })
      apiClient
        .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'SUPPLIER', partyId: id } })
        .then((res) => setAddresses(res.data))
      apiClient
        .get<PartyContact[]>('/api/party-contacts', { params: { partyType: 'SUPPLIER', partyId: id } })
        .then((res) => setContacts(res.data))
      apiClient
        .get<PartyBankAccount[]>('/api/party-bank-accounts', { params: { partyType: 'SUPPLIER', partyId: id } })
        .then((res) => setBankAccounts(res.data))
      apiClient
        .get<PartyCommunicationChannel[]>('/api/party-communication-channels', { params: { partyType: 'SUPPLIER', partyId: id } })
        .then((res) => setCommunicationChannels(res.data))
    }
  }, [id])

  // bkz. CustomerFormPage.tsx - "Hesap Eşleştirme Kuralları" Faz 2 AYNI desen (hesap planı +
  // CARI_GRUBU eşleştirmeleri, ACCOUNTING modül izni olmayan roller için sessizce başarısız olur).
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setChartOfAccounts(res.data)).catch(() => {})
    apiClient
      .get<AccountMappingRule[]>('/api/accounting/account-mappings')
      .then((res) => setGroupAccountMappings(res.data.filter((r) => r.partyType === 'SUPPLIER' && r.dimensionType === 'CARI_GRUBU' && r.isActive)))
      .catch(() => {})
  }, [])

  useEffect(() => {
    if (accountCodeTouchedRef.current || !supplierGroupId) return
    const match = groupAccountMappings.find((r) => r.dimensionValueId === Number(supplierGroupId))
    if (match) {
      setAccountCode(match.targetAccountCode)
    }
  }, [supplierGroupId, groupAccountMappings])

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
    if (readOnly) return
    if (companyNameActive && companyNameRequired && !companyName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ticaret Unvani alani zorunludur' })
      scrollToAndFocus(companyNameRef.current)
      return
    }
    if (taxNumberActive && taxNumberRequired && !taxNumber.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'VKN/TCKN alani zorunludur' })
      scrollToAndFocus(taxNumberRef.current)
      return
    }
    if (taxOfficeActive && taxOfficeRequired && !taxOffice.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Vergi Dairesi alani zorunludur' })
      scrollToAndFocus(taxOfficeRef.current)
      return
    }
    if (ibanRequired && bankAccounts.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'En az bir Banka Hesabi/IBAN girilmelidir' })
      scrollToAndFocus(bankAccountsCardRef.current)
      return
    }
    if (!accountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Muhasebe Hesap Kodu alani zorunludur' })
      scrollToAndFocus(accountCodeCardRef.current)
      return
    }
    for (const c of contacts) {
      if (!c.fullName.trim()) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Iletisim Kisileri bolumunde Ad Soyad alani zorunludur' })
        scrollToAndFocus(contactsCardRef.current)
        return
      }
    }
    for (const a of addresses) {
      if (!a.title?.trim() || !a.fullAddress?.trim()) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Adres Bilgileri bolumunde Adres Basligi ve Acik Adres alanlari zorunludur' })
        scrollToAndFocus(addressesCardRef.current)
        return
      }
    }
    setSaving(true)
    try {
      // bkz. master prompt bölüm 6/7 - bkz. CustomerFormPage.tsx aynı yorum.
      const defaultChannel = communicationChannels.find((c) => c.isDefault) ?? communicationChannels[0]
      const defaultBankAccount = bankAccounts.find((a) => a.isDefault) ?? bankAccounts[0]
      const payload = {
        companyName: companyNameActive ? companyName : undefined,
        taxNumber: taxNumberActive ? taxNumber || undefined : undefined,
        taxOffice: taxOfficeActive ? taxOffice || undefined : undefined,
        email: defaultChannel?.email || undefined,
        phone: defaultChannel?.phone || undefined,
        iban: defaultBankAccount?.iban || undefined,
        currency: currencyActive ? currency || undefined : undefined,
        paymentTermDays: paymentTermDaysActive && paymentTermDays ? Number(paymentTermDays) : undefined,
        specialCode: specialCodeActive ? specialCode || undefined : undefined,
        supplierGroupId: supplierGroupActive && supplierGroupId ? Number(supplierGroupId) : undefined,
        accountCode: accountCode.trim(),
        abcClass: abcClassActive ? abcClass || undefined : undefined,
        leadTimeDays: leadTimeDaysActive && leadTimeDays ? Number(leadTimeDays) : undefined,
        purchasingOwner: purchasingOwnerActive ? purchasingOwner || undefined : undefined,
        addresses,
        contacts,
        bankAccounts,
        communicationChannels,
      }
      if (id) {
        await apiClient.put(`/api/purchases/suppliers/${id}`, { ...payload, isActive })
      } else {
        await apiClient.post('/api/purchases/suppliers', payload)
      }
      showNotification({ type: 'success', title: 'Tedarikçi Kaydedildi', message: `${companyName} başarıyla kaydedildi.` })
      navigate('/purchases/suppliers')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Tedarikçi Kaydedilemedi', message: err.response?.data?.message ?? 'Tedarikci kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) {
    return <p className="form-hint">Yukleniyor...</p>
  }

  return (
    <div className="form-page form-page-wide">
      <form id="supplier-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/purchases/suppliers"
          title={readOnly ? 'Tedarikci Incele (Salt Okunur)' : id ? 'Tedarikci Duzenle' : 'Yeni Tedarikci Olustur'}
          formId="supplier-form"
          saving={saving}
          hideSave={readOnly}
        />
        <div className="form-page-body">
          <fieldset disabled={readOnly} style={{ border: 'none', margin: 0, padding: 0 }}>
          <div className="form-page-grid">

          <FormSectionCard icon={User} title="Genel Bilgiler">
            <div className="form-grid-2">
              {companyNameActive && (
                <label className="form-col-span-2">
                  Ticaret Unvani{companyNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input ref={companyNameRef} value={companyName} onChange={(e) => setCompanyName(e.target.value)} required={companyNameRequired} />
                </label>
              )}
              {taxNumberActive && (
                <label>
                  VKN / TCKN{taxNumberRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input
                    ref={taxNumberRef}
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
                  <select ref={taxOfficeRef} value={taxOffice} onChange={(e) => setTaxOffice(e.target.value)} required={taxOfficeRequired}>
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
              {id && (
                <label className="field-checkbox">
                  <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                  Aktif
                </label>
              )}
            </div>
          </FormSectionCard>

          <FormSectionCard
            ref={accountCodeCardRef}
            icon={Link2}
            title="Muhasebe Hesap Bağlantısı"
            description={
              'Bu tedarikçinin yevmiye kayıtlarında kullanılacağı muhasebe hesabı (bkz. Muhasebe > Kurulum > Cari Hesap Bağlantısı). Tedarikçi Grubu seçilince, o grup için bir eşleştirme tanımlıysa otomatik önerilir - elle değiştirilebilir.'
            }
          >
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Muhasebe Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
                <AccountOrTokenPicker
                  accounts={chartOfAccounts}
                  tokens={[]}
                  value={accountCode}
                  onChange={(code) => {
                    accountCodeTouchedRef.current = true
                    setAccountCode(code)
                  }}
                  placeholder="Hesap planından bir hesap seçin..."
                />
              </label>
            </div>
            {id != null && <CurrencyBalanceBreakdown partyId={id} kind="suppliers" />}
          </FormSectionCard>

          <FormSectionCard
            icon={Mail}
            title="Iletisim"
            description="Bu cariyle iletisim kurulacak, amaca gore siniflandirilmis (Genel/Fatura/Muhasebe/Lojistik) e-posta/telefon kanallari."
            className="form-section-card-span-full"
          >
            <PartyCommunicationChannelManager value={communicationChannels} onChange={setCommunicationChannels} />
          </FormSectionCard>

          <FormSectionCard
            ref={addressesCardRef}
            icon={MapPin}
            title="Adres Bilgileri"
            description="Bir cari icin birden fazla adres tanimlanabilir. Fatura ve Sevkiyat icin ayri ayri varsayilan adres secilebilir."
            className="form-section-card-span-full"
          >
            <PartyAddressManager value={addresses} onChange={setAddresses} />
          </FormSectionCard>

          <FormSectionCard
            ref={contactsCardRef}
            icon={Users}
            title="Iletisim Kisileri"
            description="Bu cariyle iletisimde olan kisiler (Finans Sorumlusu, Satin Alma, Depo, Genel Mudur vb.)."
            className="form-section-card-span-full"
          >
            <PartyContactManager value={contacts} onChange={setContacts} />
          </FormSectionCard>

          <FormSectionCard
            ref={bankAccountsCardRef}
            icon={CreditCard}
            title="Finans & Banka"
            description="Bir cari icin birden fazla banka hesabi/IBAN tanimlanabilir; biri Varsayilan Hesap olarak isaretlenir."
            className="form-section-card-span-full"
          >
            <PartyBankAccountManager value={bankAccounts} onChange={setBankAccounts} />
            <div className="form-grid-2" style={{ marginTop: 'var(--space-4)' }}>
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
              {specialCodeActive && (
                <label>
                  Ozel Kod
                  <input value={specialCode} onChange={(e) => setSpecialCode(e.target.value)} />
                </label>
              )}
            </div>
          </FormSectionCard>

          <FormSectionCard icon={Briefcase} title="Satin Alma">
            <div className="form-grid-2">
              {supplierGroupActive && (
                <label>
                  Tedarikci Grubu
                  <select value={supplierGroupId} onChange={(e) => setSupplierGroupId(e.target.value)}>
                    <option value="">Seciniz</option>
                    {supplierGroupItems.map((g) => (
                      <option key={g.id} value={g.id}>
                        {partyGroupLabel(g)}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {abcClassActive && (
                <label>
                  ABC Sinifi
                  {abcClassConstraints.dropdownOptions ? (
                    <select value={abcClass} onChange={(e) => setAbcClass(e.target.value)}>
                      <option value="">Seciniz</option>
                      {abcClassConstraints.dropdownOptions.map((o) => (
                        <option key={o} value={o}>
                          {o}
                        </option>
                      ))}
                    </select>
                  ) : (
                    <input value={abcClass} onChange={(e) => setAbcClass(e.target.value)} maxLength={1} />
                  )}
                </label>
              )}
              {leadTimeDaysActive && (
                <label>
                  Teslimat Suresi (Gun)
                  <input type="number" value={leadTimeDays} onChange={(e) => setLeadTimeDays(e.target.value)} min={0} />
                </label>
              )}
              {purchasingOwnerActive && (
                <label>
                  Satin Alma Sorumlusu
                  <input value={purchasingOwner} onChange={(e) => setPurchasingOwner(e.target.value)} />
                </label>
              )}
            </div>
          </FormSectionCard>
          </div>
          </fieldset>
        </div>
      </form>
    </div>
  )
}
