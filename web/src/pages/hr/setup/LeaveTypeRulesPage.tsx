import { useEffect, useState } from 'react'
import { CalendarCheck, Plus, Trash2 } from 'lucide-react'
import { apiClient } from '../../../api/client'
import { PageHeader } from '../../../components/PageHeader'
import { useNotification } from '../../../layout/NotificationContext'

interface Rule {
  id?: number
  leaveType: string
  label: string
  statutoryDays?: number | null
  isPaid: boolean
  affectsAnnualBalance: boolean
  deductsSgkDay: boolean
  maxDaysPerYear?: number | null
  genderRestriction?: string | null
  note?: string
  isActive: boolean
}

const empty: Rule = {
  leaveType: '', label: '', statutoryDays: null, isPaid: true, affectsAnnualBalance: false,
  deductsSgkDay: false, maxDaysPerYear: null, genderRestriction: null, note: '', isActive: true,
}

/** bkz. PROGRESS madde 135 BÖLÜM D ([TC-PUANTAJ-006/007]) - yasal izin türü kuralları:
 * evlilik 3 gün, ölüm 3 gün, babalık 5 gün, süt izni, refakat vb. yasal gün üst sınırı +
 * cinsiyet kısıtı + yıllık izin bakiyesinden düşüp düşmeyeceği. */
export function LeaveTypeRulesPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Rule[]>([])
  const [form, setForm] = useState<Rule>(empty)
  const [showForm, setShowForm] = useState(false)

  const load = () => apiClient.get<Rule[]>('/api/hr/setup/leave-type-rules').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const save = async () => {
    if (!form.leaveType.trim()) {
      showNotification({ type: 'error', title: 'Eksik', message: 'İzin türü kodu zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/hr/setup/leave-type-rules', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'İzin türü kuralı kaydedildi.' })
      setShowForm(false); setForm(empty); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  const remove = async (id?: number) => {
    if (!id) return
    try { await apiClient.delete(`/api/hr/setup/leave-type-rules/${id}`); load() }
    catch { showNotification({ type: 'error', title: 'Hata', message: 'Silinemedi' }) }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'Kurulum', 'İzin Hak Ediş Kuralları']}
        title="İzin Türü Kuralları (Yasal Gün / Hak Ediş)"
        badge={{ icon: CalendarCheck, text: '4857 Ek 2 · yasal izinler' }}
        actions={<button className="btn btn-primary" onClick={() => { setForm(empty); setShowForm((v) => !v) }}><Plus size={14} /> Yeni Kural</button>}
      />
      {showForm && (
        <div className="card">
          <div className="form-grid-3">
            <label>İzin Türü Kodu *<input value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value.toUpperCase() })} placeholder="EVLILIK / OLUM / DOGUM ..." /></label>
            <label>Etiket<input value={form.label} onChange={(e) => setForm({ ...form, label: e.target.value })} /></label>
            <label>Yasal Gün Üst Sınırı<input type="number" step="0.5" value={form.statutoryDays ?? ''} onChange={(e) => setForm({ ...form, statutoryDays: e.target.value === '' ? null : Number(e.target.value) })} /></label>
            <label>Yıllık Kullanım Tavanı<input type="number" step="0.5" value={form.maxDaysPerYear ?? ''} onChange={(e) => setForm({ ...form, maxDaysPerYear: e.target.value === '' ? null : Number(e.target.value) })} /></label>
            <label>Cinsiyet Kısıtı
              <select value={form.genderRestriction ?? ''} onChange={(e) => setForm({ ...form, genderRestriction: e.target.value || null })}>
                <option value="">Yok</option><option value="E">Erkek</option><option value="K">Kadın</option>
              </select>
            </label>
            <label>Ücretli mi?
              <select value={form.isPaid ? '1' : '0'} onChange={(e) => setForm({ ...form, isPaid: e.target.value === '1' })}><option value="1">Evet</option><option value="0">Hayır</option></select>
            </label>
            <label>Yıllık Bakiyeden Düşer mi?
              <select value={form.affectsAnnualBalance ? '1' : '0'} onChange={(e) => setForm({ ...form, affectsAnnualBalance: e.target.value === '1' })}><option value="0">Hayır</option><option value="1">Evet</option></select>
            </label>
            <label>SGK Eksik Gün Doğurur mu?
              <select value={form.deductsSgkDay ? '1' : '0'} onChange={(e) => setForm({ ...form, deductsSgkDay: e.target.value === '1' })}><option value="0">Hayır</option><option value="1">Evet</option></select>
            </label>
            <label>Not<input value={form.note ?? ''} onChange={(e) => setForm({ ...form, note: e.target.value })} /></label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={save}>Kaydet</button></div>
          </div>
        </div>
      )}
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Kod</th><th>Etiket</th><th style={{ textAlign: 'right' }}>Yasal Gün</th><th style={{ textAlign: 'right' }}>Yıllık Tavan</th><th>Cinsiyet</th><th>Ücretli</th><th>Bakiyeden</th><th>SGK Eksik</th><th /></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kural yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id} onClick={() => { setForm(r); setShowForm(true) }} style={{ cursor: 'pointer' }}>
                  <td><code>{r.leaveType}</code></td><td>{r.label}</td>
                  <td style={{ textAlign: 'right' }}>{r.statutoryDays ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{r.maxDaysPerYear ?? '-'}</td>
                  <td>{r.genderRestriction ?? '-'}</td>
                  <td>{r.isPaid ? 'Evet' : 'Hayır'}</td>
                  <td>{r.affectsAnnualBalance ? 'Evet' : 'Hayır'}</td>
                  <td>{r.deductsSgkDay ? 'Evet' : 'Hayır'}</td>
                  <td><button className="btn btn-ghost btn-sm" onClick={(e) => { e.stopPropagation(); remove(r.id) }}><Trash2 size={14} /></button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
