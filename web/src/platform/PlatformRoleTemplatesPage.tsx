import { ShieldCheck } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../api/client'
import { PageHeader } from '../components/PageHeader'

interface Template { id: number; code: string; name: string; description: string | null; permissionKeys: string[] }
interface Perm { key: string; label: string; level: string; module: string }

/** Rol şablonları: şablon rolün izinlerini modül bazında işaretleyip kaydeder (ADMIN kilitli). */
export function PlatformRoleTemplatesPage() {
  const [templates, setTemplates] = useState<Template[]>([])
  const [perms, setPerms] = useState<Perm[]>([])
  const [selId, setSelId] = useState<number | null>(null)
  const [keys, setKeys] = useState<Set<string>>(new Set())
  const [msg, setMsg] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get<Template[]>('/api/platform/role-templates').then((r) => setTemplates(r.data))
    apiClient.get<Perm[]>('/api/platform/permission-catalog').then((r) => setPerms(r.data))
  }, [])

  const sel = templates.find((t) => t.id === selId) ?? null
  const locked = sel?.code === 'ADMIN'
  const byModule = useMemo(() => {
    const m = new Map<string, Perm[]>()
    perms.forEach((p) => m.set(p.module, [...(m.get(p.module) ?? []), p]))
    return [...m.entries()]
  }, [perms])

  const pick = (t: Template) => {
    setSelId(t.id)
    setKeys(new Set(t.permissionKeys))
    setMsg(null)
  }
  const toggle = (k: string) =>
    setKeys((s) => {
      const n = new Set(s)
      if (!n.delete(k)) n.add(k)
      return n
    })
  const save = async () => {
    if (!sel) return
    try {
      const r = await apiClient.put<Template>(`/api/platform/role-templates/${sel.id}/permissions`, { keys: [...keys] })
      setTemplates((ts) => ts.map((t) => (t.id === sel.id ? r.data : t)))
      setMsg('Şablon kaydedildi.')
    } catch {
      setMsg('Kaydedilemedi.')
    }
  }

  return (
    <div className="page">
      <PageHeader breadcrumb={['Platform', 'Rol şablonları']} title="Rol şablonları" subtitle="Yeni şirketlere kopyalanan varsayılan rol izinleri" badge={{ icon: ShieldCheck, text: `${templates.length} rol` }} />
      {msg && <p className="lx-notice">{msg}</p>}
      <div style={{ display: 'grid', gridTemplateColumns: '240px 1fr', gap: '1rem' }}>
        <div className="card" style={{ padding: '0.5rem' }}>
          {templates.map((t) => (
            <button key={t.id} type="button" onClick={() => pick(t)} style={{ display: 'block', width: '100%', textAlign: 'left', fontWeight: t.id === selId ? 700 : 400 }}>
              {t.name} <small>({t.permissionKeys.length})</small>
            </button>
          ))}
        </div>
        <div className="card" style={{ padding: '1rem' }}>
          {!sel ? (
            <p>Soldan bir rol seçin.</p>
          ) : (
            <>
              {locked && <p>ADMIN rolü tüm yetkilere sahiptir; değiştirilemez.</p>}
              {byModule.map(([mod, list]) => (
                <fieldset key={mod} style={{ marginBottom: '0.8rem' }}>
                  <legend>{mod}</legend>
                  {list.map((p) => (
                    <label key={p.key} style={{ display: 'block' }}>
                      <input type="checkbox" disabled={locked} checked={keys.has(p.key)} onChange={() => toggle(p.key)} /> {p.label} <small>({p.level})</small>
                    </label>
                  ))}
                </fieldset>
              ))}
              <button type="button" disabled={locked} onClick={save}>Kaydet</button>
            </>
          )}
        </div>
      </div>
    </div>
  )
}
