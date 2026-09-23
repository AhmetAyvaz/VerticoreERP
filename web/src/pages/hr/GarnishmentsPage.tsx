import { useEffect, useState, type FormEvent } from 'react'
import { Gavel } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Employee } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { IfPageAction } from '../../components/PermissionGuard'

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
 *
 * bkz. UI Standardizasyon turu - eskiden sayfa içinde daima açık bir "Yeni Dosya" inline form +
 * plain `<table>` kullanıyordu; `AccountMappingRuleListPage.tsx` ile AYNI "+ Ekle" → Modal +
 * DataTable desenine geçirildi (backend değişmedi, aynı create/update uçları kullanılır).
 */
export function GarnishmentsPage() {
  const [rows, setRows] = useState<Garnishment[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const [editing, setEditing] = useState<Garnishment | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Garnishment[]>('/api/hr/garnishments').then((r) => setRows(r.data))
  }

  useEffect(() => {
    apiClient.get<Employee[]>('/api/hr/employees').then((r) => setEmployees(r.data))
    load()
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (g: Garnishment) => {
    setEditing(g)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const columns: ColumnDef<Garnishment>[] = [
    { key: 'employeeName', header: 'Personel', accessor: (g) => g.employeeName ?? '-', filterType: 'text' },
    { key: 'fileNo', header: 'Dosya No', accessor: (g) => g.fileNo, filterType: 'text', width: '140px' },
    {
      key: 'type', header: 'Tür', accessor: (g) => (g.type === 'NAFAKA' ? 'Nafaka' : 'Diğer'),
      filterType: 'enum', enumOptions: ['Nafaka', 'Diğer'], width: '110px',
    },
    { key: 'creditor', header: 'Alacaklı', accessor: (g) => g.creditor ?? '-', filterType: 'text' },
    {
      key: 'monthlyAmount', header: 'Aylık', accessor: (g) => g.monthlyAmount, filterType: 'numberRange', width: '120px',
      render: (g) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(g.monthlyAmount)}</span>,
    },
    {
      key: 'remainingAmount', header: 'Kalan', accessor: (g) => g.remainingAmount, filterType: 'numberRange', width: '120px',
      render: (g) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(g.remainingAmount)}</span>,
    },
    {
      key: 'priority', header: 'Öncelik', accessor: (g) => g.priority, width: '90px',
      render: (g) => <span style={{ display: 'block', textAlign: 'right' }}>{g.priority}</span>,
    },
    {
      key: 'status', header: 'Durum', accessor: (g) => (g.status === 'ACTIVE' ? 'Aktif' : 'Kapandı'),
      filterType: 'enum', enumOptions: ['Aktif', 'Kapandı'], width: '110px',
      render: (g) => <span className={`status-badge ${g.status === 'ACTIVE' ? 'status-approved' : 'status-pending'}`}>{g.status === 'ACTIVE' ? 'AKTİF' : 'KAPANDI'}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'İcra / Nafaka Dosyaları']}
        title="İcra / Nafaka Dosyalari"
        badge={{ icon: Gavel, text: 'İİK 83' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Dosya
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Net maaşın 1/4'ünden fazlası haczedilemez (İİK 83). NAFAKA dosyaları bu sınırdan istisnadır ve önceliklidir.
        Kesinti bordroda otomatik hesaplanır; dosya bakiyesi tahakkukta düşülür, biten dosya kapanır.
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(g) => g.id!}
        onEdit={openEdit}
        searchPlaceholder="Personel / dosya no / alacaklı ara..."
        storageKey="table_garnishments_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Dosya Düzenle' : 'Yeni Dosya'} onClose={() => setModalOpen(false)}>
          <GarnishmentForm garnishment={editing} employees={employees} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function GarnishmentForm({ garnishment, employees, onSaved }: { garnishment?: Garnishment; employees: Employee[]; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [form, setForm] = useState<Garnishment>(garnishment ?? emptyG)
  const [saving, setSaving] = useState(false)
  const editingId = garnishment?.id ?? null

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!form.employeeId || !form.fileNo) return
    setSaving(true)
    try {
      const payload = { ...form, remainingAmount: form.remainingAmount || form.totalAmount }
      if (editingId) await apiClient.put(`/api/hr/garnishments/${editingId}`, payload)
      else await apiClient.post('/api/hr/garnishments', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${form.fileNo} icra dosyası kaydedildi.` })
      onSaved()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Dosya kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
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
        <label>
          Dosya No
          <input value={form.fileNo} onChange={(e) => setForm({ ...form, fileNo: e.target.value })} />
        </label>
        <label>
          İcra Dairesi
          <input value={form.executionOffice ?? ''} onChange={(e) => setForm({ ...form, executionOffice: e.target.value })} />
        </label>
        <label>
          Alacaklı
          <input value={form.creditor ?? ''} onChange={(e) => setForm({ ...form, creditor: e.target.value })} />
        </label>
        <label>
          Tür
          <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value as Garnishment['type'] })}>
            <option value="DIGER">Diğer (1/4 sınırlı)</option>
            <option value="NAFAKA">Nafaka (sınırsız, öncelikli)</option>
          </select>
        </label>
        <label>
          Toplam Tutar
          <input type="number" step="0.01" value={form.totalAmount} onChange={(e) => setForm({ ...form, totalAmount: Number(e.target.value) })} />
        </label>
        <label>
          Aylık Kesinti
          <input type="number" step="0.01" value={form.monthlyAmount} onChange={(e) => setForm({ ...form, monthlyAmount: Number(e.target.value) })} />
        </label>
        <label>
          Öncelik (küçük = önce)
          <input type="number" value={form.priority} onChange={(e) => setForm({ ...form, priority: Number(e.target.value) })} />
        </label>
        {editingId && (
          <label>
            Kalan Tutar
            <input type="number" step="0.01" value={form.remainingAmount} onChange={(e) => setForm({ ...form, remainingAmount: Number(e.target.value) })} />
          </label>
        )}
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving || !form.employeeId || !form.fileNo}>
          {editingId ? 'Güncelle' : 'Ekle'}
        </button>
      </div>
    </form>
  )
}
