import { useEffect, useState } from 'react'
import { CheckCheck, Plus, Check, X } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Rule {
  id?: number
  docType: string
  minAmount: number
  maxAmount?: number
  stepOrder: number
  requiredRole?: string
  isActive: boolean
}
interface Step {
  id: number
  docType: string
  docId: number
  stepOrder: number
  requiredRole?: string
  status: string
}

const DOC_TYPES = ['SALES_ORDER', 'PURCHASE_ORDER', 'PURCHASE_REQUISITION']
const ROLES = ['SATIS_TEMSILCISI', 'SATIS_MUDURU', 'GENEL_MUDUR', 'SATINALMA_SORUMLUSU', 'MUHASEBECI', 'YONETICI']

/** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - Çok kademeli onay: kural tanımı + Onayımdaki Belgeler. */
export function ApprovalWorkflowPage() {
  const { showNotification } = useNotification()
  const [tab, setTab] = useState<'PENDING' | 'RULES'>('PENDING')
  const [rules, setRules] = useState<Rule[]>([])
  const [pending, setPending] = useState<Step[]>([])
  const [form, setForm] = useState<Rule>({ docType: 'SALES_ORDER', minAmount: 0, stepOrder: 1, isActive: true })
  const [showForm, setShowForm] = useState(false)

  const load = () => {
    apiClient.get<Rule[]>('/api/approvals/rules').then((r) => setRules(r.data))
    apiClient.get<Step[]>('/api/approvals/pending').then((r) => setPending(r.data))
  }
  useEffect(() => { load() }, [])

  const saveRule = async () => {
    try {
      await apiClient.post('/api/approvals/rules', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Onay kuralı kaydedildi.' })
      setShowForm(false); load()
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'Kural kaydedilemedi' })
    }
  }

  const act = async (id: number, approve: boolean) => {
    try {
      const r = await apiClient.post(`/api/approvals/steps/${id}/act`, { approve, note: approve ? 'Onaylandı' : 'Reddedildi' })
      showNotification({ type: 'success', title: approve ? 'Onaylandı' : 'Reddedildi', message: r.data.docFullyApproved ? 'Belge tüm kademelerce onaylandı.' : 'Sonraki kademe onayı bekleniyor.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'İşlem başarısız' })
    }
  }

  return (
    <div>
      <PageHeader breadcrumb={['Satış', 'Onay Akışı']} title="Çok Kademeli Onay Akışı" badge={{ icon: CheckCheck, text: 'Tutar Bazlı Onay' }} />
      <div className="card">
        <div className="report-toolbar">
          <button className={`btn ${tab === 'PENDING' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('PENDING')}>Onayımdaki Belgeler ({pending.length})</button>
          <button className={`btn ${tab === 'RULES' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab('RULES')}>Onay Kuralları</button>
          {tab === 'RULES' && <button className="btn btn-primary" onClick={() => setShowForm((v) => !v)}><Plus size={14} /> Kural</button>}
        </div>

        {tab === 'RULES' && showForm && (
          <div className="form-grid-3">
            <label>Belge Türü<select value={form.docType} onChange={(e) => setForm({ ...form, docType: e.target.value })}>{DOC_TYPES.map((t) => <option key={t}>{t}</option>)}</select></label>
            <label>Adım Sırası<input type="number" value={form.stepOrder} onChange={(e) => setForm({ ...form, stepOrder: Number(e.target.value) })} /></label>
            <label>Gerekli Rol<select value={form.requiredRole ?? ''} onChange={(e) => setForm({ ...form, requiredRole: e.target.value || undefined })}><option value="">—</option>{ROLES.map((r) => <option key={r}>{r}</option>)}</select></label>
            <label>Min Tutar<input type="number" value={form.minAmount} onChange={(e) => setForm({ ...form, minAmount: Number(e.target.value) })} /></label>
            <label>Max Tutar (boş = sınırsız)<input type="number" value={form.maxAmount ?? ''} onChange={(e) => setForm({ ...form, maxAmount: e.target.value ? Number(e.target.value) : undefined })} /></label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={saveRule}>Kaydet</button></div>
          </div>
        )}

        {tab === 'RULES' && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Belge</th><th style={{ textAlign: 'right' }}>Adım</th><th>Rol</th><th style={{ textAlign: 'right' }}>Min</th><th style={{ textAlign: 'right' }}>Max</th></tr></thead>
              <tbody>
                {rules.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kural yok — hiç kademe zorlanmaz.</td></tr>}
                {rules.map((r) => (
                  <tr key={r.id}><td>{r.docType}</td><td style={{ textAlign: 'right' }}>{r.stepOrder}</td><td>{r.requiredRole ?? '-'}</td><td style={{ textAlign: 'right' }}>{formatMoney(r.minAmount)}</td><td style={{ textAlign: 'right' }}>{r.maxAmount != null ? formatMoney(r.maxAmount) : '∞'}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {tab === 'PENDING' && (
          <div className="report-table-scroll">
            <table className="items-table">
              <thead><tr><th>Belge</th><th style={{ textAlign: 'right' }}>Belge No</th><th style={{ textAlign: 'right' }}>Kademe</th><th>Rol</th><th className="no-print"></th></tr></thead>
              <tbody>
                {pending.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Onayınızı bekleyen belge yok.</td></tr>}
                {pending.map((s) => (
                  <tr key={s.id}>
                    <td>{s.docType}</td><td style={{ textAlign: 'right' }}>#{s.docId}</td><td style={{ textAlign: 'right' }}>{s.stepOrder}</td><td>{s.requiredRole ?? '-'}</td>
                    <td className="no-print" style={{ textAlign: 'center' }}>
                      <button className="btn btn-primary btn-sm" onClick={() => act(s.id, true)}><Check size={13} /> Onayla</button>{' '}
                      <button className="btn btn-danger btn-sm" onClick={() => act(s.id, false)}><X size={13} /> Reddet</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )
}
