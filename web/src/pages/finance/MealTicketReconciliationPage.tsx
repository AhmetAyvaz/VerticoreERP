import { useEffect, useState } from 'react'
import { CreditCard, Zap, Undo2, Plus } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface Provider {
  id: number
  name: string
  code?: string
  commissionRate: number
  commissionVatRate: number
  receivableAccount: string
  settlementBankAccountId?: number
  settlementDay?: number
  isActive: boolean
}

interface Preview {
  providerId: number
  providerName: string
  paymentCount: number
  grossAmount: number
  commissionAmount: number
  commissionVat: number
  netAmount: number
}

interface Settlement {
  id: number
  providerId: number
  periodFrom: string
  periodTo: string
  grossAmount: number
  commissionAmount: number
  commissionVat: number
  netAmount: number
  status: 'POSTED' | 'REVERSED'
}

const firstOfMonth = () => {
  const d = new Date()
  return new Date(d.getFullYear(), d.getMonth(), 1).toISOString().slice(0, 10)
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) - Yemek Çeki Firması Mutabakat.
 * POS'ta YEMEK_CEKI ile tahsil edilenler firmadan alacaktır (108.02); firma komisyon + KDV keser,
 * net hakedişi bankaya öder. Mutabakat fişi: Banka + 653.02 + 191 BORÇ / 108.02 ALACAK.
 */
