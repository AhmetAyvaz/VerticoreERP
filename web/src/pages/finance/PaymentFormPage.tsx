import { ArrowLeft } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, CheckNote, Customer, Payment, Supplier } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'finance.transactions.form'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

const uuid = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`)

/**
 * bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris Sayfasi), SS0.1/SS1/SS4/SS13.
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS ve Tahsilat/Odeme Modulu..." master prompt bolum 2
 * - TAM yeniden yazildi: (A) Cari secilince Borc/Alacak Bakiyesi + VKN/TCKN + Kayitli IBAN
 * bilgi karti; (B) Odeme Yontemi'ne gore reaktif alanlar (NAKIT -&gt; yalnizca Kasa; HAVALE/
 * EFT -&gt; Banka + Karsi Taraf IBAN (cari secilince auto-fill) + Dekont No + opsiyonel
 * Banka Masrafi/KDV'si; KREDI KARTI/SANAL POS -&gt; POS cihazi + Brut Tutar girilince ANLIK
 * hesaplanan, KESINLIKLE salt-okunur Komisyon/KomisyonKDV/Net alanlari - Net ASLA elle
 * girilmez, `Brut = Net + Komisyon + KomisyonKDV` istemci tarafinda da BIREBIR ayni
 * formulle turetilir, backend'in kendi hesaplamasiyla TUTARLI kalir - bkz.
 * PaymentController#computeAmounts); (C) sol ustte "Finans Hareketlerine Don".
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
  const [payments, setPayments] = useState<Payment[]>([])
  const [checkNotes, setCheckNotes] = useState<CheckNote[]>([])
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [idempotencyKey, setIdempotencyKey] = useState(() => uuid())

  const paymentTypeActive = isFieldActive(fields, 'payment_type')
  const partyTypeActive = isFieldActive(fields, 'party_type')
  const partyIdActive = isFieldActive(fields, 'party_id')
  const partyIdRequired = isFieldRequired(fields, 'party_id')
  const amountActive = isFieldActive(fields, 'tutar')
  const amountRequired = isFieldRequired(fields, 'tutar')
  const amountConstraints = getFieldConstraints(fields, 'tutar')
  const paymentDateActive = isFieldActive(fields, 'payment_date')
  const paymentDateRequired = isFieldRequired(fields, 'payment_date')

  const load = () => {
    apiClient.get<Payment[]>('/api/finance/payments').then((res) => setPayments(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
    apiClient.get<CheckNote[]>('/api/finance/checks').then((res) => setCheckNotes(res.data))
  }, [])

  const parties = partyType === 'CUSTOMER' ? customers : suppliers
  const partyName = (id: number) => [...customers, ...suppliers].find((p) => p.id === id)?.companyName ?? `#${id}`
  const selectedParty = parties.find((p) => String(p.id) === partyId)

  // bkz. bolum A - Cari Auto-Fill: Borc/Alacak Bakiyesi + VKN/TCKN + Kayitli IBAN.
  useEffect(() => {
    if (selectedParty?.iban && !counterpartyIban) setCounterpartyIban(selectedParty.iban)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [partyId])

  const kasaAccounts = accounts.filter((a) => a.accountType === 'KASA')
  const bankaAccounts = accounts.filter((a) => a.accountType === 'BANKA')
  const posAccounts = accounts.filter((a) => a.accountType === 'POS')
  const selectedAccount = accounts.find((a) => String(a.id) === cashBankAccountId)

  // bkz. bolum B "Strict Math Guard" - istemci ONIZLEMESI, backend'in KENDI hesapladigiyla
  // (PaymentController#computeAmounts) BIREBIR ayni formulle turetilir; Net alani BU YUZDEN
  // hicbir zaman inputa BAGLANMAZ, yalnizca bu turetilmis degerler GOSTERILIR.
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

  const resetIdempotencyKey = () => setIdempotencyKey(uuid())

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (partyIdActive && partyIdRequired && !partyId) {
      setError('Cari seciniz')
      return
    }
    if (!cashBankAccountId) {
      setError('Kasa/Banka/POS hesabi seciniz')
      return
    }
    if (paymentMethod === 'KREDI_KARTI' && (!posCalc || posCalc.gross <= 0)) {
      setError('Brut Tutar giriniz')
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
      setPartyId('')
      setAmount('0')
      setGrossAmount('0')
      setBankFeeAmount('')
      setReferenceNo('')
      resetIdempotencyKey()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Kayit olusturulamadi')
    } finally {
      setSaving(false)
    }
  }

  const onCancelPayment = async (id?: number) => {
    if (!id || !window.confirm('Bu odeme iptal edilsin mi? Ters kayit atilacak.')) return
    try {
      await apiClient.post(`/api/finance/payments/${id}/cancel`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Odeme iptal edilemedi')
    }
  }

  const accountName = (id?: number) => accounts.find((a) => a.id === id)?.accountName ?? '-'

  return (
    <div className="form-page">
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/finance/transactions')}>
            <ArrowLeft size={16} /> Finans Hareketlerine Don
          </button>
          <h2 className="form-page-title">Tahsilat / Odeme Girisi</h2>
        </div>
      </div>

      <div className="form-page-body">
        {error && <p className="form-error">{error}</p>}
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            {paymentTypeActive && (
              <label>
                Islem Tipi
                <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'TAHSILAT' | 'ODEME')}>
                  <option value="TAHSILAT">Tahsilat</option>
                  <option value="ODEME">Odeme</option>
                </select>
              </label>
            )}
            <label>
              Odeme Yontemi
              <select
                value={paymentMethod}
                onChange={(e) => {
                  setPaymentMethod(e.target.value)
                  setCashBankAccountId('')
                }}
              >
                <option value="NAKIT">Nakit</option>
                <option value="HAVALE_EFT">Havale / EFT</option>
                <option value="KREDI_KARTI">Kredi Karti / Sanal POS</option>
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
                  <option value="CUSTOMER">Musteri</option>
                  <option value="SUPPLIER">Tedarikci</option>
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
                  <option value="">Seciniz</option>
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

          {/* bkz. bolum A - Cari Auto-Fill bilgi karti. */}
          {selectedParty && (
            <div style={{ background: 'var(--color-surface-alt, #f8fafc)', padding: '0.9rem', borderRadius: 'var(--radius)', margin: '0.75rem 0' }}>
              <div className="form-grid-2">
                <div>
                  <strong>Bakiye:</strong> {money(selectedParty.balance)} {selectedParty.balance != null && selectedParty.balance > 0 ? '(Borclu)' : selectedParty.balance != null && selectedParty.balance < 0 ? '(Alacakli)' : ''}
                </div>
                <div>
                  <strong>VKN/TCKN:</strong> {selectedParty.taxNumber ?? '-'}
                </div>
                <div className="form-col-span-2">
                  <strong>Kayitli IBAN:</strong> {selectedParty.iban ?? '-'}
                </div>
              </div>
            </div>
          )}

          {/* bkz. bolum B - Odeme Yontemi Reaktif Alanlari. */}
          {paymentMethod === 'NAKIT' && (
            <div className="card-field-grid">
              <label>
                Kasa{cashBankAccountId === '' && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seciniz</option>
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
                Bizim Banka Hesabimiz
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seciniz</option>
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
                Karsi Taraf IBAN
                <input value={counterpartyIban} onChange={(e) => setCounterpartyIban(e.target.value)} />
              </label>
              <label>
                Dekont No
                <input value={referenceNo} onChange={(e) => setReferenceNo(e.target.value)} />
              </label>
              <label>
                Banka Masrafi (opsiyonel)
                <input type="number" step="0.01" value={bankFeeAmount} onChange={(e) => setBankFeeAmount(e.target.value)} />
              </label>
              <label>
                Masraf KDV Orani (%)
                <input type="number" step="0.01" value={bankFeeVatRate} onChange={(e) => setBankFeeVatRate(e.target.value)} disabled={!bankFeeAmount} />
              </label>
              {havaleFeeCalc && (
                <div className="form-col-span-2" style={{ fontSize: '0.85rem', color: 'var(--color-text-secondary)' }}>
                  Masraf KDV Tutari: {money(havaleFeeCalc.feeVat)} - Toplam Etki: {money(havaleFeeCalc.fee + havaleFeeCalc.feeVat)}
                </div>
              )}
            </div>
          )}

          {paymentMethod === 'KREDI_KARTI' && (
            <div className="card-field-grid">
              <label>
                POS Cihazi
                <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)} required>
                  <option value="">Seciniz</option>
                  {posAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.accountName} (%{a.commissionRate ?? 0} komisyon)
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Brut Tahsilat Tutari
                <input type="number" step="0.01" value={grossAmount} onChange={(e) => setGrossAmount(e.target.value)} required />
              </label>
              {/* bkz. bolum B "Strict Math Guard" - AS AGIDAKI 3 ALAN KESINLIKLE salt-okunur. */}
              <label>
                Banka Komisyon Tutari
                <input value={money(posCalc?.commission)} disabled title="Otomatik hesaplanir, degistirilemez" />
              </label>
              <label>
                Komisyon KDV Tutari
                <input value={money(posCalc?.commissionVat)} disabled title="Otomatik hesaplanir, degistirilemez" />
              </label>
              <label>
                Net Hesaba Gececek Tutar
                <input value={money(posCalc?.net)} disabled title="Brut - Komisyon - Komisyon KDV; elle girilemez" style={{ fontWeight: 700 }} />
              </label>
            </div>
          )}

          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Kaydediliyor...' : 'Kaydet'}
            </button>
          </div>
        </form>

        <h3 style={{ marginTop: '2rem' }}>Son Tahsilat/Odemeler</h3>
        <div className="table-scroll-x">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tip</th>
                <th>Yontem</th>
                <th>Cari</th>
                <th>Hesap</th>
                <th>Tutar</th>
                <th>Tarih</th>
                <th>Durum</th>
                <th>Fis No</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {payments.map((p) => (
                <tr key={p.id} style={p.status === 'CANCELLED' ? { opacity: 0.5, textDecoration: 'line-through' } : undefined}>
                  <td>{p.paymentType === 'ODEME' ? 'Odeme' : 'Tahsilat'}</td>
                  <td>{p.paymentMethod ?? '-'}</td>
                  <td>{partyName(p.partyId)}</td>
                  <td>{accountName(p.cashBankAccountId)}</td>
                  <td>{money(p.grossAmount ?? p.amount)}</td>
                  <td>{p.paymentDate}</td>
                  <td>
                    <span className={`status-badge ${p.status === 'CANCELLED' ? 'status-cancelled' : 'status-approved'}`}>{p.status === 'CANCELLED' ? 'Iptal' : 'Aktif'}</span>
                  </td>
                  <td>{p.journalEntryNumber ?? '-'}</td>
                  <td>
                    {p.status !== 'CANCELLED' && (
                      <button className="icon-btn" onClick={() => onCancelPayment(p.id)} title="Iptal Et / Ters Kayit">
                        Iptal Et
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {checkNotes.length > 0 && <p className="form-hint">Cek/Senet islemleri icin bkz. Cek/Senet Hareketleri ekrani.</p>}
      </div>
    </div>
  )
}
