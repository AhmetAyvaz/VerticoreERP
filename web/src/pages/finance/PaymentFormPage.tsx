import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Supplier } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { todayLocalDate } from '../../utils/date'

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

  const [paymentType, setPaymentType] = useState<'TAHSILAT' | 'ODEME'>(prefillPartyType === 'SUPPLIER' ? 'ODEME' : 'TAHSILAT')
  const [paymentMethod, setPaymentMethod] = useState('NAKIT')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>(prefillPartyType ?? 'CUSTOMER')
  const [partyId, setPartyId] = useState(searchParams.get('partyId') ?? '')
  const [cashBankAccountId, setCashBankAccountId] = useState('')
  const [amount, setAmount] = useState(searchParams.get('amount') ?? '0')
  const [grossAmount, setGrossAmount] = useState('0')
  const [referenceNo, setReferenceNo] = useState('')
  const [counterpartyIban, setCounterpartyIban] = useState('')
  const [bankFeeAmount, setBankFeeAmount] = useState('')
  const [bankFeeVatRate, setBankFeeVatRate] = useState('20')
  const [paymentDate, setPaymentDate] = useState(() => todayLocalDate())
  const [matchedInvoiceId] = useState<number | undefined>(searchParams.get('invoiceId') ? Number(searchParams.get('invoiceId')) : undefined)

  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [error, setError] = useState<string | null>(null)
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
  const posAccounts = accounts.filter((a) => a.accountType === 'POS')
  const selectedAccount = accounts.find((a) => String(a.id) === cashBankAccountId)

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
    setError(null)
    if (partyIdActive && partyIdRequired && !partyId) {
      setError('Cari seçiniz')
      return
    }
    if (!cashBankAccountId) {
      setError('Kasa/Banka/POS hesabı seçiniz')
      return
    }
    if (paymentMethod === 'KREDI_KARTI' && (!posCalc || posCalc.gross <= 0)) {
      setError('Brüt Tutar giriniz')
      return
    }
    if (amountActive && amountConstraints.max != null && Number(amount) > amountConstraints.max) {
      setError(`Tutar en fazla ${amountConstraints.max} olabilir`)
      return
    }
    setSaving(true)
    try {
      await apiClient.post(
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
      navigate(BACK_ROUTE)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Kayıt oluşturulamadı')
      setSaving(false)
    }
  }

  return (
    <div className="form-page">
      <FormPageHeader backRoute={BACK_ROUTE} backLabel="Tahsilat/Ödeme Giriş Listesine Dön" title="Yeni Tahsilat/Ödeme Ekle" formId="payment-form" saving={saving} />
      <div className="form-page-body">
        {error && <p className="form-error">{error}</p>}
        <form id="payment-form" onSubmit={onSubmit}>
          <div className="card-field-grid">
            {paymentTypeActive && (
              <label>
                İşlem Tipi
                <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'TAHSILAT' | 'ODEME')}>
                  <option value="TAHSILAT">Tahsilat</option>
                  <option value="ODEME">Ödeme</option>
                </select>
              </label>
            )}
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
                  .map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {it.name}
                    </option>
                  ))}
              </select>
            </label>
            {partyTypeActive && (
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
            {partyIdActive && (
              <label>
                Cari{partyIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={partyId}
                  onChange={(e) => {
                    setPartyId(e.target.value)
                    setCounterpartyIban('')
                  }}
                  required={partyIdRequired}
                >
                  <option value="">Seçiniz</option>
                  {parties.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.companyName}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {paymentDateActive && (
              <label>
                Tarih{paymentDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <input type="date" value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required={paymentDateRequired} />
              </label>
            )}
          </div>

          {selectedParty && (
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

          {paymentMethod === 'NAKIT' && (
            <div className="card-field-grid">
              <label>
                Kasa{cashBankAccountId === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seçiniz</option>
                  {kasaAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.accountName} ({money(a.currentBalance)} {a.currency})
                    </option>
                  ))}
                </select>
              </label>
              {amountActive && (
                <label>
                  Tutar{amountRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} min={amountConstraints.min} max={amountConstraints.max} required={amountRequired} />
                </label>
              )}
            </div>
          )}

          {paymentMethod === 'HAVALE_EFT' && (
            <div className="card-field-grid">
              <label>
                Bizim Banka Hesabımız
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seçiniz</option>
                  {bankaAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.accountName} ({money(a.currentBalance)} {a.currency})
                    </option>
                  ))}
                </select>
              </label>
              {amountActive && (
                <label>
                  Tutar{amountRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} required={amountRequired} />
                </label>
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

          {paymentMethod === 'KREDI_KARTI' && (
            <div className="card-field-grid">
              <label>
                POS Cihazı
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seçiniz</option>
                  {posAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.accountName} (%{a.commissionRate ?? 0} komisyon)
                    </option>
                  ))}
                </select>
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
        </form>
      </div>
    </div>
  )
}