export function MealTicketReconciliationPage() {
  const { showNotification } = useNotification()
  const [providers, setProviders] = useState<Provider[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [settlements, setSettlements] = useState<Settlement[]>([])

  const [providerId, setProviderId] = useState<number | ''>('')
  const [from, setFrom] = useState(firstOfMonth())
  const [to, setTo] = useState(new Date().toISOString().slice(0, 10))
  const [bankAccountId, setBankAccountId] = useState<number | ''>('')
  const [preview, setPreview] = useState<Preview | null>(null)
  const [busy, setBusy] = useState(false)

  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState({ name: '', code: '', commissionRate: '', commissionVatRate: '20', settlementDay: '' })

  const load = () => {
    apiClient.get<Provider[]>('/api/finance/meal-tickets/providers').then((r) => setProviders(r.data))
    apiClient.get<Settlement[]>('/api/finance/meal-tickets/settlements').then((r) => setSettlements(r.data))
  }

  useEffect(() => {
    load()
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data))
  }, [])

  const saveProvider = async () => {
    if (!form.name.trim()) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Firma adı zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/finance/meal-tickets/providers', {
        name: form.name.trim(),
        code: form.code.trim() || undefined,
        commissionRate: Number(form.commissionRate) || 0,
        commissionVatRate: Number(form.commissionVatRate) || 20,
        settlementDay: form.settlementDay ? Number(form.settlementDay) : undefined,
      })
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Yemek çeki firması eklendi.' })
      setShowForm(false)
      setForm({ name: '', code: '', commissionRate: '', commissionVatRate: '20', settlementDay: '' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Firma kaydedilemedi' })
    }
  }

  const runPreview = () => {
    if (!providerId) return
    setBusy(true)
    apiClient
      .get<Preview>('/api/finance/meal-tickets/preview', { params: { providerId, from, to } })
      .then((r) => setPreview(r.data))
      .catch((err) => {
        const e = err as { response?: { data?: { message?: string } } }
        showNotification({ type: 'error', title: 'Önizleme Başarısız', message: e.response?.data?.message ?? 'Mutabakat önizlemesi alınamadı' })
      })
      .finally(() => setBusy(false))
  }

  const settle = async () => {
    if (!providerId || !bankAccountId) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Firma ve hakediş bankası seçilmelidir.' })
      return
    }
    if (!window.confirm(`${from} - ${to} dönemi için mutabakat fişi kesilsin mi?`)) return
    setBusy(true)
    try {
      const r = await apiClient.post<Settlement>('/api/finance/meal-tickets/settle', { providerId, from, to, bankAccountId })
      showNotification({
        type: 'success',
        title: 'Mutabakat Fişi Kesildi',
        message: `Brüt ${formatMoney(r.data.grossAmount)} → Net hakediş ${formatMoney(r.data.netAmount)} TL`,
      })
      setPreview(null)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarılamadı', message: e.response?.data?.message ?? 'Mutabakat fişi kesilemedi' })
    } finally {
      setBusy(false)
    }
  }

  const reverse = async (id: number) => {
    if (!window.confirm('Bu mutabakat ters kayıtla geri alınsın mı? Bileşenler yeniden mutabakata açılır.')) return
    try {
      await apiClient.post(`/api/finance/meal-tickets/settlements/${id}/reverse`)
      showNotification({ type: 'success', title: 'Geri Alındı', message: 'Ters mutabakat fişi oluşturuldu.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Geri Alınamadı', message: e.response?.data?.message ?? 'Geri alınamadı' })
    }
  }

  const providerName = (id: number) => providers.find((p) => p.id === id)?.name ?? `#${id}`

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans', 'Yemek Çeki Mutabakat']}
        title="Yemek Çeki Firması Mutabakat / Hakediş"
        badge={{ icon: CreditCard, text: '108.02 · 653.02 · 191' }}
      />

      <div className="card">
        <div className="report-toolbar" style={{ justifyContent: 'space-between' }}>
          <h4 style={{ margin: 0 }}>Yemek Çeki Firmaları</h4>
          <button type="button" className="btn btn-secondary" onClick={() => setShowForm((v) => !v)}>
            <Plus size={14} /> Firma Ekle
          </button>
        </div>

        {showForm && (
          <div className="form-grid-3" style={{ marginBottom: 'var(--space-4)' }}>
            <label>
              Firma Adı *
              <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Sodexo / Edenred / Multinet" />
            </label>
            <label>
              Kod
              <input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} />
            </label>
            <label>
              Komisyon Oranı (%)
              <input type="number" step="0.001" value={form.commissionRate} onChange={(e) => setForm({ ...form, commissionRate: e.target.value })} />
            </label>
            <label>
              Komisyon KDV (%)
              <input type="number" step="0.01" value={form.commissionVatRate} onChange={(e) => setForm({ ...form, commissionVatRate: e.target.value })} />
            </label>
            <label>
              Hakediş Günü
              <input type="number" value={form.settlementDay} onChange={(e) => setForm({ ...form, settlementDay: e.target.value })} />
            </label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}>
              <button type="button" className="btn btn-primary" onClick={saveProvider}>
                Kaydet
              </button>
            </div>
          </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Firma</th>
                <th>Kod</th>
                <th style={{ textAlign: 'right' }}>Komisyon %</th>
                <th style={{ textAlign: 'right' }}>Komisyon KDV %</th>
                <th>Alacak Hesabı</th>
              </tr>
            </thead>
            <tbody>
              {providers.length === 0 && (
                <tr>
                  <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henüz yemek çeki firması tanımlanmadı.
                  </td>
                </tr>
              )}
              {providers.map((p) => (
                <tr key={p.id}>
                  <td>{p.name}</td>
                  <td>{p.code}</td>
                  <td style={{ textAlign: 'right' }}>{p.commissionRate}</td>
                  <td style={{ textAlign: 'right' }}>{p.commissionVatRate}</td>
                  <td>{p.receivableAccount}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <h4 style={{ marginTop: 0 }}>Dönem Mutabakatı</h4>
        <div className="report-toolbar">
          <label>
            Firma
            <select value={providerId} onChange={(e) => setProviderId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz…</option>
              {providers.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Başlangıç
            <DateField value={from} onChange={(e) => setFrom(e.target.value)} />
          </label>
          <label>
            Bitiş
            <DateField value={to} onChange={(e) => setTo(e.target.value)} />
          </label>
          <button type="button" className="btn btn-primary" onClick={runPreview} disabled={busy || !providerId}>
            {busy ? 'Hesaplanıyor…' : 'Tahsilatları Getir'}
          </button>
        </div>

        {preview && (
          <>
            <div className="kpi-grid">
              <div className="kpi-card">
                <div className="kpi-card-label">Brüt Tahsilat ({preview.paymentCount} bileşen)</div>
                <div className="kpi-card-value">{formatMoney(preview.grossAmount)} TL</div>
              </div>
              <div className="kpi-card kpi-card-warning">
                <div className="kpi-card-label">Komisyon + KDV</div>
                <div className="kpi-card-value">{formatMoney(preview.commissionAmount + preview.commissionVat)} TL</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-card-label">Net Hakediş</div>
                <div className="kpi-card-value">{formatMoney(preview.netAmount)} TL</div>
              </div>
            </div>
            <div className="report-toolbar">
              <label>
                Hakediş Bankası
                <select value={bankAccountId} onChange={(e) => setBankAccountId(e.target.value ? Number(e.target.value) : '')}>
                  <option value="">Seçiniz…</option>
                  {accounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.accountName}
                    </option>
                  ))}
                </select>
              </label>
              <button type="button" className="btn btn-primary" onClick={settle} disabled={busy || preview.grossAmount <= 0}>
                <Zap size={14} /> Mutabakat Fişi Kes
              </button>
            </div>
          </>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Geçmiş Mutabakatlar</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Firma</th>
                <th>Dönem</th>
                <th style={{ textAlign: 'right' }}>Brüt</th>
                <th style={{ textAlign: 'right' }}>Komisyon</th>
                <th style={{ textAlign: 'right' }}>KDV</th>
                <th style={{ textAlign: 'right' }}>Net</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  İşlem
                </th>
              </tr>
            </thead>
            <tbody>
              {settlements.length === 0 && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henüz mutabakat yapılmadı.
                  </td>
                </tr>
              )}
              {settlements.map((s) => (
                <tr key={s.id}>
                  <td>{providerName(s.providerId)}</td>
                  <td>
                    {s.periodFrom} – {s.periodTo}
                  </td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.grossAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.commissionAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.commissionVat)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.netAmount)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${s.status === 'POSTED' ? 'status-approved' : 'status-rejected'}`}>
                      {s.status === 'POSTED' ? 'AKTARILDI' : 'GERİ ALINDI'}
                    </span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {s.status === 'POSTED' && (
                      <button type="button" className="btn btn-secondary" onClick={() => reverse(s.id)}>
                        <Undo2 size={14} /> Geri Al
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
