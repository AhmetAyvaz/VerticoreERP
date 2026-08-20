import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Payment, Supplier } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'finance.transactions.form'

const PAYMENT_METHOD_LABELS: Record<string, string> = {
  NAKIT: 'Nakit',
  KREDI_KARTI: 'Kredi Karti',
  HAVALE_EFT: 'Havale/EFT',
  CEK_SENET: 'Cek/Senet',
}

/** bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris Sayfasi), SS0.1/SS1/SS4/SS13. */
export function PaymentFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [paymentType, setPaymentType] = useState<'TAHSILAT' | 'ODEME'>('TAHSILAT')
  const [paymentMethod, setPaymentMethod] = useState('')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>('CUSTOMER')
  const [partyId, setPartyId] = useState('')
  const [cashBankAccountId, setCashBankAccountId] = useState('')
  const [amount, setAmount] = useState('0')
  const [paymentDate, setPaymentDate] = useState(() => todayLocalDate())
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [payments, setPayments] = useState<Payment[]>([])
  const [error, setError] = useState<string | null>(null)

  const paymentTypeActive = isFieldActive(fields, 'payment_type')
  const paymentMethodActive = isFieldActive(fields, 'payment_method')
  const paymentMethodConstraints = getFieldConstraints(fields, 'payment_method')
  const partyTypeActive = isFieldActive(fields, 'party_type')
  const partyIdActive = isFieldActive(fields, 'party_id')
  const partyIdRequired = isFieldRequired(fields, 'party_id')
  const cashBankAccountIdActive = isFieldActive(fields, 'cash_bank_account_id')
  const cashBankAccountIdRequired = isFieldRequired(fields, 'cash_bank_account_id')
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
  }, [])

  const parties = partyType === 'CUSTOMER' ? customers : suppliers
  const partyName = (id: number) => [...customers, ...suppliers].find((p) => p.id === id)?.companyName ?? `#${id}`
  const accountName = (id?: number) => accounts.find((a) => a.id === id)?.accountName ?? '-'

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (partyIdActive && partyIdRequired && !partyId) {
      setError('Cari seciniz')
      return
    }
    if (amountActive && amountConstraints.max != null && Number(amount) > amountConstraints.max) {
      setError(`Tutar en fazla ${amountConstraints.max} olabilir`)
      return
    }
    try {
      await apiClient.post('/api/finance/payments', {
        paymentType: paymentTypeActive ? paymentType : undefined,
        paymentMethod: paymentMethodActive ? paymentMethod || undefined : undefined,
        partyType: partyTypeActive ? partyType : undefined,
        partyId: partyIdActive && partyId ? Number(partyId) : undefined,
        cashBankAccountId: cashBankAccountIdActive && cashBankAccountId ? Number(cashBankAccountId) : undefined,
        amount: amountActive ? Number(amount) : undefined,
        paymentDate: paymentDateActive ? paymentDate : undefined,
      })
      setPartyId('')
      setAmount('0')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Kayit olusturulamadi')
    }
  }

  return (
    <div>
      <h2>Tahsilat / Odeme Girisi</h2>
      {error && <p className="form-error">{error}</p>}
      <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column', maxWidth: 420 }}>
        {paymentTypeActive && (
          <label>
            Islem Tipi
            <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'TAHSILAT' | 'ODEME')}>
              <option value="TAHSILAT">Tahsilat</option>
              <option value="ODEME">Odeme</option>
            </select>
          </label>
        )}
        {paymentMethodActive && (
          <label>
            Odeme Yontemi
            <select value={paymentMethod} onChange={(e) => setPaymentMethod(e.target.value)}>
              <option value="">Seciniz</option>
              {(paymentMethodConstraints.dropdownOptions ?? ['NAKIT', 'KREDI_KARTI', 'HAVALE_EFT', 'CEK_SENET']).map((opt) => (
                <option key={opt} value={opt}>
                  {PAYMENT_METHOD_LABELS[opt] ?? opt}
                </option>
              ))}
            </select>
          </label>
        )}
        {partyTypeActive && (
          <label>
            Cari Tipi
            <select
              value={partyType}
              onChange={(e) => {
                setPartyType(e.target.value as 'CUSTOMER' | 'SUPPLIER')
                setPartyId('')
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
            <select value={partyId} onChange={(e) => setPartyId(e.target.value)} required={partyIdRequired}>
              <option value="">Seciniz</option>
              {parties.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.companyName}
                </option>
              ))}
            </select>
          </label>
        )}
        {cashBankAccountIdActive && (
          <label>
            Kasa/Banka Hesabi{cashBankAccountIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
            <select
              value={cashBankAccountId}
              onChange={(e) => setCashBankAccountId(e.target.value)}
              required={cashBankAccountIdRequired}
            >
              <option value="">Seciniz</option>
              {accounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.accountName}
                </option>
              ))}
            </select>
          </label>
        )}
        {amountActive && (
          <label>
            Tutar{amountRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
            <input
              type="number"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              min={amountConstraints.min}
              max={amountConstraints.max}
              required={amountRequired}
            />
          </label>
        )}
        {paymentDateActive && (
          <label>
            Tarih{paymentDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
            <input type="date" value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required={paymentDateRequired} />
          </label>
        )}
        <button type="submit">Kaydet</button>
      </form>

      <h3>Son Tahsilat/Odemeler</h3>
      <table>
        <thead>
          <tr>
            <th>Tip</th>
            <th>Cari</th>
            <th>Hesap</th>
            <th>Tutar</th>
            <th>Tarih</th>
          </tr>
        </thead>
        <tbody>
          {payments.map((p) => (
            <tr key={p.id}>
              <td>{p.paymentType === 'ODEME' ? 'Odeme' : 'Tahsilat'}</td>
              <td>{partyName(p.partyId)}</td>
              <td>{accountName(p.cashBankAccountId)}</td>
              <td>{p.amount}</td>
              <td>{p.paymentDate}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
