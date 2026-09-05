import { useEffect, useState } from 'react'
import { SlidersHorizontal, Plus, Trash2 } from 'lucide-react'
import { apiClient } from '../../../api/client'
import { PageHeader } from '../../../components/PageHeader'
import { useNotification } from '../../../layout/NotificationContext'
import { DateField } from '../../../components/DateField'

interface ParamVersion {
  id?: number
  paramKey: string
  validFrom: string
  paramValue: string
  note?: string
}

const KNOWN_KEYS = [
  'HR_MIN_WAGE_GROSS', 'HR_SGK_CEILING', 'HR_SGK_EMPLOYEE_RATE', 'HR_UNEMPLOYMENT_EMPLOYEE_RATE',
  'HR_SGK_EMPLOYER_RATE', 'HR_UNEMPLOYMENT_EMPLOYER_RATE', 'HR_STAMP_TAX_RATE', 'HR_INCOME_TAX_BRACKETS',
  'HR_DISABILITY_DEDUCTION_1', 'HR_DISABILITY_DEDUCTION_2', 'HR_DISABILITY_DEDUCTION_3', 'HR_BES_RATE',
  'HR_SEVERANCE_CEILING', 'HR_MEAL_EXEMPT_DAILY', 'HR_TRANSPORT_EXEMPT_DAILY',
  'HR_SGK_INCENTIVE_5510_RATE', 'HR_SGK_INCENTIVE_6111_RATE', 'HR_SGK_INCENTIVE_7103_RATE',
  'HR_SGK_INCENTIVE_DEFAULT_RATE',
]

const empty: ParamVersion = { paramKey: '', validFrom: new Date().toISOString().slice(0, 10), paramValue: '', note: '' }

/** bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-021]) - yıl-bazlı bordro parametre versiyonları:
 * asgari ücret, SGK tavanı, GV dilimleri, yemek/yol istisnası, teşvik oranları geçerlilik
 * tarihine göre yönetilir; geriye dönük bordro doğru versiyonla hesaplanır. */
export function PayrollParametersPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ParamVersion[]>([])
  const [form, setForm] = useState<ParamVersion>(empty)
  const [showForm, setShowForm] = useState(false)

  const load = () => apiClient.get<ParamVersion[]>('/api/hr/setup/payroll-parameters').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const save = async () => {
    if (!form.paramKey.trim() || !form.paramValue.trim() || !form.validFrom) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Anahtar, değer ve geçerlilik tarihi zorunludur.' })
      return
    }
    try {
      await apiClient.post('/api/hr/setup/payroll-parameters', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Parametre versiyonu kaydedildi.' })
      setShowForm(false); setForm(empty); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
    }
  }

  const remove = async (id?: number) => {
    if (!id) return
    try { await apiClient.delete(`/api/hr/setup/payroll-parameters/${id}`); load() }
    catch { showNotification({ type: 'error', title: 'Hata', message: 'Silinemedi' }) }
  }

  const edit = (r: ParamVersion) => { setForm(r); setShowForm(true) }

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'Kurulum', 'Yıl-Bazlı Bordro Parametreleri']}
        title="Yıl-Bazlı Bordro Parametreleri"
        badge={{ icon: SlidersHorizontal, text: 'Geçerlilik tarihine göre versiyonlanır' }}
        actions={<button className="btn btn-primary" onClick={() => { setForm(empty); setShowForm((v) => !v) }}><Plus size={14} /> Yeni Versiyon</button>}
      />
      {showForm && (
        <div className="card">
          <div className="form-grid-2">
            <label>Parametre Anahtarı *
              <input list="hr-param-keys" value={form.paramKey} onChange={(e) => setForm({ ...form, paramKey: e.target.value })} />
              <datalist id="hr-param-keys">{KNOWN_KEYS.map((k) => <option key={k} value={k} />)}</datalist>
            </label>
            <label>Geçerlilik Başlangıcı *
              <DateField value={form.validFrom} onChange={(e) => setForm({ ...form, validFrom: e.target.value })} />
            </label>
            <label>Değer *
              <input value={form.paramValue} onChange={(e) => setForm({ ...form, paramValue: e.target.value })}
                placeholder="ör. 26005.50 veya 158000:15,330000:20,..." />
            </label>
            <label>Not
              <input value={form.note ?? ''} onChange={(e) => setForm({ ...form, note: e.target.value })} />
            </label>
            <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={save}>Kaydet</button></div>
          </div>
        </div>
      )}
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Anahtar</th><th>Geçerlilik</th><th>Değer</th><th>Not</th><th /></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Versiyon yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id} onClick={() => edit(r)} style={{ cursor: 'pointer' }}>
                  <td><code>{r.paramKey}</code></td>
                  <td>{r.validFrom}</td>
                  <td>{r.paramValue}</td>
                  <td style={{ color: 'var(--color-text-muted)' }}>{r.note}</td>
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
