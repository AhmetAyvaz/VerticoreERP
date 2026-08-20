import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Payment, Supplier } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

/** bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris Sayfasi). */
export function PaymentFormPage() {
  const [paymentType, setPaymentType] = useState<'TAHSILAT' | 'ODEME'>('TAHSILAT')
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
    if (!partyId) {
      setError('Cari seciniz')
      return
    }
    try {
      await apiClient.post('/api/finance/payments', {
        paymentType,
        partyType,
        partyId: Number(partyId),
        cashBankAccountId: cashBankAccountId ? Number(cashBankAccountId) : undefined,
        amount: Number(amount),
        paymentDate,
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
        <label>
          Islem Tipi
          <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'TAHSILAT' | 'ODEME')}>
            <option value="TAHSILAT">Tahsilat</option>
            <option value="ODEME">Odeme</option>
          </select>
        </label>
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
        <label>
          Cari
          <select value={partyId} onChange={(e) => setPartyId(e.target.value)} required>
            <option value="">Seciniz</option>
            {parties.map((p) => (
              <option key={p.id} value={p.id}>
                {p.companyName}
              </option>
            ))}
          </select>
        </label>
        <label>
          Kasa/Banka Hesabi
          <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)}>
            <option value="">Seciniz</option>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.accountName}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tutar
          <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} required />
        </label>
        <label>
          Tarih
          <input type="date" value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required />
        </label>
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
