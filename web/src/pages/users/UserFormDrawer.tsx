import { useMemo, useState } from 'react'
import { Copy, Mail, KeyRound } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { AppRole, AppUser, PermissionNode } from '../../api/types'
import { Drawer } from '../../components/Drawer'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A - "+ Yeni Kullanıcı Ekle" ile açılan sağdan kayan Drawer (bkz.
 * Drawer.tsx). İki ekleme modu (Davet Et / Manuel Şifre), rol(ler) çoklu seçim + kişiye özel
 * izin istisnaları (Özel İzin Overwrite) + Canlı Yetki Özet Paneli TEK formda.
 */
export function UserFormDrawer({
  user,
  roles,
  permissions,
  onClose,
  onSaved,
}: {
  user?: AppUser
  roles: AppRole[]
  permissions: PermissionNode[]
  onClose: () => void
  onSaved: () => void
}) {
  const isEdit = !!user?.id
  const { showNotification } = useNotification()
  const [mode, setMode] = useState<'INVITE' | 'MANUAL'>('INVITE')
  const [username, setUsername] = useState(user?.username ?? '')
  const [fullName, setFullName] = useState(user?.fullName ?? '')
  const [phone, setPhone] = useState(user?.phone ?? '')
  const [title, setTitle] = useState(user?.title ?? '')
  const [department, setDepartment] = useState(user?.department ?? '')
  const [password, setPassword] = useState('')
  const [mustChangePassword, setMustChangePassword] = useState(true)
  const [roleIds, setRoleIds] = useState<Set<number>>(new Set(user?.roleIds ?? []))
  // GÖREV bölüm 9.A "Özel İzin Overwrite" - permissionId(string) -> granted.
  const [overrides, setOverrides] = useState<Record<string, boolean>>(
    Object.fromEntries(Object.entries(user?.permissionOverrides ?? {})),
  )
  const [saving, setSaving] = useState(false)
  const [inviteLink, setInviteLink] = useState<string | null>(null)

  const toggleRole = (id: number) => {
    setRoleIds((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  const toggleOverride = (permissionId: number, value: boolean | undefined) => {
    setOverrides((prev) => {
      const next = { ...prev }
      const key = String(permissionId)
      if (value === undefined) delete next[key]
      else next[key] = value
      return next
    })
  }

  // GÖREV bölüm 9.A "Canlı Yetki Özet Paneli" - seçilen rollerin BİRLEŞİMİ + kişiye özel
  // istisnalar client-side hesaplanır (round-trip GEREKMEZ, anlık günceller).
  const effectiveKeys = useMemo(() => {
    const fromRoles = new Set<string>()
    for (const role of roles) {
      if (roleIds.has(role.id!)) {
        for (const key of role.permissionKeys ?? []) fromRoles.add(key)
      }
    }
    const byId = new Map(permissions.map((p) => [p.id, p]))
    for (const [permId, granted] of Object.entries(overrides)) {
      const node = byId.get(Number(permId))
      if (!node) continue
      if (granted) fromRoles.add(node.key)
      else fromRoles.delete(node.key)
    }
    return fromRoles
  }, [roles, roleIds, overrides, permissions])

  const modulesSummary = useMemo(() => {
    const moduleNodes = permissions.filter((p) => p.level === 'MODULE')
    return moduleNodes
      .filter((m) => effectiveKeys.has(m.key) || permissions.some((p) => p.parentId != null && isDescendantOf(permissions, p, m.id) && effectiveKeys.has(p.key)))
      .map((m) => m.label)
  }, [permissions, effectiveKeys])

  const onSubmit = async () => {
    if (!username.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kurumsal E-posta / Kullanıcı Adı zorunludur' })
      return
    }
    // bkz. test.md BUG-0004 - rolsüz kullanıcı hiçbir modüle erişemez (RbacGuardInterceptor 403).
    if (roleIds.size === 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kullanıcıya en az bir rol atanmalıdır (rolsüz kullanıcı hiçbir ekrana erişemez).' })
      return
    }
    setSaving(true)
    try {
      if (isEdit) {
        await apiClient.put(`/api/users/${user!.id}`, {
          username,
          fullName,
          phone,
          title,
          department,
          roleIds: [...roleIds],
          permissionOverrides: overrides,
        })
        showNotification({ type: 'success', title: 'Kullanıcı Güncellendi', message: `${fullName || username} başarıyla güncellendi.` })
        onSaved()
      } else if (mode === 'INVITE') {
        const res = await apiClient.post('/api/users/invite', { username, fullName, phone, title, department, roleIds: [...roleIds] })
        const token = (res.data as { inviteToken: string }).inviteToken
        const link = `${window.location.origin}/accept-invite?token=${encodeURIComponent(token)}`
        setInviteLink(link)
        showNotification({ type: 'success', title: 'Davet Oluşturuldu', message: `${fullName || username} davet edildi. Bağlantıyı kopyalayıp iletebilirsiniz.` })
        onSaved()
      } else {
        if (!password.trim()) {
          showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Geçici şifre zorunludur' })
          setSaving(false)
          return
        }
        await apiClient.post('/api/users', { username, fullName, phone, title, department, password, mustChangePassword, roleIds: [...roleIds] })
        showNotification({ type: 'success', title: 'Kullanıcı Oluşturuldu', message: `${fullName || username} başarıyla oluşturuldu.` })
        onSaved()
      }
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Kullanıcı kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const copyInviteLink = () => {
    if (!inviteLink) return
    navigator.clipboard?.writeText(inviteLink)
    showNotification({ type: 'info', title: 'Kopyalandı', message: 'Davet bağlantısı panoya kopyalandı.' })
  }

  return (
    <Drawer title={isEdit ? `Kullanıcıyı Düzenle - ${user?.fullName ?? user?.username}` : 'Yeni Kullanıcı Ekle'} onClose={onClose} width="720px">
      {inviteLink ? (
        <div className="card">
          <p>
            <Mail size={16} /> Davet bağlantısı oluşturuldu. Gerçek e-posta gönderimi bu sürümde yapılandırılmadı (bilinçli kapsam kararı) - bağlantıyı
            kopyalayıp kullanıcıya iletebilirsiniz:
          </p>
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <input value={inviteLink} readOnly style={{ flex: 1 }} />
            <button type="button" className="btn btn-secondary" onClick={copyInviteLink}>
              <Copy size={14} /> Kopyala
            </button>
          </div>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-primary" onClick={onClose}>
              Kapat
            </button>
          </div>
        </div>
      ) : (
        <>
          {!isEdit && (
            <div className="tabs-bar" style={{ marginBottom: '1rem' }}>
              <button type="button" className={`tabs-tab${mode === 'INVITE' ? ' tabs-tab-active' : ''}`} onClick={() => setMode('INVITE')}>
                <Mail size={14} /> E-posta ile Davet Et (Tavsiye Edilen)
              </button>
              <button type="button" className={`tabs-tab${mode === 'MANUAL' ? ' tabs-tab-active' : ''}`} onClick={() => setMode('MANUAL')}>
                <KeyRound size={14} /> Manuel Şifre Tanımla
              </button>
            </div>
          )}

          <div className="card-field-grid">
            <label>
              Ad Soyad
              <input value={fullName} onChange={(e) => setFullName(e.target.value)} />
            </label>
            <label>
              Kurumsal E-posta {mode === 'MANUAL' ? '(Kullanıcı Adı)' : ''}
              <input value={username} onChange={(e) => setUsername(e.target.value)} disabled={isEdit} />
            </label>
            <label>
              Telefon
              <input value={phone} onChange={(e) => setPhone(e.target.value)} />
            </label>
            <label>
              Unvan
              <input value={title} onChange={(e) => setTitle(e.target.value)} />
            </label>
            <label>
              Departman
              <input value={department} onChange={(e) => setDepartment(e.target.value)} />
            </label>
            {(!isEdit && mode === 'MANUAL') && (
              <>
                <label>
                  Geçici Şifre
                  <input type="text" value={password} onChange={(e) => setPassword(e.target.value)} />
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={mustChangePassword} onChange={(e) => setMustChangePassword(e.target.checked)} />
                  İlk Girişte Şifre Değiştirme Zorunluluğu
                </label>
              </>
            )}
          </div>

          <h4 style={{ marginTop: '1.25rem' }}>Rol(ler)</h4>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
            {roles.map((role) => (
              <label key={role.id} className="field-checkbox" style={{ border: '1px solid var(--color-border)', borderRadius: 'var(--radius-sm)', padding: '0.35rem 0.6rem' }}>
                <input type="checkbox" checked={roleIds.has(role.id!)} onChange={() => toggleRole(role.id!)} />
                {role.name}
              </label>
            ))}
          </div>

          <h4 style={{ marginTop: '1.25rem' }}>Özel İzin Overwrite (Granüler İstisnalar)</h4>
          <p className="form-hint">Seçilen rol(ler)den bağımsız, kişiye özel ek izin verin veya var olan yetkiyi kısıtlayın.</p>
          <div style={{ maxHeight: '220px', overflowY: 'auto', border: '1px solid var(--color-border)', borderRadius: 'var(--radius-sm)', padding: '0.5rem' }}>
            {permissions
              .filter((p) => p.level === 'BUTTON' || p.level === 'PAGE')
              .map((p) => {
                const key = String(p.id)
                const current = overrides[key]
                return (
                  <div key={p.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0.25rem 0' }}>
                    <span style={{ fontSize: '0.85rem' }}>{p.label}</span>
                    <select
                      value={current === undefined ? '' : current ? 'GRANT' : 'REVOKE'}
                      onChange={(e) => toggleOverride(p.id, e.target.value === '' ? undefined : e.target.value === 'GRANT')}
                      style={{ width: '160px' }}
                    >
                      <option value="">Rolden Gelsin</option>
                      <option value="GRANT">Ek İzin Ver</option>
                      <option value="REVOKE">Kısıtla</option>
                    </select>
                  </div>
                )
              })}
          </div>

          <h4 style={{ marginTop: '1.25rem' }}>Canlı Yetki Özet Paneli</h4>
          <div className="card" style={{ background: 'var(--color-surface-alt, #f8fafc)' }}>
            {modulesSummary.length === 0 ? (
              <p className="form-hint" style={{ margin: 0 }}>
                Henüz hiçbir modüle erişimi yok.
              </p>
            ) : (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.35rem' }}>
                {modulesSummary.map((m) => (
                  <span key={m} className="status-badge status-default">
                    {m}
                  </span>
                ))}
              </div>
            )}
            <p className="form-hint" style={{ marginTop: '0.5rem', marginBottom: 0 }}>
              Toplam {effectiveKeys.size} izin anahtarına erişim.
            </p>
          </div>

          <div className="card-actions" style={{ marginTop: '1.25rem' }}>
            <button type="button" className="btn btn-secondary" onClick={onClose}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" disabled={saving} onClick={onSubmit}>
              {saving ? 'Kaydediliyor...' : isEdit ? 'Güncelle' : mode === 'INVITE' ? 'Davet Et' : 'Kullanıcı Oluştur'}
            </button>
          </div>
        </>
      )}
    </Drawer>
  )
}

function isDescendantOf(all: PermissionNode[], node: PermissionNode, ancestorId: number): boolean {
  let current: PermissionNode | undefined = node
  const byId = new Map(all.map((p) => [p.id, p]))
  let guard = 0
  while (current?.parentId != null && guard < 10) {
    if (current.parentId === ancestorId) return true
    current = byId.get(current.parentId)
    guard++
  }
  return false
}
