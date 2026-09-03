import { useEffect, useState } from 'react'
import { ReceiptText, Plus, Undo2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { CashBankAccount } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Receipt {
  id: number
  receiptType: 'SMM' | 'MUSTAHSIL'
  receiptNumber: string
  receiptDate: string
  partyName: string
  partyTckn?: string
  description?: string
  grossAmount: number
  withholdingRate: number
  withholdingAmount: number
  vatRate: number
  vatAmount: number
  netPayable: number
  status: 'POSTED' | 'CANCELLED'
}

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-Serbest Meslek Makbuzu + e-Müstahsil Makbuzu.
 * Firma serbest meslek erbabına/çiftçiye ödeme yapar; GVK 94 stopajı kesilir, yevmiye + stopaj
 * otomatik üretilir. Resmi e-Belge (GİB) gönderimi Faz 2.
 */
export function ProfessionalReceiptsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Receipt[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState({
    receiptType: 'SMM' as 'SMM' | 'MUSTAHSIL',
    receiptDate: new Date().toISOString().slice(0, 10),
    partyName: '',
    partyTckn: '',
    description: '',
    grossAmount: '',
    withholdingRate: '',
    vatRate: '20',
    cashBankAccountId: '',
  })

  const load = () => apiClient.get<Receipt[]>('/api/accounting/professional-receipts').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((r) => setAccounts(r.data))
  }, [])

  const save = async () => {
    if (!form.partyName.trim() || !form.grossAmount || !form.cashBankAccountId) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Taraf, brüt tutar ve ödeme hesabı zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/accounting/professional-receipts', {
        receiptType: form.receiptType,
        receiptDate: form.receiptDate,
        partyName: form.partyName.trim(),
        partyTckn: form.partyTckn.trim() || undefined,
        description: form.description.trim() || undefined,
        grossAmount: Number(form.grossAmount),
        withholdingRate: form.withholdingRate ? Number(form.withholdingRate) : undefined,
        vatRate: form.receiptType === 'SMM' ? Number(form.vatRate) : 0,
        cashBankAccountId: Number(form.cashBankAccountId),
      })
      showNotification({ type: 'success', title: 'Makbuz Kesildi', message: 'Makbuz + stopaj yevmiyesi oluşturuldu.' })
      setShowForm(false)
      setForm({ ...form, partyName: '', partyTckn: '', description: '', grossAmount: '', withholdingRate: '' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kesilemedi', message: e.response?.data?.message ?? 'Makbuz oluşturulamadı' })
    }
  }

  const cancel = async (id: number) => {
    if (!window.confirm('Bu makbuz ters kayıtla iptal edilsin mi?')) return
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/cancel`)
      showNotification({ type: 'success', title: 'İptal Edildi', message: 'Ters yevmiye oluşturuldu.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İptal Edilemedi', message: e.response?.data?.message ?? 'İptal edilemedi' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Genel Muhasebe', 'İşlemler', 'e-SMM / e-Müstahsil Makbuzu']}
        title="e-SMM / e-Müstahsil Makbuzu"
        badge={{ icon: ReceiptText, text: 'GVK 94 Stopajı' }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setShowForm((v) => !v)}>
            <Plus size={14} /> Yeni Makbuz
          </button>
        }
      />

      {showForm && (
        <div className="card">
          <div className="form-grid-3">
            <label>
              Tür
              <select value={form.receiptType} onChange={(e) => setForm({ ...form, receiptType: e.target.value as 'SMM' | 'MUSTAHSIL' })}>
                <option value="SMM">e-Serbest Meslek Makbuzu</option>
                <option value="MUSTAHSIL">e-Müstahsil Makbuzu</option>
              </select>
            </label>
            <label>Tarih<input type="date" value={form.receiptDate} onChange={(e) => setForm({ ...form, receiptDate: e.target.value })} /></label>
            <label>Taraf (Ad Soyad / Ünvan) *<input value={form.partyName} onChange={(e) => setForm({ ...form, partyName: e.target.value })} /></label>
            <label>TCKN<input value={form.partyTckn} onChange={(e) => setForm({ ...form, partyTckn: e.target.value })} maxLength={11} /></label>
            <label>Açıklama<input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></label>
            <label>Brüt Tutar *<input type="number" step="0.01" value={form.grossAmount} onChange={(e) => setForm({ ...form, grossAmount: e.target.value })} /></label>
            <label>
              Stopaj Oranı (%)
              <input type="number" step="0.001" placeholder={form.receiptType === 'SMM' ? '20 (varsayılan)' : '2 (varsayılan)'}
                value={form.withholdingRate} onChange={(e) => setForm({ ...form, withholdingRate: e.target.value })} />
            </label>
            {form.receiptType === 'SMM' && (
              <label>KDV Oranı (%)<input type="number" step="0.01" value={form.vatRate} onChange={(e) => setForm({ ...form, vatRate: e.target.value })} /></label>
            )}
            <label>
              Ödeme Hesabı (Kasa/Banka) *
              <select value={form.cashBankAccountId} onChange={(e) => setForm({ ...form, cashBankAccountId: e.target.value })}>
                <option value="">Seçiniz…</option>
                {accounts.map((a) => <option key={a.id} value={a.id}>{a.accountName}</option>)}
              </select>
            </label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}>
              <button type="button" className="btn btn-primary" onClick={save}>Makbuz Kes</button>
            </div>
          </div>
        </div>
      )}

      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tür</th><th>No</th><th>Tarih</th><th>Taraf</th>
                <th style={{ textAlign: 'right' }}>Brüt</th>
                <th style={{ textAlign: 'right' }}>Stopaj</th>
                <th style={{ textAlign: 'right' }}>KDV</th>
                <th style={{ textAlign: 'right' }}>Net Ödenen</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print"></th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Henüz makbuz yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id} className={r.status === 'CANCELLED' ? 'row-danger' : undefined}>
                  <td>{r.receiptType === 'SMM' ? 'e-SMM' : 'e-Müstahsil'}</td>
                  <td>{r.receiptNumber}</td>
                  <td>{r.receiptDate}</td>
                  <td>{r.partyName}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.grossAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.withholdingAmount)} (%{r.withholdingRate})</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.vatAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.netPayable)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${r.status === 'POSTED' ? 'status-approved' : 'status-rejected'}`}>
                      {r.status === 'POSTED' ? 'AKTİF' : 'İPTAL'}
                    </span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {r.status === 'POSTED' && (
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => cancel(r.id)}>
                        <Undo2 size={13} /> İptal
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
