import { ShieldCheck, Pencil, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { confirmDialog } from '../components/ConfirmDialog'
import { useNotification } from '../layout/NotificationContext'

interface Role { code: string; name: string; permissions: string[]; canSupport: boolean }
const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

/** Yalnızca sizin ekibiniz için: bir platform rolü hangi işlemleri yapabilir ve destek oturumu (şirket adına giriş) açabilir mi. */
export const PERMISSION_LABEL: Record<string, string> = {
  ALL: 'Tümü (Süper Yönetici)',
  COMPANIES_VIEW: 'Şirketleri Görüntüle',
  COMPANIES_MANAGE: 'Şirket Yönetimi (durum, paket, kota, kapatma)',
  PLANS_MANAGE: 'Paket Oluşturucu',
  USERS_MANAGE: 'Platform Ekibi Yönetimi',
  ANNOUNCEMENTS_MANAGE: 'Duyuru ve Bakım',
  AUDIT_VIEW: 'Denetim İzi',
}

export function PlatformStaffRolesPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Role[]>([])
  const [open, setOpen] = useState(false)
  const [editingCode, setEditingCode] = useState<string | null>(null)
  const [form, setForm] = useState({ code: '', name: '', permissions: [] as string[], canSupport: false })

  const load = useCallback(() => {
    apiClient.get<Role[]>('/api/platform/platform-roles').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])

  const openCreate = () => {
    setEditingCode(null)
    setForm({ code: '', name: '', permissions: [], canSupport: false })
    setOpen(true)
  }
  const openEdit = (r: Role) => {
    setEditingCode(r.code)
    setForm({ code: r.code, name: r.name, permissions: r.permissions, canSupport: r.canSupport })
    setOpen(true)
  }
  const togglePermission = (p: string) =>
    setForm((f) => ({ ...f, permissions: f.permissions.includes(p) ? f.permissions.filter((x) => x !== p) : [...f.permissions, p] }))

  const save = async () => {
    const payload = { code: form.code.trim().toUpperCase(), name: form.name.trim(), permissions: form.permissions, canSupport: form.canSupport }
    try {
      if (editingCode) await apiClient.put(`/api/platform/platform-roles/${editingCode}`, payload)
      else await apiClient.post('/api/platform/platform-roles', payload)
      setOpen(false)
      load()
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${payload.name} rolü kaydedildi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Rol kaydedilemedi.') })
    }
  }

  const remove = async (r: Role) => {
    if (!(await confirmDialog(`"${r.name}" rolünü silmek istediğinize emin misiniz?`))) return
    try {
      await apiClient.delete(`/api/platform/platform-roles/${r.code}`)
      load()
      showNotification({ type: 'success', title: 'Silindi', message: `${r.name} rolü silindi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Silinemedi', message: errMsg(e, 'Bu rol bir kişiye atanmış olabilir.') })
    }
  }

  const columns: ColumnDef<Role>[] = [
    { key: 'name', header: 'Rol', accessor: (r) => r.name, filterType: 'text', searchable: true },
    { key: 'perms', header: 'Yetkiler', accessor: (r) => r.permissions.map((p) => PERMISSION_LABEL[p] ?? p).join(', '), filterType: 'text' },
    { key: 'support', header: 'Destek Oturumu', accessor: (r) => (r.canSupport ? 'Açabilir' : 'Açamaz'), filterType: 'enum', enumOptions: ['Açabilir', 'Açamaz'], width: '150px' },
  ]

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Ekip Rolleri']}
        title="Platform Ekip Rolleri"
        subtitle="Yalnızca sizin ekibiniz için - şirketlere kopyalanan rol şablonlarından ayrı. Bir rolün destek oturumu (şirket adına giriş) açıp açamayacağı burada belirlenir."
        badge={{ icon: ShieldCheck, text: `${rows.length} rol` }}
        actions={<button type="button" className="btn btn-primary" onClick={openCreate}>+ Rol Oluştur</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.code}
        searchPlaceholder="Rol ara..."
        storageKey="table_platform_staff_roles_v1"
        emptyMessage="Rol yok."
        renderRowActions={(r) => (
          <>
            <button type="button" title="Düzenle" onClick={() => openEdit(r)}>
              <Pencil size={16} />
            </button>
            {r.code !== 'SUPER_ADMIN' && (
              <button type="button" title="Sil" onClick={() => remove(r)}>
                <Trash2 size={16} />
              </button>
            )}
          </>
        )}
      />
      {open && (
        <Modal title={editingCode ? `Rolü Düzenle — ${form.name}` : 'Yeni Rol Oluştur'} onClose={() => setOpen(false)}>
          <div className="form-grid-2">
            <label>
              Rol Kodu {editingCode && <span className="form-hint">(değiştirilemez)</span>}
              <input value={form.code} disabled={!!editingCode} onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, '') })} placeholder="ör. ONBOARDING_UZMANI" />
            </label>
            <label>
              Rol Adı
              <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="ör. Onboarding Uzmanı" />
            </label>
          </div>
          <div className="form-hint" style={{ margin: '0.75rem 0 0.3rem' }}>Yetkiler</div>
          <div style={{ display: 'grid', gap: '0.3rem' }}>
            {Object.entries(PERMISSION_LABEL).filter(([k]) => k !== 'ALL').map(([key, label]) => (
              <label key={key} className="field-checkbox">
                <input type="checkbox" checked={form.permissions.includes(key)} onChange={() => togglePermission(key)} />
                {label}
              </label>
            ))}
          </div>
          <label className="field-checkbox" style={{ marginTop: '0.75rem' }}>
            <input type="checkbox" checked={form.canSupport} onChange={(e) => setForm({ ...form, canSupport: e.target.checked })} />
            Destek oturumu açabilir (şirket adına, gerekçeli, en fazla 60 dk giriş)
          </label>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" disabled={!form.code.trim() || !form.name.trim() || form.permissions.length === 0} onClick={save}>
              Kaydet
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
