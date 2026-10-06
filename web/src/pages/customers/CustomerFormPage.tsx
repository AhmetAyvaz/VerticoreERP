import { CreditCard, Link2, Mail, MapPin, User, Users } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { CurrencyBalanceBreakdown } from '../../components/CurrencyBalanceBreakdown'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PartyAddressManager } from '../../components/PartyAddressManager'
import { PartyBankAccountManager } from '../../components/PartyBankAccountManager'
import { PartyCommunicationChannelManager } from '../../components/PartyCommunicationChannelManager'
import { PartyContactManager } from '../../components/PartyContactManager'
import type {
  AccountMappingRule,
  ChartOfAccount,
  Customer,
  PartyAddress,
  PartyBankAccount,
  PartyCommunicationChannel,
  PartyContact,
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
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'sales.customers.form'

type EfaturaStatus = 'idle' | 'loading' | 'efatura' | 'earsiv'

/**
 * bkz. GÖREV bölüm 1-3 (madde 44) - Tam Sayfa Form Donusumu: eski Modal +
 * Sekme (Tabs) yapisi TAMAMEN kaldirildi (bkz. git gecmisi - eski
 * `CustomerForm.tsx`, `CustomerListPage.tsx` icindeki `Modal`). Rotalar:
 * `/sales/customers/new` (id yok) ve `/sales/customers/:id/edit` (id var) -
 * ikisi de bu TEK bileseni render eder, `useParams` ile ayirt edilir.
 *
 * <p>bkz. GÖREV bölüm 3 - Sticky Header (`FormPageHeader`) + daima acik
 * "modern kart" bolumleri (`FormSectionCard`, akordeon YOK) dikey olarak
 * dizilir. bkz. GÖREV bölüm 4 - Adres Bilgileri ve Iletisim Kisileri artik
 * dinamik, her satiri DAIMA duzenlenebilir dizi bileşenleri
 * (`PartyAddressManager`/`PartyContactManager`), Kaydet'e basilana kadar
 * yerel state'te tutulur, TEK bir POST/PUT payload'inda backend'e gonderilir.
 */
export function CustomerFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  // bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
  // EKRANLARI TEMİZLİĞİ" master prompt bölüm 3 - tablolardan Cari ismine tıklayınca AYNI
  // `/sales/customers/:id/edit` rotasına `?readOnly=true` ile gelinir; form TAMAMEN aynı kalır,
  // yalnızca `<fieldset disabled>` ile (SalesInvoiceFormPage.tsx'teki AYNI desen, bkz. madde 75)
  // kilitlenir.
  const readOnly = searchParams.get('readOnly') === 'true'
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const { items: taxOfficeItems } = useMasterData('TAX_OFFICE')
  const { items: customerGroupItems } = usePartyGroups('CUSTOMER')
  const { items: currencyItems } = useMasterData('CURRENCY')

  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [efaturaStatus, setEfaturaStatus] = useState<EfaturaStatus>('idle')
  const [riskLimit, setRiskLimit] = useState('0')
  const [maxChequeTermDays, setMaxChequeTermDays] = useState('')
  const [salesmanCode, setSalesmanCode] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [paymentTermDays, setPaymentTermDays] = useState('')
  const [customerGroupId, setCustomerGroupId] = useState('')
  const [specialCode, setSpecialCode] = useState('')
  // bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU alan, account_mapping_rules (CARI
  // boyutu) tablosuna açılan vitrin. `accountCodeTouchedRef` - kullanıcı bu alana ELLE
  // dokunmadıysa (ya da var olan kayıttan zaten dolu geldiyse) Cari Grubu seçimi bir
  // CARI_GRUBU eşleştirmesi öneriyorsa otomatik doldurulur; kullanıcı elle değiştirirse
  // ya da kayıtlı bir değer varsa bir daha ASLA üzerine yazılmaz.
  const [accountCode, setAccountCode] = useState('')
  const [chartOfAccounts, setChartOfAccounts] = useState<ChartOfAccount[]>([])
  const [groupAccountMappings, setGroupAccountMappings] = useState<AccountMappingRule[]>([])
  const accountCodeTouchedRef = useRef(false)
  // bkz. PROGRESS madde 135 ([TC-SAT-081/082/087] / [TC-FIYAT-003/004]).
  const [ext, setExt] = useState({ commercialMessageConsent: false, commercialMessageConsentDate: '', kvkkNoticeDate: '', kepAddress: '', mersisNo: '', tradeRegistryNo: '', isEarsivUser: false, regionCode: '', salesChannel: '' })
  const [isActive, setIsActive] = useState(true)
  const [retailDefault, setRetailDefault] = useState(false)
  const [addresses, setAddresses] = useState<PartyAddress[]>([])
  const [contacts, setContacts] = useState<PartyContact[]>([])
  // bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7 - statik tekli
  // "Banka IBAN Numarası"/E-Posta/Telefon alanlarının yerine geçen dinamik listeler
  // (Adresler/İletişim Kişileri ile AYNI desen - Kaydet'e basılana kadar yerel state).
  const [bankAccounts, setBankAccounts] = useState<PartyBankAccount[]>([])
  const [communicationChannels, setCommunicationChannels] = useState<PartyCommunicationChannel[]>([])
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)

  // bkz. GÖREV bölüm 3.3 (Kritik Kural) - dogal HTML5 `required`/`max` ile
  // KAPSANMAYAN ozel dogrulama hatalarinda ilgili alana yumusak kaydirma +
  // focus icin referanslar (sticky header offset'i index.css'teki
  // `scroll-margin-top` ile zaten garanti edilir).
  const companyNameRef = useRef<HTMLInputElement>(null)
  const taxNumberRef = useRef<HTMLInputElement>(null)
  const taxOfficeRef = useRef<HTMLSelectElement>(null)
  const salesmanCodeRef = useRef<HTMLInputElement>(null)
  const riskLimitRef = useRef<HTMLInputElement>(null)
  // bkz. GÖREV bölüm 4.A/4.B - Iletisim Kisileri/Adres Bilgileri dinamik dizi
  // hatalarinda (tek bir sabit input olmadigi icin) ilgili KART'a kaydirilir.
  const contactsCardRef = useRef<HTMLDivElement>(null)
  const addressesCardRef = useRef<HTMLDivElement>(null)
  const accountCodeCardRef = useRef<HTMLDivElement>(null)

  const scrollToAndFocus = (el: HTMLElement | null) => {
    if (!el) return
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    el.focus({ preventScroll: true })
  }

  useEffect(() => {
    if (id) {
      apiClient.get<Customer>(`/api/sales/customers/${id}`).then((res) => {
        setCompanyName(res.data.companyName)
        setTaxNumber(res.data.taxNumber ?? '')
        setTaxOffice(res.data.taxOffice ?? '')
        setEfaturaStatus(res.data.isEfaturaUser ? 'efatura' : 'earsiv')
        setRiskLimit(String(res.data.riskLimit ?? 0))
        setMaxChequeTermDays(res.data.maxChequeTermDays ? String(res.data.maxChequeTermDays) : '')
        setSalesmanCode(res.data.salesmanCode ?? '')
        setCurrency(res.data.currency ?? 'TRY')
        setPaymentTermDays(res.data.paymentTermDays != null ? String(res.data.paymentTermDays) : '')
        setCustomerGroupId(res.data.customerGroupId != null ? String(res.data.customerGroupId) : '')
        setSpecialCode(res.data.specialCode ?? '')
        if (res.data.accountCode) {
          setAccountCode(res.data.accountCode)
          // bkz. sınıf yorumu - var olan kayıttan gelen değer zaten deliberate bir seçim,
          // Cari Grubu değişince otomatik öneri bunun üzerine ASLA yazmamalı.
          accountCodeTouchedRef.current = true
        }
        setExt({
          commercialMessageConsent: res.data.commercialMessageConsent ?? false,
          commercialMessageConsentDate: res.data.commercialMessageConsentDate ?? '',
          kvkkNoticeDate: res.data.kvkkNoticeDate ?? '',
          kepAddress: res.data.kepAddress ?? '', mersisNo: res.data.mersisNo ?? '',
          tradeRegistryNo: res.data.tradeRegistryNo ?? '', isEarsivUser: res.data.isEarsivUser ?? false,
          regionCode: res.data.regionCode ?? '', salesChannel: res.data.salesChannel ?? '',
        })
        setIsActive(res.data.isActive ?? true)
        setRetailDefault(res.data.retailDefault ?? false)
        setLoaded(true)
      })
      apiClient
        .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId: id } })
        .then((res) => setAddresses(res.data))
      apiClient
        .get<PartyContact[]>('/api/party-contacts', { params: { partyType: 'CUSTOMER', partyId: id } })
        .then((res) => setContacts(res.data))
      apiClient
        .get<PartyBankAccount[]>('/api/party-bank-accounts', { params: { partyType: 'CUSTOMER', partyId: id } })
        .then((res) => setBankAccounts(res.data))
      apiClient
        .get<PartyCommunicationChannel[]>('/api/party-communication-channels', { params: { partyType: 'CUSTOMER', partyId: id } })
        .then((res) => setCommunicationChannels(res.data))
    }
  }, [id])

  // bkz. "Hesap Eşleştirme Kuralları" Faz 2 - hesap planı (picker için) + CARI_GRUBU
  // eşleştirmeleri (Cari Grubu seçilince otomatik öneri için) bir kez çekilir. `.catch(() =>
  // {})` - ACCOUNTING modülünde görüntüleme yetkisi olmayan bir rol (ör. Satış Personeli) bu
  // sayfayı açtığında sessizce başarısız olur, otomatik öneri çalışmaz ama ZORUNLU alanın
  // kendisi (elle giriş) yine de kullanılabilir kalır.
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setChartOfAccounts(res.data)).catch(() => {})
    apiClient
      .get<AccountMappingRule[]>('/api/accounting/account-mappings')
      .then((res) => setGroupAccountMappings(res.data.filter((r) => r.partyType === 'CUSTOMER' && r.dimensionType === 'CARI_GRUBU' && r.isActive)))
      .catch(() => {})
  }, [])

  // bkz. sınıf yorumu (accountCodeTouchedRef) - Cari Grubu değişince, o grup için bir
  // eşleştirme TANIMLIYSA ve kullanıcı Muhasebe Hesap Kodu alanına henüz dokunmadıysa otomatik
  // doldurulur; grup yoksa/eşleştirmesi yoksa hiçbir şey yapılmaz (alan yine de ZORUNLU kalır).
  useEffect(() => {
    if (accountCodeTouchedRef.current || !customerGroupId) return
    const match = groupAccountMappings.find((r) => r.dimensionValueId === Number(customerGroupId))
    if (match) {
      setAccountCode(match.targetAccountCode)
    }
  }, [customerGroupId, groupAccountMappings])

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
    if (readOnly) return
    if (companyNameActive && companyNameRequired && !companyName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ticaret Unvanı / Müşteri Adı Soyadı alanı zorunludur' })
      scrollToAndFocus(companyNameRef.current)
      return
    }
    if (taxNumberActive && taxNumberRequired && !taxNumber.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'VKN/TCKN alanı zorunludur' })
      scrollToAndFocus(taxNumberRef.current)
      return
    }
    if (taxOfficeActive && taxOfficeRequired && !taxOffice.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Vergi Dairesi alanı zorunludur' })
      scrollToAndFocus(taxOfficeRef.current)
      return
    }
    if (salesmanActive && salesmanRequired && !salesmanCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Plasiyer Kodu alanı zorunludur' })
      scrollToAndFocus(salesmanCodeRef.current)
      return
    }
    if (riskLimitActive && riskLimitConstraints.max != null && Number(riskLimit) > riskLimitConstraints.max) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: `Risk Limiti en fazla ${riskLimitConstraints.max} olabilir` })
      scrollToAndFocus(riskLimitRef.current)
      return
    }
    if (!accountCode.trim() && idParam) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Muhasebe Hesap Kodu alanı zorunludur' })
      scrollToAndFocus(accountCodeCardRef.current)
      return
    }
    for (const c of contacts) {
      if (!c.fullName.trim()) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'İletişim Kisileri bolumunde Ad Soyad alanı zorunludur' })
        scrollToAndFocus(contactsCardRef.current)
        return
      }
    }
    for (const a of addresses) {
      if (!a.title?.trim() || !a.fullAddress?.trim()) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Adres Bilgileri bolumunde Adres Basligi ve Açık Adres alanları zorunludur' })
        scrollToAndFocus(addressesCardRef.current)
        return
      }
    }
    setSaving(true)
    try {
      // bkz. master prompt bölüm 6/7 - eski tekli email/phone/iban alanları artık dinamik
      // listelerden türetilir (varsayılan/GENEL işaretli satır, yoksa ilk satır) - hem geriye
      // dönük field_definitions doğrulaması hem de customers.email/phone/iban senkronu
      // (bkz. CustomerController) bu türetilmiş değerleri kullanır.
      const defaultChannel = communicationChannels.find((c) => c.isDefault) ?? communicationChannels[0]
      const defaultBankAccount = bankAccounts.find((a) => a.isDefault) ?? bankAccounts[0]
      const payload = {
        companyName: companyNameActive ? companyName : undefined,
        taxNumber: taxNumberActive ? taxNumber || undefined : undefined,
        taxOffice: taxOfficeActive ? taxOffice || undefined : undefined,
        email: defaultChannel?.email || undefined,
        phone: defaultChannel?.phone || undefined,
        iban: defaultBankAccount?.iban || undefined,
        riskLimit: riskLimitActive ? Number(riskLimit) : undefined,
        maxChequeTermDays: maxChequeTermDays ? Number(maxChequeTermDays) : null,
        salesmanCode: salesmanActive ? salesmanCode || undefined : undefined,
        currency: currencyActive ? currency || undefined : undefined,
        paymentTermDays: paymentTermDaysActive && paymentTermDays ? Number(paymentTermDays) : undefined,
        customerGroupId: customerGroupActive && customerGroupId ? Number(customerGroupId) : undefined,
        specialCode: specialCodeActive ? specialCode || undefined : undefined,
        accountCode: accountCode.trim(),
        commercialMessageConsent: ext.commercialMessageConsent,
        commercialMessageConsentDate: ext.commercialMessageConsent ? ext.commercialMessageConsentDate || todayLocalDate() : undefined,
        kvkkNoticeDate: ext.kvkkNoticeDate || undefined,
        kepAddress: ext.kepAddress.trim() || undefined,
        mersisNo: ext.mersisNo.trim() || undefined,
        tradeRegistryNo: ext.tradeRegistryNo.trim() || undefined,
        isEarsivUser: ext.isEarsivUser,
        regionCode: ext.regionCode.trim() || undefined,
        salesChannel: ext.salesChannel.trim() || undefined,
        retailDefault,
        addresses,
        contacts,
        bankAccounts,
        communicationChannels,
      }
      if (id) {
        await apiClient.put(`/api/sales/customers/${id}`, { ...payload, isActive })
      } else {
        await apiClient.post('/api/sales/customers', payload)
      }
      showNotification({ type: 'success', title: 'Müşteri Kaydedildi', message: `${companyName} başarıyla kaydedildi.` })
      navigate('/sales/customers')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Müşteri Kaydedilemedi', message: err.response?.data?.message ?? 'Müşteri kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  return (
    <div className="form-page form-page-flow">
      <form id="customer-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/sales/customers"
          title={readOnly ? 'Müşteri İncele (Salt Okunur)' : id ? 'Müşteri Düzenle' : 'Yeni Müşteri Oluştur'}
          formId="customer-form"
          saving={saving}
          hideSave={readOnly}
        />
        <div className="form-page-body">
          <fieldset disabled={readOnly} style={{ border: 'none', margin: 0, padding: 0 }}>
          <FormSectionCard flat icon={User} title="Genel Bilgiler">
            <div className="form-grid-flow">
              {companyNameActive && (
                <label className="form-col-span-2">
                  Ticaret Unvanı / Müşteri Adı Soyadı{companyNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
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
                    <option value="">Seçiniz</option>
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
                  {efaturaStatus === 'loading' && <span className="status-badge status-default">Sorgulanıyor...</span>}
                  {efaturaStatus === 'efatura' && <span className="status-badge status-approved">e-Fatura Mükellefi</span>}
                  {efaturaStatus === 'earsiv' && <span className="status-badge status-open">e-Arşiv Mükellefi</span>}
                </label>
              )}
              {salesmanActive && (
                <label>
                  Plasiyer Kodu{salesmanRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input ref={salesmanCodeRef} value={salesmanCode} onChange={(e) => setSalesmanCode(e.target.value)} required={salesmanRequired} />
                </label>
              )}
              {customerGroupActive && (
                <label>
                  Müşteri Grubu
                  <select value={customerGroupId} onChange={(e) => setCustomerGroupId(e.target.value)}>
                    <option value="">Seçiniz</option>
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
                  Özel Kod
                  <input value={specialCode} onChange={(e) => setSpecialCode(e.target.value)} />
                </label>
              )}
              <label className="field-checkbox">
                <input type="checkbox" checked={retailDefault} onChange={(e) => setRetailDefault(e.target.checked)} />
                Nihai Tüketici (perakende) carisi
                <span className="form-hint">POS gün sonu ve müşterisiz perakende satışlarda bu cari kullanılır; şirkette tek cari olabilir.</span>
              </label>
              {id && (
                <label className="field-checkbox">
                  <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                  Aktif
                </label>
              )}
            </div>
          </FormSectionCard>

          <FormSectionCard
            flat
            ref={accountCodeCardRef}
            icon={Link2}
            title="Muhasebe Hesap Bağlantısı"
            helpKey="party.accountLink"
          >
            <div className="form-grid-flow">
              <label className="form-col-span-2">
                Muhasebe Hesap Kodu <span className="form-hint">(boş bırakılırsa yeni alt hesap otomatik açılır)</span>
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
            {id != null && <CurrencyBalanceBreakdown partyId={id} kind="customers" />}
          </FormSectionCard>

          <FormSectionCard flat icon={User} title="e-Dönüşüm / Sicil / Fiyat Boyutu">
            <div className="form-grid-flow">
              <label>KVKK Aydınlatma Tarihi<input type="date" value={ext.kvkkNoticeDate} onChange={(e) => setExt({ ...ext, kvkkNoticeDate: e.target.value })} /></label>
              <label className="field-checkbox">
                <input type="checkbox" checked={ext.commercialMessageConsent} onChange={(e) => setExt({ ...ext, commercialMessageConsent: e.target.checked, commercialMessageConsentDate: e.target.checked ? ext.commercialMessageConsentDate || todayLocalDate() : '' })} />
                Ticari elektronik ileti onayı (6563 / İYS){ext.commercialMessageConsent && ext.commercialMessageConsentDate ? ` — ${ext.commercialMessageConsentDate}` : ''}
              </label>
              <label>KEP Adresi<input value={ext.kepAddress} onChange={(e) => setExt({ ...ext, kepAddress: e.target.value })} placeholder="ornek@hs01.kep.tr" /></label>
              <label>MERSİS No<input value={ext.mersisNo} onChange={(e) => setExt({ ...ext, mersisNo: e.target.value })} /></label>
              <label>Ticaret Sicil No<input value={ext.tradeRegistryNo} onChange={(e) => setExt({ ...ext, tradeRegistryNo: e.target.value })} /></label>
              <label>Bölge<input value={ext.regionCode} onChange={(e) => setExt({ ...ext, regionCode: e.target.value })} placeholder="MARMARA / EGE ..." /></label>
              <label>Satış Kanalı<input value={ext.salesChannel} onChange={(e) => setExt({ ...ext, salesChannel: e.target.value })} placeholder="MT / GT / HORECA ..." /></label>
              <label className="field-checkbox">
                <input type="checkbox" checked={ext.isEarsivUser} onChange={(e) => setExt({ ...ext, isEarsivUser: e.target.checked })} /> e-Arşiv Mükellefi
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard
            flat
            icon={Mail}
            title="İletişim"
            helpKey="party.communication"
          >
            <PartyCommunicationChannelManager value={communicationChannels} onChange={setCommunicationChannels} />
          </FormSectionCard>

          <FormSectionCard
            flat
            ref={addressesCardRef}
            icon={MapPin}
            title="Adres Bilgileri"
            helpKey="party.addresses"
          >
            <PartyAddressManager value={addresses} onChange={setAddresses} />
          </FormSectionCard>

          <FormSectionCard
            flat
            ref={contactsCardRef}
            icon={Users}
            title="İletişim Kisileri"
            helpKey="party.contacts"
          >
            <PartyContactManager value={contacts} onChange={setContacts} />
          </FormSectionCard>

          <FormSectionCard
            flat
            icon={CreditCard}
            title="Finans & Banka"
            helpKey="party.banks"
          >
            <PartyBankAccountManager value={bankAccounts} onChange={setBankAccounts} />
            <div className="form-grid-flow" style={{ marginTop: 'var(--space-4)' }}>
              {riskLimitActive && (
                <label>
                  Risk Limiti
                  <input
                    ref={riskLimitRef}
                    type="number"
                    value={riskLimit}
                    onChange={(e) => setRiskLimit(e.target.value)}
                    min={riskLimitConstraints.min}
                    max={riskLimitConstraints.max}
                  />
                </label>
              )}
              <label>
                Azami Çek/Senet Vadesi (gün) <span className="form-hint">(vitrinde ortalama vade bunu aşamaz; boş = sınırsız)</span>
                <input type="number" min={1} max={730} value={maxChequeTermDays} onChange={(e) => setMaxChequeTermDays(e.target.value)} />
              </label>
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
                  Ödeme Vadesi (Gün)
                  <input type="number" value={paymentTermDays} onChange={(e) => setPaymentTermDays(e.target.value)} min={0} />
                </label>
              )}
            </div>
          </FormSectionCard>
          </fieldset>
        </div>
      </form>
    </div>
  )
}
