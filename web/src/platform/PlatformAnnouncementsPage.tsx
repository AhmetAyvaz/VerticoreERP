import { Megaphone, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { confirmDialog } from '../components/ConfirmDialog'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { useNotification } from '../layout/NotificationContext'

interface Announcement { id: number; title: string; body: string; kind: string; targetType: string; targetValue: string | null; startsAt: string; endsAt: string }
interface CompanyLite { id: number; name: string }

const KIND_LABEL: Record<string, string> = { INFO: 'Duyuru', MAINTENANCE: 'Planlı bakım' }
const TARGET_LABEL: Record<string, string> = { ALL: 'Tüm şirketler', COMPANY: 'Şirket no', SEGMENT: 'Segment' }
const fmt = (iso: string) => new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' })
const localInput = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

/** Platform: şirketlere gösterilen duyurular ve planlı bakım pencereleri. */
export function PlatformAnnouncementsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Announcement[]>([])
  const [companies, setCompanies] = useState<CompanyLite[]>([])
  const [open, setOpen] = useState(false)
  const blank = () => ({ title: '', body: '', kind: 'INFO', targetType: 'ALL', targetValue: '', startsAt: localInput(new Date()), endsAt: localInput(new Date(Date.now() + 24 * 3600_000)) })
  const [form, setForm] = useState(blank)

  const load = useCallback(() => {
    apiClient.get<Announcement[]>('/api/platform/announcements').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])
  useEffect(() => {
    apiClient.get<CompanyLite[]>('/api/platform/companies').then((r) => setCompanies(r.data))
  }, [])
  const companyName = (id: string | null) => companies.find((c) => String(c.id) === id)?.name ?? id

  const create = async () => {
    try {
      const r = await apiClient.post<Announcement[]>('/api/platform/announcements', {
        ...form,
        targetValue: form.targetType === 'ALL' ? null : form.targetValue,
      })
      setRows(r.data)
      setOpen(false)
      setForm(blank())
      showNotification({ type: 'success', title: 'Yayımlandı', message: 'Duyuru kaydedildi.' })
    } catch (e) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Hata') })
    }
  }
  const remove = async (a: Announcement) => {
    if (!(await confirmDialog(`"${a.title}" duyurusunu silmek istediğinize emin misiniz?`))) return
    const r = await apiClient.delete<Announcement[]>(`/api/platform/announcements/${a.id}`)
    setRows(r.data)
  }

  const columns: ColumnDef<Announcement>[] = [
    { key: 'kind', header: 'Tür', accessor: (a) => KIND_LABEL[a.kind] ?? a.kind, filterType: 'enum', enumOptions: Object.values(KIND_LABEL), width: '130px' },
    {
      key: 'title',
      header: 'Başlık',
      accessor: (a) => a.title,
      filterType: 'text',
      searchable: true,
      render: (a) => (
        <div>
          <div>{a.title}</div>
          <span className="form-hint">{a.body}</span>
        </div>
      ),
    },
    {
      key: 'target',
      header: 'Hedef',
      accessor: (a) => (a.targetType === 'ALL' ? TARGET_LABEL.ALL : `${TARGET_LABEL[a.targetType]}: ${a.targetType === 'COMPANY' ? companyName(a.targetValue) : a.targetValue}`),
      filterType: 'text',
    },
    { key: 'startsAt', header: 'Başlangıç', accessor: (a) => a.startsAt, filterType: 'text', width: '140px', render: (a) => fmt(a.startsAt) },
    { key: 'endsAt', header: 'Bitiş', accessor: (a) => a.endsAt, filterType: 'text', width: '140px', render: (a) => fmt(a.endsAt) },
  ]

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Duyurular']}
        title="Duyurular ve Bakım"
        badge={{ icon: Megaphone, text: `${rows.length} kayıt` }}
        actions={<button type="button" className="btn btn-primary" onClick={() => setOpen(true)}>+ Duyuru Ekle</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Duyuru ara..."
        storageKey="table_platform_announcements_v1"
        emptyMessage="Duyuru yok."
        renderRowActions={(r) => (
          <button type="button" title="Sil" onClick={() => remove(r)}>
            <Trash2 size={16} />
          </button>
        )}
      />
      {open && (
        <Modal title="Yeni Duyuru" onClose={() => setOpen(false)}>
          <div className="form-grid-2">
            <label className="form-col-span-2">Başlık<input value={form.title} maxLength={150} onChange={(e) => setForm({ ...form, title: e.target.value })} /></label>
            <label className="form-col-span-2">Metin<textarea rows={3} maxLength={1000} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} /></label>
            <label>Tür
              <select value={form.kind} onChange={(e) => setForm({ ...form, kind: e.target.value })}>
                {Object.entries(KIND_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </label>
            <label>Hedef
              <select value={form.targetType} onChange={(e) => setForm({ ...form, targetType: e.target.value })}>
                {Object.entries(TARGET_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </label>
            {form.targetType === 'COMPANY' && (
              <label className="form-col-span-2">
                Şirket
                <select value={form.targetValue} onChange={(e) => setForm({ ...form, targetValue: e.target.value })}>
                  <option value="">Şirket seçin…</option>
                  {companies.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </label>
            )}
            {form.targetType === 'SEGMENT' && (
              <label className="form-col-span-2">
                Segment adı
                <input value={form.targetValue} onChange={(e) => setForm({ ...form, targetValue: e.target.value })} placeholder="ör. Stratejik, KOBİ" />
              </label>
            )}
            <label>Başlangıç<input type="datetime-local" value={form.startsAt} onChange={(e) => setForm({ ...form, startsAt: e.target.value })} /></label>
            <label>Bitiş<input type="datetime-local" value={form.endsAt} onChange={(e) => setForm({ ...form, endsAt: e.target.value })} /></label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={!form.title.trim() || !form.body.trim() || (form.targetType !== 'ALL' && !form.targetValue.trim())}
              onClick={create}
            >
              Yayımla
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
