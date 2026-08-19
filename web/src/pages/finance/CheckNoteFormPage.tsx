import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Supplier } from '../../api/types'

/** bkz. serp-spec.md SS4.5 (Cek/Senet Kayit). */
export function CheckNoteFormPage() {
  const navigate = useNavigate()
  const [instrumentType, setInstrumentType] = useState<'CEK' | 'SENET'>('CEK')
  const [direction, setDirection] = useState<'ALINAN' | 'VERILEN'>('ALINAN')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>('CUSTOMER')
  const [partyId, setPartyId] = useState('')
  const [instrumentNumber, setInstrumentNumber] = useState('')
  const [bankName, setBankName] = useState('')
  const [dueDate, setDueDate] = useState('')
  const [amount, setAmount] = useState('0')
  const [cashBankAccountId, setCashBankAccountId] = useState('')
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }, [])

  const parties = partyType === 'CUSTOMER' ? customers : suppliers

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!partyId || !dueDate) {
      setError('Cari ve vade tarihi zorunlu')
      return
    }
    try {
      await apiClient.post('/api/finance/checks', {
        instrumentType,
        direction,
        partyType,
        partyId: Number(partyId),
        instrumentNumber: instrumentNumber || undefined,
        bankName: bankName || undefined,
        dueDate,
        amount: Number(amount),
        cashBankAccountId: cashBankAccountId ? Number(cashBankAccountId) : undefined,
      })
      navigate('/finance/checks')
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Cek/Senet kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Cek/Senet Kayit</h2>
      {error && <p className="form-error">{error}</p>}
      <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column', maxWidth: 420 }}>
        <label>
          Enstruman Tipi
          <select value={instrumentType} onChange={(e) => setInstrumentType(e.target.value as 'CEK' | 'SENET')}>
            <option value="CEK">Cek</option>
            <option value="SENET">Senet</option>
          </select>
        </label>
        <label>
          Yon
          <select value={direction} onChange={(e) => setDirection(e.target.value as 'ALINAN' | 'VERILEN')}>
            <option value="ALINAN">Alinan</option>
            <option value="VERILEN">Verilen</option>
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
          Enstruman No
          <input value={instrumentNumber} onChange={(e) => setInstrumentNumber(e.target.value)} />
        </label>
        <label>
          Banka
          <input value={bankName} onChange={(e) => setBankName(e.target.value)} />
        </label>
        <label>
          Vade Tarihi
          <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} required />
        </label>
        <label>
          Tutar
          <input type="number" value={amount} onChange={(e) => setAmount(e.target.value)} required />
        </label>
        <label>
          Kasa/Banka Hesabi (opsiyonel)
          <select value={cashBankAccountId} onChange={(e) => setCashBankAccountId(e.target.value)}>
            <option value="">Seciniz</option>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.accountName}
              </option>
            ))}
          </select>
        </label>
        <button type="submit">Kaydet</button>
      </form>
    </div>
  )
}
