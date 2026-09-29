import { useStandardVatRate } from '../../hooks/useStandardVatRate'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { CashBankAccount, Customer, Supplier } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { todayLocalDate } from '../../utils/date'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { DateField } from '../../components/DateField'
import { FxRateInfo } from '../../components/FxRateInfo'
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText, cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'

const SCREEN_KEY = 'finance.transactions.form'
const BACK_ROUTE = '/finance/transactions'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

const uuid = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`)

/**
 * bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris Sayfasi), SS0.1/SS1/SS4/SS13.
 *
 * <p>bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 3 - Liste ekranından (`PaymentListPage.tsx`) AYRILDI, artık Stok Ekleme
 * mimarisinde (`FormPageHeader`, sol üstte "← Tahsilat/Ödeme Giriş Listesine Dön") tam sayfa
 * bir form. (A) Cari seçilince Bakiye/VKN-TCKN/IBAN bilgi kartı; (B) Ödeme Yöntemi'ne göre
 * reaktif alanlar; KREDİ KARTI/SANAL POS'ta Brüt girilince ANLIK hesaplanan, KESİNLİKLE
 * salt-okunur Komisyon/Komisyon KDV/Net alanları (`Brüt = Net + Komisyon + KomisyonKDV`).
 */
export function PaymentFormPage() {
  const navigate = useNavigate()
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [searchParams] = useSearchParams()
  const { items: paymentTypeItems } = useMasterData('PAYMENT_TYPE')
  const prefillPartyType = searchParams.get('partyType') === 'SUPPLIER' ? 'SUPPLIER' : searchParams.get('partyType') === 'CUSTOMER' ? 'CUSTOMER' : null

  // bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN)..." master promptu bölüm 2 - "İşlem Tipi Dropdown
  // Güncellemesi": Tahsilat/Ödeme'nin yanına cariden BAĞIMSIZ 3. bir seçenek eklendi.
  const [paymentType, setPaymentType] = useState<'TAHSILAT' | 'ODEME' | 'VIRMAN'>(prefillPartyType === 'SUPPLIER' ? 'ODEME' : 'TAHSILAT')
  const { getBoolean: getSystemBoolean } = useSystemSettings()
  const internalTransferEnabled = getSystemBoolean('FIN_ENABLE_INTERNAL_TRANSFER', true)
  // bkz. CheckNoteController#create'in AYNI parametresi - modül kapalıyken "Çek/Senet" seçeneği
  // dropdown'da GÖRÜNMEZ (eskiden yalnızca menü seviyesinde gizleniyordu, formun kendisine hiç
  // yansımıyordu - bkz. AUDIT_REPORT.md v5 bulgu 2.1'in aynı ilkesi burada da uygulanır).
  const checkNoteTrackingEnabled = getSystemBoolean('FIN_CHECK_NOTE_TRACKING_ENABLED', true)
  const [internalSourceAccountId, setInternalSourceAccountId] = useState('')
  const [internalTargetAccountId, setInternalTargetAccountId] = useState('')
  // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Kaynak/Hedef hesap para birimi
  // FARKLIYSA zorunlu "Hedef Tutar" (kör otomatik çevirme YOK - kullanıcı TCMB önerisini
  // görüp onaylar/değiştirir, bkz. aşağıdaki öneri efekti).
  const [internalTargetAmount, setInternalTargetAmount] = useState('')
  const [internalTargetAmountTouched, setInternalTargetAmountTouched] = useState(false)
  const [internalDescription, setInternalDescription] = useState('')
  const [paymentMethod, setPaymentMethod] = useState('NAKIT')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>(prefillPartyType ?? 'CUSTOMER')
  const [partyId, setPartyId] = useState(searchParams.get('partyId') ?? '')
  const [cashBankAccountId, setCashBankAccountId] = useState('')
  const [amount, setAmount] = useState(searchParams.get('amount') ?? '0')
  const [grossAmount, setGrossAmount] = useState('0')
  const [referenceNo, setReferenceNo] = useState('')
  const [counterpartyIban, setCounterpartyIban] = useState('')
  const [bankFeeAmount, setBankFeeAmount] = useState('')
  const defaultVat = useStandardVatRate()
  const [bankFeeVatRate, setBankFeeVatRate] = useState(defaultVat)
  useEffect(() => setBankFeeVatRate(defaultVat), [defaultVat])
  const [paymentDate, setPaymentDate] = useState(() => todayLocalDate())
  const [matchedInvoiceId] = useState<number | undefined>(searchParams.get('invoiceId') ? Number(searchParams.get('invoiceId')) : undefined)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 4 -
  // Ödeme Yöntemi = "Çek/Senet" (bkz. V17 master data PAYMENT_TYPE.CEK_SENET) seçildiğinde
  // dinamik render olan alanlar - eski bağımsız CheckNoteFormPage.tsx'in TAŞINMIŞ hali. Yön
  // (ALINAN/VERILEN) burada AYRI bir alan DEĞİL, zaten seçilmiş olan `paymentType`den türetilir
  // (TAHSILAT->ALINAN, ODEME->VERILEN) - eski standalone formdaki gereksiz tekrar kaldırıldı.
  const [instrumentType, setInstrumentType] = useState<'CEK' | 'SENET'>('CEK')
  // bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet.
  const [checkCurrency, setCheckCurrency] = useState('TRY')
  const [checkExchangeRate, setCheckExchangeRate] = useState('')
  const [instrumentNumber, setInstrumentNumber] = useState('')
  const [checkBankName, setCheckBankName] = useState('')
  const [checkDueDate, setCheckDueDate] = useState(() => todayLocalDate())
  const [checkAmount, setCheckAmount] = useState('0')
  const [checkCashBankAccountId, setCheckCashBankAccountId] = useState('')

  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [idempotencyKey] = useState(() => uuid())

  const paymentTypeActive = isFieldActive(fields, 'payment_type')
  const partyTypeActive = isFieldActive(fields, 'party_type')
  const partyIdActive = isFieldActive(fields, 'party_id')
  const partyIdRequired = isFieldRequired(fields, 'party_id')
  const amountActive = isFieldActive(fields, 'tutar')
  const amountRequired = isFieldRequired(fields, 'tutar')
  const amountConstraints = getFieldConstraints(fields, 'tutar')
  const paymentDateActive = isFieldActive(fields, 'payment_date')
  const paymentDateRequired = isFieldRequired(fields, 'payment_date')

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }, [])

  const parties = partyType === 'CUSTOMER' ? customers : suppliers
  const selectedParty = parties.find((p) => String(p.id) === partyId)

  useEffect(() => {
    if (selectedParty?.iban && !counterpartyIban) setCounterpartyIban(selectedParty.iban)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [partyId])

  const kasaAccounts = accounts.filter((a) => a.accountType === 'KASA')
  const bankaAccounts = accounts.filter((a) => a.accountType === 'BANKA')
  // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - döviz POS/Kredi Kartı bilinçli
  // olarak kapsam dışı (komisyon oranının hangi para biriminde uygulandığı ayrı bir konu);
  // sunucu zaten reddediyor (bkz. PaymentController#computeAmounts), burada seçilemez bile.
  const posAccounts = accounts.filter((a) => a.accountType === 'POS' && (a.currency ?? 'TRY') === 'TRY')
  const selectedAccount = accounts.find((a) => String(a.id) === cashBankAccountId)
  const internalSourceAccount = accounts.find((a) => String(a.id) === internalSourceAccountId)
  const internalTargetAccount = accounts.find((a) => String(a.id) === internalTargetAccountId)
  const virmanCrossCurrency = Boolean(
    internalSourceAccount &&
      internalTargetAccount &&
      (internalSourceAccount.currency ?? 'TRY') !== (internalTargetAccount.currency ?? 'TRY'),
  )

  // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Hedef Tutar için TCMB ÖNERİSİ
  // (kör otomatik çevirme DEĞİL - kullanıcı elle değiştirebilir, bkz. `internalTargetAmountTouched`).
  useEffect(() => {
    if (!virmanCrossCurrency || !internalSourceAccount || !internalTargetAccount || internalTargetAmountTouched) return
    const amt = Number(amount) || 0
    if (amt <= 0) return
    const srcCur = internalSourceAccount.currency ?? 'TRY'
    const tgtCur = internalTargetAccount.currency ?? 'TRY'
    let cancelled = false
    const rateFor = (currency: string) =>
      currency === 'TRY'
        ? Promise.resolve(1)
        : apiClient
            .get<{ selling: number }>('/api/exchange-rates/set', { params: { currency, date: paymentDate } })
            .then((res) => res.data.selling)
    Promise.all([rateFor(srcCur), rateFor(tgtCur)])
      .then(([srcRate, tgtRate]) => {
        if (cancelled || !tgtRate) return
        const suggested = (amt * srcRate) / tgtRate
        setInternalTargetAmount(suggested.toFixed(2))
      })
      .catch(() => {})
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [virmanCrossCurrency, internalSourceAccountId, internalTargetAccountId, amount, paymentDate, internalTargetAmountTouched])

  const posCalc = useMemo(() => {
    if (paymentMethod !== 'KREDI_KARTI' || !selectedAccount) return null
    const gross = Number(grossAmount) || 0
    const commissionRate = selectedAccount.commissionRate ?? 0
    const commissionVatRate = selectedAccount.commissionVatRate ?? 20
    const commission = Math.round(gross * (commissionRate / 100) * 100) / 100
    const commissionVat = Math.round(commission * (commissionVatRate / 100) * 100) / 100
    const net = gross - commission - commissionVat
    return { gross, commission, commissionVat, net }
  }, [paymentMethod, selectedAccount, grossAmount])

  const havaleFeeCalc = useMemo(() => {
    const fee = Number(bankFeeAmount) || 0
    if (paymentMethod !== 'HAVALE_EFT' || fee <= 0) return null
    const feeVat = Math.round(fee * ((Number(bankFeeVatRate) || 0) / 100) * 100) / 100
    return { fee, feeVat }
  }, [paymentMethod, bankFeeAmount, bankFeeVatRate])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()

    // bkz. GÖREV bölüm 3 "İş Kural ve Kısıtları" - Kural 1 (Aynı Hesap Engeli) + zorunlu alanlar.
    if (paymentType === 'VIRMAN') {
      if (!internalSourceAccountId || !internalTargetAccountId) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kaynak ve Hedef Hesap seçiniz' })
        return
      }
      if (internalSourceAccountId === internalTargetAccountId) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kaynak Hesap ile Hedef Hesap aynı olamaz' })
        return
      }
      if (!amount || Number(amount) <= 0) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Tutar sıfırdan büyük olmalıdır' })
        return
      }
      // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - farklı para birimli
      // hesaplar arası transferde Hedef Tutar zorunlu (backend de AYNI kuralı uygular).
      if (virmanCrossCurrency && (!internalTargetAmount || Number(internalTargetAmount) <= 0)) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Farklı para birimli hesaplar arası transferde Hedef Tutar giriniz' })
        return
      }
      setSaving(true)
      try {
        await apiClient.post('/api/finance/internal-transfers', {
          sourceAccountId: Number(internalSourceAccountId),
          targetAccountId: Number(internalTargetAccountId),
          amount: Number(amount),
          targetAmount: virmanCrossCurrency ? Number(internalTargetAmount) : undefined,
          transferDate: paymentDate,
          description: internalDescription || undefined,
        })
        showNotification({ type: 'success', title: 'Virman Kaydedildi', message: 'İç transfer başarıyla oluşturuldu.' })
        navigate(BACK_ROUTE)
      } catch (err: any) {
        showNotification({ type: 'error', title: 'Kayıt Oluşturulamadı', message: err.response?.data?.message ?? 'Kayıt oluşturulamadı' })
        setSaving(false)
      }
      return
    }

    if (partyIdActive && partyIdRequired && !partyId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Cari seçiniz' })
      return
    }

    // bkz. GÖREV bölüm 4 - "Çek/Senet" seçiliyken kayıt AYRI bir belge türüdür (backend
    // DEĞİŞTİRİLMEDİ, mevcut `/api/finance/checks` uç noktasına gönderilir - bkz.
    // PaymentListPage.tsx'teki `checkNoteToPaymentRow` adaptörü bu kaydı listede geri gösterir).
    if (paymentMethod === 'CEK_SENET') {
      if (!partyId || !checkDueDate) {
        showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Cari ve vade tarihi zorunlu' })
        return
      }
      setSaving(true)
      try {
        await apiClient.post(
          '/api/finance/checks',
          {
            instrumentType,
            direction: paymentType === 'ODEME' ? 'VERILEN' : 'ALINAN',
            partyType,
            partyId: Number(partyId),
            instrumentNumber: instrumentNumber || undefined,
            bankName: checkBankName || undefined,
            dueDate: checkDueDate,
            amount: Number(checkAmount),
            currency: checkCurrency || undefined,
            exchangeRate: checkExchangeRate ? Number(checkExchangeRate) : undefined,
            cashBankAccountId: checkCashBankAccountId ? Number(checkCashBankAccountId) : undefined,
          },
          { headers: { 'Idempotency-Key': idempotencyKey } },
        )
        showNotification({ type: 'success', title: 'Çek/Senet Kaydedildi', message: 'Çek/Senet başarıyla kaydedildi.' })
        navigate(BACK_ROUTE)
      } catch (err: any) {
        showNotification({ type: 'error', title: 'Çek/Senet Kaydedilemedi', message: err.response?.data?.message ?? 'Çek/Senet kaydedilemedi' })
        setSaving(false)
      }
      return
    }

    if (!cashBankAccountId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kasa/Banka/POS hesabı seçiniz' })
      return
    }
    if (paymentMethod === 'KREDI_KARTI' && (!posCalc || posCalc.gross <= 0)) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Brüt Tutar giriniz' })
      return
    }
    if (amountActive && amountConstraints.max != null && Number(amount) > amountConstraints.max) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: `Tutar en fazla ${amountConstraints.max} olabilir` })
      return
    }
    setSaving(true)
    try {
      const resp = await apiClient.post<{ warning?: string; paymentNumber?: string }>(
        '/api/finance/payments',
        {
          paymentType: paymentTypeActive ? paymentType : undefined,
          paymentMethod,
          partyType: partyTypeActive ? partyType : undefined,
          partyId: partyIdActive && partyId ? Number(partyId) : undefined,
          cashBankAccountId: Number(cashBankAccountId),
          amount: paymentMethod === 'KREDI_KARTI' ? undefined : amountActive ? Number(amount) : undefined,
          grossAmount: paymentMethod === 'KREDI_KARTI' ? Number(grossAmount) : undefined,
          bankFeeAmount: paymentMethod === 'HAVALE_EFT' && bankFeeAmount ? Number(bankFeeAmount) : undefined,
          bankFeeVatRate: paymentMethod === 'HAVALE_EFT' && bankFeeAmount ? Number(bankFeeVatRate) : undefined,
          referenceNo: paymentMethod === 'HAVALE_EFT' ? referenceNo || undefined : undefined,
          counterpartyIban: paymentMethod === 'HAVALE_EFT' ? counterpartyIban || undefined : undefined,
          paymentDate: paymentDateActive ? paymentDate : undefined,
          matchedInvoiceId,
        },
        { headers: { 'Idempotency-Key': idempotencyKey } },
      )
      showNotification({
        type: 'success',
        title: 'Kayıt Oluşturuldu',
        message: resp.data?.paymentNumber
          ? `${resp.data.paymentNumber} numaralı Tahsilat/Ödeme fişi oluşturuldu.`
          : 'Tahsilat/Ödeme başarıyla kaydedildi.',
      })
      // bkz. PROGRESS madde 114 bölüm 4.3 / madde 135 BÖLÜM E ([TC-VERGI-171]) - eşleşen aktif
      // yevmiye otomasyon kuralı yoksa VEYA VUK 459 nakit tevsik sınırı aşıldıysa kayıt oluşur
      // ama kullanıcı uyarılır.
      if (resp.data?.warning) {
        const isTevsik = resp.data.warning.includes('VUK 459')
        showNotification({
          type: 'warning',
          title: isTevsik ? 'Nakit Tevsik Uyarısı (VUK 459)' : 'Yevmiye Fişi Oluşturulmadı',
          message: resp.data.warning,
        })
      }
      navigate(BACK_ROUTE)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kayıt Oluşturulamadı', message: err.response?.data?.message ?? 'Kayıt oluşturulamadı' })
      setSaving(false)
    }
  }

  return (
    <div className="form-page-wide">
      <FormPageHeader backRoute={BACK_ROUTE} backLabel="Tahsilat/Ödeme Giriş Listesine Dön" title="Yeni Tahsilat/Ödeme Ekle" formId="payment-form" saving={saving} />
      <div className="form-page-body">
        <form id="payment-form" onSubmit={onSubmit}>
          <div className="card-field-grid">
            {paymentTypeActive && (
              <label>
                İşlem Tipi
                <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'TAHSILAT' | 'ODEME' | 'VIRMAN')}>
                  <option value="TAHSILAT">Tahsilat</option>
                  <option value="ODEME">Ödeme</option>
                  {internalTransferEnabled && <option value="VIRMAN">İç Transfer (Virman)</option>}
                </select>
              </label>
            )}
            {paymentType !== 'VIRMAN' && (
              <label>
                Ödeme Yöntemi
                <select
                  value={paymentMethod}
                  onChange={(e) => {
                    setPaymentMethod(e.target.value)
                    setCashBankAccountId('')
                  }}
                >
                  <option value="NAKIT">Nakit</option>
                  <option value="HAVALE_EFT">Havale / EFT</option>
                  <option value="KREDI_KARTI">Kredi Kartı / Sanal POS</option>
                  {withPreservedValue(paymentTypeItems, paymentMethod)
                    .filter((it) => !['NAKIT', 'HAVALE_EFT', 'KREDI_KARTI'].includes(masterDataValue(it)))
                    .filter((it) => masterDataValue(it) !== 'CEK_SENET' || checkNoteTrackingEnabled)
                    .map((it) => (
                      <option key={masterDataValue(it)} value={masterDataValue(it)}>
                        {it.name}
                      </option>
                    ))}
                </select>
              </label>
            )}
            {/* bkz. GÖREV bölüm 2 "Dinamik Form Davranışı" - İç Transfer seçiliyken Cari Seçim
                Alanı TAMAMEN gizlenir (customer_id/supplier_id backend'e hiç gönderilmez). */}
            {paymentType !== 'VIRMAN' && partyTypeActive && (
              <label>
                Cari Tipi
                <select
                  value={partyType}
                  onChange={(e) => {
                    setPartyType(e.target.value as 'CUSTOMER' | 'SUPPLIER')
                    setPartyId('')
                    setCounterpartyIban('')
                  }}
                >
                  <option value="CUSTOMER">Müşteri</option>
                  <option value="SUPPLIER">Tedarikçi</option>
                </select>
              </label>
            )}
            {paymentType !== 'VIRMAN' && partyIdActive && (
              <label>
                <span>Cari{partyIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <LookupField
                  options={parties}
                  getId={(p) => p.id!}
                  columns={partyLookupColumns<Customer | Supplier>()}
                  getDisplayLabel={partyDisplayLabel}
                  searchText={partySearchText}
                  value={partyId ? Number(partyId) : ''}
                  onChange={(id) => {
                    setPartyId(String(id))
                    setCounterpartyIban('')
                  }}
                  required={partyIdRequired}
                  placeholder="Cari ara..."
                />
              </label>
            )}
            {paymentDateActive && (
              <label>
                <span>Tarih{paymentDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <DateField value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required={paymentDateRequired} />
              </label>
            )}
          </div>

          {paymentType !== 'VIRMAN' && selectedParty && (
            <div style={{ background: 'var(--color-surface-alt, #f8fafc)', padding: '0.9rem', borderRadius: 'var(--radius)', margin: '0.75rem 0' }}>
              <div className="form-grid-2">
                <div>
                  <strong>Bakiye:</strong> {money(selectedParty.balance)}{' '}
                  {selectedParty.balance != null && selectedParty.balance > 0 ? '(Borçlu)' : selectedParty.balance != null && selectedParty.balance < 0 ? '(Alacaklı)' : ''}
                </div>
                <div>
                  <strong>VKN/TCKN:</strong> {selectedParty.taxNumber ?? '-'}
                </div>
                <div className="form-col-span-2">
                  <strong>Kayıtlı IBAN:</strong> {selectedParty.iban ?? '-'}
                </div>
              </div>
            </div>
          )}

          {paymentType === 'VIRMAN' && (
            // bkz. GÖREV bölüm 2 "Dinamik Form Davranışı" - Kaynak Hesap (Çıkan)/Hedef Hesap
            // (Giren) dropdown'ları (Kasa VEYA Banka hesapları), Tutar/Tarih/Açıklama.
            <div className="card-field-grid">
              <label>
                <span>Kaynak Hesap (Çıkan){internalSourceAccountId === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <LookupField
                  options={[...kasaAccounts, ...bankaAccounts]}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={internalSourceAccountId ? Number(internalSourceAccountId) : ''}
                  onChange={(id) => {
                    setInternalSourceAccountId(String(id))
                    setInternalTargetAmountTouched(false)
                  }}
                  required
                  placeholder="Hesap ara..."
                />
              </label>
              <label>
                <span>Hedef Hesap (Giren){internalTargetAccountId === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <LookupField
                  options={[...kasaAccounts, ...bankaAccounts]}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={internalTargetAccountId ? Number(internalTargetAccountId) : ''}
                  onChange={(id) => {
                    setInternalTargetAccountId(String(id))
                    setInternalTargetAmountTouched(false)
                  }}
                  required
                  placeholder="Hesap ara..."
                />
              </label>
              {internalSourceAccountId !== '' && internalSourceAccountId === internalTargetAccountId && (
                // Kural 1 - Aynı Hesap Engeli: canlı uyarı.
                <div className="form-error form-col-span-2">Kaynak Hesap ile Hedef Hesap aynı olamaz.</div>
              )}
              <label>
                Tutar {internalSourceAccount && internalSourceAccount.currency !== 'TRY' && `(${internalSourceAccount.currency})`}
                <input type="number" step="0.01" min="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required />
              </label>
              <label>
                Tarih
                <DateField value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required />
              </label>
              {/* bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Kaynak/Hedef
                  hesabın para birimi FARKLIYSA "Hedef Tutar" zorunlu; TCMB kuruyla ÖNERİLİR,
                  kullanıcı onaylar/değiştirir (kör otomatik çevirme YOK). */}
              {virmanCrossCurrency && (
                <label>
                  <span>Hedef Tutar ({internalTargetAccount?.currency})<span style={{ color: 'var(--color-danger)' }}> *</span></span>
                  <input
                    type="number"
                    step="0.01"
                    min="0.01"
                    value={internalTargetAmount}
                    onChange={(e) => {
                      setInternalTargetAmount(e.target.value)
                      setInternalTargetAmountTouched(true)
                    }}
                    required
                  />
                </label>
              )}
              {virmanCrossCurrency && internalSourceAccount && internalSourceAccount.currency !== 'TRY' && (
                <div className="form-col-span-2">
                  <FxRateInfo currency={internalSourceAccount.currency} date={paymentDate} amount={Number(amount) || 0} />
                </div>
              )}
              <label className="form-col-span-2">
                Açıklama
                <input value={internalDescription} onChange={(e) => setInternalDescription(e.target.value)} placeholder="Opsiyonel..." />
              </label>
            </div>
          )}

          {paymentType !== 'VIRMAN' && paymentMethod === 'NAKIT' && (
            <div className="card-field-grid">
              <label>
                <span>Kasa{cashBankAccountId === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <LookupField
                  options={kasaAccounts}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={cashBankAccountId ? Number(cashBankAccountId) : ''}
                  onChange={(id) => setCashBankAccountId(String(id))}
                  required
                  placeholder="Kasa ara..."
                />
              </label>
              {amountActive && (
                <label>
                  Tutar {selectedAccount && selectedAccount.currency !== 'TRY' && `(${selectedAccount.currency})`}
                 <span> {amountRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                  <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} min={amountConstraints.min} max={amountConstraints.max} required={amountRequired} />
                </label>
              )}
              {selectedAccount && selectedAccount.currency !== 'TRY' && (
                <div className="form-col-span-2">
                  <FxRateInfo currency={selectedAccount.currency} date={paymentDate} amount={Number(amount) || 0} />
                </div>
              )}
            </div>
          )}

          {paymentType !== 'VIRMAN' && paymentMethod === 'HAVALE_EFT' && (
            <div className="card-field-grid">
              <label>
                Bizim Banka Hesabımız
                <LookupField
                  options={bankaAccounts}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={cashBankAccountId ? Number(cashBankAccountId) : ''}
                  onChange={(id) => setCashBankAccountId(String(id))}
                  required
                  placeholder="Banka hesabı ara..."
                />
              </label>
              {amountActive && (
                <label>
                  Tutar {selectedAccount && selectedAccount.currency !== 'TRY' && `(${selectedAccount.currency})`}
                 <span> {amountRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                  <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} required={amountRequired} />
                </label>
              )}
              {selectedAccount && selectedAccount.currency !== 'TRY' && (
                <div className="form-col-span-2">
                  <FxRateInfo currency={selectedAccount.currency} date={paymentDate} amount={Number(amount) || 0} />
                </div>
              )}
              <label>
                Karşı Taraf IBAN
                <input value={counterpartyIban} onChange={(e) => setCounterpartyIban(e.target.value)} />
              </label>
              <label>
                Dekont No
                <input value={referenceNo} onChange={(e) => setReferenceNo(e.target.value)} />
              </label>
              <label>
                Banka Masrafı (opsiyonel)
                <input type="number" step="0.01" value={bankFeeAmount} onChange={(e) => setBankFeeAmount(e.target.value)} />
              </label>
              <label>
                Masraf KDV Oranı (%)
                <input type="number" step="0.01" value={bankFeeVatRate} onChange={(e) => setBankFeeVatRate(e.target.value)} disabled={!bankFeeAmount} />
              </label>
              {havaleFeeCalc && (
                <div className="form-col-span-2" style={{ fontSize: '0.85rem', color: 'var(--color-text-secondary)' }}>
                  Masraf KDV Tutarı: {money(havaleFeeCalc.feeVat)} - Toplam Etki: {money(havaleFeeCalc.fee + havaleFeeCalc.feeVat)}
                </div>
              )}
            </div>
          )}

          {paymentType !== 'VIRMAN' && paymentMethod === 'KREDI_KARTI' && (
            <div className="card-field-grid">
              <label>
                POS Cihazı
                <LookupField
                  options={posAccounts}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={cashBankAccountId ? Number(cashBankAccountId) : ''}
                  onChange={(id) => setCashBankAccountId(String(id))}
                  required
                  placeholder="POS cihazı ara..."
                />
              </label>
              <label>
                Brüt Tahsilat Tutarı
                <input type="number" step="0.01" value={grossAmount} onChange={(e) => setGrossAmount(e.target.value)} required />
              </label>
              {/* bkz. bölüm 3 "Strict POS Formülü & Read-Only Guard" - AŞAĞIDAKİ 3 ALAN KESİNLİKLE salt-okunur. */}
              <label>
                Banka Komisyon Tutarı
                <input value={money(posCalc?.commission)} disabled title="Otomatik hesaplanır, değiştirilemez" />
              </label>
              <label>
                Komisyon KDV Tutarı
                <input value={money(posCalc?.commissionVat)} disabled title="Otomatik hesaplanır, değiştirilemez" />
              </label>
              <label>
                Net Hesaba Geçecek Tutar
                <input value={money(posCalc?.net)} disabled title="Brüt - Komisyon - Komisyon KDV; elle girilemez" style={{ fontWeight: 700 }} />
              </label>
            </div>
          )}

          {/* bkz. GÖREV bölüm 4 "Dinamik Form Alanları" - eski CheckNoteFormPage.tsx'in TAŞINMIŞ
           * alanları. Cari/Cari Tipi zaten üstteki ortak bloktan gelir - burada TEKRARLANMAZ. */}
          {paymentType !== 'VIRMAN' && paymentMethod === 'CEK_SENET' && (
            <div className="card-field-grid">
              {/* bkz. ISLETME_KURULUM_BULGULARI.md madde 48 - burada oluşturulan çek/senet
               * kaydının, durumu (portföyde/ciro/tahsile verildi vb.) sonradan nerede takip
               * edildiği açık değildi. */}
              <p className="form-hint form-col-span-2" style={{ margin: 0 }}>
                Bu çek/senet kaydedildikten sonra durumu (Portföyde, Ciro Edildi, Tahsile Verildi vb.){' '}
                <Link to="/finance/check-portfolio">Çek/Senet Portföyü</Link> ekranından takip edilir.
              </p>
              <label>
                Enstrüman Tipi
                <select value={instrumentType} onChange={(e) => setInstrumentType(e.target.value as 'CEK' | 'SENET')}>
                  <option value="CEK">Çek</option>
                  <option value="SENET">Senet</option>
                </select>
              </label>
              <label>
                Enstrüman No
                <input value={instrumentNumber} onChange={(e) => setInstrumentNumber(e.target.value)} />
              </label>
              <label>
                Kesideci Banka
                <input value={checkBankName} onChange={(e) => setCheckBankName(e.target.value)} />
              </label>
              <label>
                <span>Vade Tarihi{checkDueDate === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}</span>
                <DateField value={checkDueDate} onChange={(e) => setCheckDueDate(e.target.value)} required />
              </label>
              <label>
                Tutar
                <input type="number" value={checkAmount} onChange={(e) => setCheckAmount(e.target.value)} required />
              </label>
              <label>
                Kasa/Banka Hesabı (opsiyonel)
                <LookupField
                  options={accounts.filter((a) => a.accountType !== 'POS')}
                  getId={(a) => a.id!}
                  columns={cashBankAccountLookupColumns}
                  getDisplayLabel={cashBankAccountDisplayLabel}
                  searchText={cashBankAccountSearchText}
                  value={checkCashBankAccountId ? Number(checkCashBankAccountId) : ''}
                  onChange={(id) => setCheckCashBankAccountId(String(id))}
                  placeholder="Kasa/Banka ara..."
                />
              </label>
              {/* bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet: para birimi +
                  deftere alınan kur. Dönem sonu "Kur Değerleme" ekranı bu bilgiyle çalışır. */}
              <label>
                Para Birimi
                <input
                  value={checkCurrency}
                  onChange={(e) => setCheckCurrency(e.target.value.toUpperCase())}
                  maxLength={3}
                  placeholder="TRY"
                />
              </label>
              {checkCurrency && checkCurrency !== 'TRY' && (
                <label>
                  Deftere Alınan Kur
                  <input
                    type="number"
                    step="0.0001"
                    value={checkExchangeRate}
                    onChange={(e) => setCheckExchangeRate(e.target.value)}
                    placeholder="Boşsa kabul tarihli TCMB kuru"
                  />
                </label>
              )}
            </div>
          )}
        </form>
      </div>
    </div>
  )
}
