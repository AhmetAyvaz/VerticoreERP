import { useEffect, useState, type FormEvent } from 'react'
import { CalendarCheck } from 'lucide-react'
import { apiClient } from '../../../api/client'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../../components/DataTable'
import { Modal } from '../../../components/Modal'
import { PageHeader } from '../../../components/PageHeader'
import { useNotification } from '../../../layout/NotificationContext'
import { IfPageAction } from '../../../components/PermissionGuard'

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

const GENDER_LABELS: Record<string, string> = { E: 'Erkek', K: 'Kadın' }
const boolLabel = (v: boolean) => (v ? 'Evet' : 'Hayır')

/** bkz. PROGRESS madde 135 BÖLÜM D ([TC-PUANTAJ-006/007]) - yasal izin türü kuralları:
 * evlilik 3 gün, ölüm 3 gün, babalık 5 gün, süt izni, refakat vb. yasal gün üst sınırı +
 * cinsiyet kısıtı + yıllık izin bakiyesinden düşüp düşmeyeceği.
 *
 * bkz. UI Standardizasyon turu - eskiden sayfa içinde daima açık/kapalı bir `<div className=
 * "card">` inline form + satıra tıklayınca formu dolduran plain `<table>` kullanıyordu;
 * `AccountMappingRuleListPage.tsx`/`ProductAccountMappingsPage.tsx` ile AYNI Modal + DataTable
 * desenine geçirildi (backend `saveLeaveRule` zaten `id` ile upsert destekliyor, DEĞİŞMEDİ). */
export function LeaveTypeRulesPage() {
  const [rows, setRows] = useState<Rule[]>([])
  const [editing, setEditing] = useState<Rule | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => apiClient.get<Rule[]>('/api/hr/setup/leave-type-rules').then((r) => setRows(r.data))
  useEffect(() => { load() }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: Rule) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (r: Rule) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/hr/setup/leave-type-rules/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<Rule>[] = [
    { key: 'leaveType', header: 'Kod', accessor: (r) => r.leaveType, filterType: 'text', width: '140px' },
    { key: 'label', header: 'Etiket', accessor: (r) => r.label, filterType: 'text' },
    {
      key: 'statutoryDays', header: 'Yasal Gün', accessor: (r) => r.statutoryDays ?? '', filterType: 'numberRange', width: '110px',
      render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.statutoryDays ?? '-'}</span>,
    },
    {
      key: 'maxDaysPerYear', header: 'Yıllık Tavan', accessor: (r) => r.maxDaysPerYear ?? '', filterType: 'numberRange', width: '120px',
      render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.maxDaysPerYear ?? '-'}</span>,
    },
    {
      key: 'genderRestriction', header: 'Cinsiyet', accessor: (r) => (r.genderRestriction ? GENDER_LABELS[r.genderRestriction] ?? r.genderRestriction : '-'),
      filterType: 'enum', enumOptions: ['Erkek', 'Kadın'], width: '110px',
    },
    { key: 'isPaid', header: 'Ücretli', accessor: (r) => boolLabel(r.isPaid), filterType: 'enum', enumOptions: ['Evet', 'Hayır'], width: '100px' },
    { key: 'affectsAnnualBalance', header: 'Bakiyeden', accessor: (r) => boolLabel(r.affectsAnnualBalance), filterType: 'enum', enumOptions: ['Evet', 'Hayır'], width: '110px' },
    { key: 'deductsSgkDay', header: 'SGK Eksik', accessor: (r) => boolLabel(r.deductsSgkDay), filterType: 'enum', enumOptions: ['Evet', 'Hayır'], width: '110px' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'Kurulum', 'İzin Hak Ediş Kuralları']}
        title="İzin Türü Kuralları (Yasal Gün / Hak Ediş)"
        badge={{ icon: CalendarCheck, text: '4857 Ek 2 · yasal izinler' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Kural
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Kod / etiket ara..."
        storageKey="table_leave_type_rules_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'İzin Türü Kuralı Düzenle' : 'Yeni İzin Türü Kuralı'} onClose={() => setModalOpen(false)} wide>
          <LeaveTypeRuleForm rule={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function LeaveTypeRuleForm({ rule, onSaved }: { rule?: Rule; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [form, setForm] = useState<Rule>(rule ?? empty)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!form.leaveType.trim()) {
      showNotification({ type: 'error', title: 'Eksik', message: 'İzin türü kodu zorunludur.' })
      return
    }
    setSaving(true)
    try {
      await apiClient.post('/api/hr/setup/leave-type-rules', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'İzin türü kuralı kaydedildi.' })
      onSaved()
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-3">
        <label>
          İzin Türü Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value.toUpperCase() })} placeholder="EVLILIK / OLUM / DOGUM ..." />
        </label>
        <label>
          Etiket
          <input value={form.label} onChange={(e) => setForm({ ...form, label: e.target.value })} />
        </label>
        <label>
          Yasal Gün Üst Sınırı
          <input type="number" step="0.5" value={form.statutoryDays ?? ''} onChange={(e) => setForm({ ...form, statutoryDays: e.target.value === '' ? null : Number(e.target.value) })} />
        </label>
        <label>
          Yıllık Kullanım Tavanı
          <input type="number" step="0.5" value={form.maxDaysPerYear ?? ''} onChange={(e) => setForm({ ...form, maxDaysPerYear: e.target.value === '' ? null : Number(e.target.value) })} />
        </label>
        <label>
          Cinsiyet Kısıtı
          <select value={form.genderRestriction ?? ''} onChange={(e) => setForm({ ...form, genderRestriction: e.target.value || null })}>
            <option value="">Yok</option><option value="E">Erkek</option><option value="K">Kadın</option>
          </select>
        </label>
        <label>
          Ücretli mi?
          <select value={form.isPaid ? '1' : '0'} onChange={(e) => setForm({ ...form, isPaid: e.target.value === '1' })}>
            <option value="1">Evet</option><option value="0">Hayır</option>
          </select>
        </label>
        <label>
          Yıllık Bakiyeden Düşer mi?
          <select value={form.affectsAnnualBalance ? '1' : '0'} onChange={(e) => setForm({ ...form, affectsAnnualBalance: e.target.value === '1' })}>
            <option value="0">Hayır</option><option value="1">Evet</option>
          </select>
        </label>
        <label>
          SGK Eksik Gün Doğurur mu?
          <select value={form.deductsSgkDay ? '1' : '0'} onChange={(e) => setForm({ ...form, deductsSgkDay: e.target.value === '1' })}>
            <option value="0">Hayır</option><option value="1">Evet</option>
          </select>
        </label>
        <label>
          Not
          <input value={form.note ?? ''} onChange={(e) => setForm({ ...form, note: e.target.value })} />
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
