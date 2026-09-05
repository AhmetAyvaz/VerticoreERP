import { useEffect, useState } from 'react'
import { Gavel } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Employee } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Garnishment {
  id?: number
  employeeId: number
  employeeName?: string
  fileNo: string
  executionOffice?: string
  creditor?: string
  type: 'NAFAKA' | 'DIGER'
  totalAmount: number
  monthlyAmount: number
  remainingAmount: number
  priority: number
  status: 'ACTIVE' | 'CLOSED'
  startDate?: string
}

const emptyG: Garnishment = {
  employeeId: 0,
  fileNo: '',
  type: 'DIGER',
  totalAmount: 0,
  monthlyAmount: 0,
  remainingAmount: 0,
  priority: 100,
  status: 'ACTIVE',
}

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - İcra/Nafaka dosyaları. İİK 83: net maaşın
 * 1/4'ünden fazlası haczedilemez; NAFAKA istisna ve önceliklidir. Kesinti bordroda otomatik
 * uygulanır, dosya bakiyeleri tahakkukta düşülür.
 */
export function GarnishmentsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Garnishment[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const [form, setForm] = useState<Garnishment>(emptyG)
  const [editingId, setEditingId] = useState<number | null>(null)

  const load = () => {
    apiClient.get<Garnishment[]>('/api/hr/garnishments').then((r) => setRows(r.data))
  }

  useEffect(() => {
    apiClient.get<Employee[]>('/api/hr/employees').then((r) => setEmployees(r.data))
    load()
  }, [])

  const submit = async () => {
    try {
      const payload = { ...form, remainingAmount: form.remainingAmount || form.totalAmount }
      if (editingId) await apiClient.put(`/api/hr/garnishments/${editingId}`, payload)
      else await apiClient.post('/api/hr/garnishments', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${form.fileNo} icra dosyası kaydedildi.` })
      setForm(emptyG)
      setEditingId(null)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Dosya kaydedilemedi' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'İcra / Nafaka Dosyaları']}
        title="İcra / Nafaka Dosyalari"
        badge={{ icon: Gavel, text: 'İİK 83' }}
      />
      <div className="card">
        <p style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>
          Net maaşın 1/4'ünden fazlası haczedilemez (İİK 83). NAFAKA dosyaları bu sınırdan istisnadır ve önceliklidir.
          Kesinti bordroda otomatik hesaplanır; dosya bakiyesi tahakkukta düşülür, biten dosya kapanır.
        </p>
        <h4>{editingId ? 'Dosya Düzenle' : 'Yeni Dosya'}</h4>
        <div className="form-grid-2">
          <label>
            Personel
            <select value={form.employeeId} onChange={(e) => setForm({ ...form, employeeId: Number(e.target.value) })}>
              <option value={0}>Seçin</option>
              {employees.map((emp) => (
                <option key={emp.id} value={emp.id}>{emp.fullName}</option>
              ))}
            </select>
          </label>
          <label>Dosya No<input value={form.fileNo} onChange={(e) => setForm({ ...form, fileNo: e.target.value })} /></label>
          <label>İcra Dairesi<input value={form.executionOffice ?? ''} onChange={(e) => setForm({ ...form, executionOffice: e.target.value })} /></label>
          <label>Alacaklı<input value={form.creditor ?? ''} onChange={(e) => setForm({ ...form, creditor: e.target.value })} /></label>
          <label>
            Tür
            <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value as Garnishment['type'] })}>
              <option value="DIGER">Diğer (1/4 sınırlı)</option>
              <option value="NAFAKA">Nafaka (sınırsız, öncelikli)</option>
            </select>
          </label>
          <label>Toplam Tutar<input type="number" step="0.01" value={form.totalAmount} onChange={(e) => setForm({ ...form, totalAmount: Number(e.target.value) })} /></label>
          <label>Aylık Kesinti<input type="number" step="0.01" value={form.monthlyAmount} onChange={(e) => setForm({ ...form, monthlyAmount: Number(e.target.value) })} /></label>
          <label>Öncelik (küçük = önce)<input type="number" value={form.priority} onChange={(e) => setForm({ ...form, priority: Number(e.target.value) })} /></label>
          {editingId && (
            <label>Kalan Tutar<input type="number" step="0.01" value={form.remainingAmount} onChange={(e) => setForm({ ...form, remainingAmount: Number(e.target.value) })} /></label>
          )}
        </div>
        <div style={{ marginTop: 'var(--space-3)' }}>
          <button type="button" className="btn btn-primary" onClick={submit} disabled={!form.employeeId || !form.fileNo}>
            {editingId ? 'Güncelle' : 'Ekle'}
          </button>
          {editingId && <button type="button" className="btn btn-secondary" style={{ marginLeft: '0.5rem' }} onClick={() => { setForm(emptyG); setEditingId(null) }}>İptal</button>}
        </div>

        <h4 style={{ marginTop: 'var(--space-5)' }}>Dosyalar</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Personel</th><th>Dosya No</th><th>Tür</th><th>Alacaklı</th>
                <th style={{ textAlign: 'right' }}>Aylık</th><th style={{ textAlign: 'right' }}>Kalan</th>
                <th style={{ textAlign: 'center' }}>Öncelik</th><th style={{ textAlign: 'center' }}>Durum</th><th className="no-print"></th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && (
                <tr><td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıtlı icra dosyası yok.</td></tr>
              )}
              {rows.map((g) => (
                <tr key={g.id}>
                  <td>{g.employeeName}</td>
                  <td>{g.fileNo}</td>
                  <td>{g.type === 'NAFAKA' ? 'Nafaka' : 'Diğer'}</td>
                  <td>{g.creditor ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(g.monthlyAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(g.remainingAmount)}</td>
                  <td style={{ textAlign: 'center' }}>{g.priority}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${g.status === 'ACTIVE' ? 'status-approved' : 'status-pending'}`}>{g.status === 'ACTIVE' ? 'AKTİF' : 'KAPANDI'}</span>
                  </td>
                  <td className="no-print">
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => { setForm({ ...g }); setEditingId(g.id ?? null) }}>Düzenle</button>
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
