import { ArrowLeft } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, Supplier } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'

const uuid = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`)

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
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [idempotencyKey] = useState(() => uuid())

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data.filter((a) => a.accountType !== 'POS')))
  }, [])

  const parties = partyType === 'CUSTOMER' ? customers : suppliers

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!partyId || !dueDate) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Cari ve vade tarihi zorunlu' })
      return
    }
    setSaving(true)
    try {
      await apiClient.post(
        '/api/finance/checks',
        {
          instrumentType,
          direction,
          partyType,
          partyId: Number(partyId),
          instrumentNumber: instrumentNumber || undefined,
          bankName: bankName || undefined,
          dueDate,
          amount: Number(amount),
          cashBankAccountId: cashBankAccountId ? Number(cashBankAccountId) : undefined,
        },
        { headers: { 'Idempotency-Key': idempotencyKey } },
      )
      showNotification({ type: 'success', title: 'Çek/Senet Kaydedildi', message: 'Çek/Senet başarıyla kaydedildi.' })
      navigate('/finance/checks')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Çek/Senet Kaydedilemedi', message: err.response?.data?.message ?? 'Cek/Senet kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="form-page">
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/finance/checks')}>
            <ArrowLeft size={16} /> Cek/Senet Listesine Don
          </button>
          <h2 className="form-page-title">Cek/Senet Kayit</h2>
        </div>
      </div>
      <div className="form-page-body">
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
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
              Kesideci Banka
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
          </div>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Kaydediliyor...' : 'Kaydet'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
