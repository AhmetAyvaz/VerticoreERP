import { Search, ShieldCheck, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import { confirmDialog } from '../components/ConfirmDialog'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { useNotification } from '../layout/NotificationContext'

interface Template { id: number; code: string; name: string; description: string | null; permissionKeys: string[] }
interface Perm { key: string; label: string; level: string; module: string }
const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

/**
 * Rol şablonları: yeni şirketlere kopyalanan varsayılan roller ve izinleri. Şirket rol şablonlarından AYRI
 * (bkz. PlatformStaffRolesPage sınıf yorumu - o platform PERSONELİNİN kendi rolleri içindir).
 */
export function PlatformRoleTemplatesPage() {
  const { showNotification } = useNotification()
  const [templates, setTemplates] = useState<Template[]>([])
  const [perms, setPerms] = useState<Perm[]>([])
  const [selId, setSelId] = useState<number | null>(null)
  const [keys, setKeys] = useState<Set<string>>(new Set())
  const [permSearch, setPermSearch] = useState('')
  const [dirty, setDirty] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [newRole, setNewRole] = useState({ code: '', name: '', description: '' })

  const load = () => {
    apiClient.get<Template[]>('/api/platform/role-templates').then((r) => setTemplates(r.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<Perm[]>('/api/platform/permission-catalog').then((r) => setPerms(r.data))
  }, [])

  const sel = templates.find((t) => t.id === selId) ?? null
  const locked = sel?.code === 'ADMIN'
  const byModule = useMemo(() => {
    const q = permSearch.trim().toLowerCase()
    const filtered = q ? perms.filter((p) => p.label.toLowerCase().includes(q) || p.key.toLowerCase().includes(q) || p.module.toLowerCase().includes(q)) : perms
    const m = new Map<string, Perm[]>()
    filtered.forEach((p) => m.set(p.module, [...(m.get(p.module) ?? []), p]))
    return [...m.entries()].sort((a, b) => a[0].localeCompare(b[0]))
  }, [perms, permSearch])

  const pick = (t: Template) => {
    setSelId(t.id)
    setKeys(new Set(t.permissionKeys))
    setDirty(false)
    setPermSearch('')
  }
  const toggle = (k: string) => {
    setKeys((s) => {
      const n = new Set(s)
      if (!n.delete(k)) n.add(k)
      return n
    })
    setDirty(true)
  }
  const save = async () => {
    if (!sel) return
    try {
      const r = await apiClient.put<Template>(`/api/platform/role-templates/${sel.id}/permissions`, { keys: [...keys] })
      setTemplates((ts) => ts.map((t) => (t.id === sel.id ? r.data : t)))
      setDirty(false)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${r.data.name} şablonu güncellendi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Şablon kaydedilemedi.') })
    }
  }

  const createTemplate = async () => {
    try {
      const r = await apiClient.post<Template>('/api/platform/role-templates', newRole)
      setTemplates((ts) => [...ts, r.data].sort((a, b) => a.name.localeCompare(b.name)))
      setCreateOpen(false)
      setNewRole({ code: '', name: '', description: '' })
      showNotification({ type: 'success', title: 'Oluşturuldu', message: `${r.data.name} rol şablonu eklendi.` })
      pick(r.data)
    } catch (e) {
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: errMsg(e, 'Rol şablonu oluşturulamadı.') })
    }
  }

  const remove = async (t: Template) => {
    if (!(await confirmDialog(`"${t.name}" rol şablonunu silmek istediğinize emin misiniz? Bundan sonra kurulan şirketlere kopyalanmaz.`))) return
    try {
      await apiClient.delete(`/api/platform/role-templates/${t.id}`)
      setTemplates((ts) => ts.filter((x) => x.id !== t.id))
      if (selId === t.id) setSelId(null)
      showNotification({ type: 'success', title: 'Silindi', message: `${t.name} rol şablonu silindi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Silinemedi', message: errMsg(e, 'Hata') })
    }
  }

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Rol Şablonları']}
        title="Rol Şablonları"
        subtitle="Yeni şirket kurulduğunda kopyalanan varsayılan roller ve izinleri."
        badge={{ icon: ShieldCheck, text: `${templates.length} rol` }}
        actions={<button type="button" className="btn btn-primary" onClick={() => setCreateOpen(true)}>+ Rol Şablonu Oluştur</button>}
      />
      <div style={{ display: 'grid', gridTemplateColumns: '260px 1fr', gap: '1rem' }}>
        <div className="card" style={{ padding: '0.5rem' }}>
          {templates.map((t) => (
            <div key={t.id} style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <button
                type="button"
                className={`btn btn-sm ${t.id === selId ? 'btn-primary' : 'btn-secondary'}`}
                style={{ flex: 1, textAlign: 'left', justifyContent: 'flex-start' }}
                onClick={() => pick(t)}
              >
                {t.name} <span style={{ opacity: 0.75 }}>({t.permissionKeys.length})</span>
              </button>
              {t.code !== 'ADMIN' && (
                <button type="button" title="Sil" onClick={() => remove(t)}>
                  <Trash2 size={14} />
                </button>
              )}
            </div>
          ))}
          {templates.length === 0 && <p className="form-hint" style={{ padding: '0.5rem' }}>Henüz rol şablonu yok.</p>}
        </div>
        <div className="card" style={{ padding: '1rem' }}>
          {!sel ? (
            <p className="form-hint">Soldan bir rol şablonu seçin ya da yeni oluşturun.</p>
          ) : (
            <>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.75rem', flexWrap: 'wrap', gap: 8 }}>
                <h3 style={{ margin: 0 }}>
                  {sel.name} <code style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)' }}>{sel.code}</code>
                </h3>
                <div style={{ position: 'relative' }}>
                  <Search size={14} style={{ position: 'absolute', left: 8, top: '50%', transform: 'translateY(-50%)', color: 'var(--color-text-muted)' }} />
                  <input
                    value={permSearch}
                    onChange={(e) => setPermSearch(e.target.value)}
                    placeholder="Yetki ara..."
                    style={{ paddingLeft: 28, width: 220 }}
                  />
                </div>
              </div>
              {locked && <p className="form-hint">Yönetici (ADMIN) rolü tüm yetkilere sahiptir; değiştirilemez.</p>}
              <div style={{ maxHeight: 480, overflowY: 'auto' }}>
                {byModule.map(([mod, list]) => (
                  <details key={mod} open style={{ marginBottom: '0.6rem' }}>
                    <summary style={{ cursor: 'pointer', fontWeight: 600 }}>
                      {mod} <span className="form-hint">({list.filter((p) => keys.has(p.key)).length}/{list.length})</span>
                    </summary>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: 4, padding: '0.4rem 0 0 0.5rem' }}>
                      {list.map((p) => (
                        <label key={p.key} className="field-checkbox">
                          <input type="checkbox" disabled={locked} checked={keys.has(p.key)} onChange={() => toggle(p.key)} />
                          {p.label} <span className="form-hint">({p.level})</span>
                        </label>
                      ))}
                    </div>
                  </details>
                ))}
                {byModule.length === 0 && <p className="form-hint">Aramanıza uyan yetki yok.</p>}
              </div>
              <div className="card-actions" style={{ marginTop: '1rem' }}>
                <button type="button" className="btn btn-primary" disabled={locked || !dirty} onClick={save}>
                  Kaydet
                </button>
              </div>
            </>
          )}
        </div>
      </div>

      {createOpen && (
        <Modal title="Yeni Rol Şablonu" onClose={() => setCreateOpen(false)}>
          <div className="form-grid-2">
            <label>
              Rol Kodu
              <input value={newRole.code} onChange={(e) => setNewRole({ ...newRole, code: e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, '') })} placeholder="ör. SAHA_SATIS" />
            </label>
            <label>
              Rol Adı
              <input value={newRole.name} onChange={(e) => setNewRole({ ...newRole, name: e.target.value })} placeholder="ör. Saha Satış" />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <input value={newRole.description} onChange={(e) => setNewRole({ ...newRole, description: e.target.value })} />
            </label>
          </div>
          <div className="card-actions" style={{ marginTop: '0.75rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" disabled={!newRole.code.trim() || !newRole.name.trim()} onClick={createTemplate}>
              Oluştur
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
