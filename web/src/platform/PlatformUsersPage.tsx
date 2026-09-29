import { ShieldCheck } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { useNotification } from '../layout/NotificationContext'

interface Membership { companyId: number; companyName: string; role: string; active: boolean }
interface UserRow {
  id: number
  username: string
  fullName: string | null
  active: boolean
  platformAdmin: boolean
  platformOnly: boolean
  totpEnabled: boolean
  platformRoleCode: string | null
  memberships: Membership[]
}
interface StaffRole { code: string; name: string; canSupport: boolean }

const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

/**
 * Platform ekibi (personel): burada yalnızca sizin destek/yönetim ekibiniz listelenir - şirket çalışanları değil.
 * Şirket kullanıcıları (satış, muhasebe, depo vb.) her şirketin kendi "/users" ekranından, o şirketin yöneticisi
 * tarafından yönetilir (bkz. platform-panel araştırması: kiracı kullanıcı yönetimi platformda tutulmaz).
 *
 * bkz. ISLETME_KURULUM_BULGULARI.md - Ekleme/Yönetme eskiden sayfa içine gömülü çıplak input'lar ve
 * sınıfsız (stilsiz) <button>'larla yapılıyordu; bu, uygulamanın geri kalanının "+ Oluştur" → Modal
 * deseniyle (bkz. PlatformRoleTemplatesPage, PlatformAnnouncementsPage) TUTARSIZDI.
 */
export function PlatformUsersPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<UserRow[]>([])
  const [roles, setRoles] = useState<StaffRole[]>([])
  const [createOpen, setCreateOpen] = useState(false)
  const [form, setForm] = useState({ username: '', fullName: '', password: '', platformRoleCode: '' })
  const [manageTarget, setManageTarget] = useState<UserRow | null>(null)
  const [newPw, setNewPw] = useState('')
  const [editRoleCode, setEditRoleCode] = useState('')
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    apiClient.get<UserRow[]>('/api/platform/users').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])
  useEffect(() => {
    apiClient.get<StaffRole[]>('/api/platform/platform-roles').then((r) => setRoles(r.data))
  }, [])

  useEffect(() => {
    setEditRoleCode(manageTarget?.platformRoleCode ?? '')
    setNewPw('')
  }, [manageTarget])

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    setBusy(true)
    try {
      await fn()
      showNotification({ type: 'success', title: 'Tamam', message: ok })
      load()
      return true
    } catch (e) {
      showNotification({ type: 'error', title: 'İşlem başarısız', message: errMsg(e, 'İşlem başarısız.') })
      return false
    } finally {
      setBusy(false)
    }
  }

  const create = async () => {
    const ok = await run(
      () =>
        apiClient.post('/api/platform/users', {
          username: form.username,
          fullName: form.fullName,
          password: form.password,
          platformAdmin: true,
          platformOnly: true,
          platformRoleCode: form.platformRoleCode || undefined,
        }),
      'Platform personeli eklendi.',
    )
    if (ok) {
      setForm({ username: '', fullName: '', password: '', platformRoleCode: '' })
      setCreateOpen(false)
    }
  }

  const roleName = (code: string | null) => roles.find((r) => r.code === code)?.name ?? (code ?? '—')
  // bkz. ISLETME_KURULUM_BULGULARI.md - platformRoleCode ataması olmayan ama is_platform_admin=true
  // olan hesaplar (ör. bir şirketin kendi yöneticisi aynı zamanda platform yöneticisiyse) "—" ile
  // boş/bozuk görünüyordu; bu hesaplar fiilen tam yetkiye sahiptir, öyle gösterilmeli.
  const roleLabel = (r: UserRow) => (r.platformRoleCode ? roleName(r.platformRoleCode) : r.platformAdmin ? 'Süper Yönetici (şirket admini)' : '—')
  const columns: ColumnDef<UserRow>[] = [
    { key: 'u', header: 'Kullanıcı', accessor: (r) => r.username, filterType: 'text', searchable: true, width: '160px' },
    { key: 'n', header: 'Ad Soyad', accessor: (r) => r.fullName ?? '', filterType: 'text', searchable: true },
    { key: 'p', header: 'Rol', accessor: (r) => roleLabel(r), filterType: 'text', width: '180px' },
    { key: 't', header: '2FA', accessor: (r) => (r.totpEnabled ? 'Açık' : 'Kapalı'), filterType: 'text', width: '80px' },
    { key: 'a', header: 'Durum', accessor: (r) => (r.active ? 'Aktif' : 'Pasif'), filterType: 'text', width: '80px' },
  ]

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Ekip']}
        title="Platform Ekibi"
        subtitle="Yalnızca sizin destek/yönetim ekibiniz. Şirket kullanıcıları her şirketin kendi Kullanıcılar ekranından yönetilir."
        badge={{ icon: ShieldCheck, text: `${rows.length} personel` }}
        actions={<button type="button" className="btn btn-primary" onClick={() => setCreateOpen(true)}>+ Yeni Personel</button>}
      />
      <DataTable
        columns={columns}
        rows={rows}
        getRowId={(r) => r.id}
        searchPlaceholder="Personel ara..."
        storageKey="table_platform_staff_v1"
        emptyMessage="Platform personeli yok."
        renderRowActions={(r) => <button type="button" className="btn btn-secondary btn-sm" title="Yönet" onClick={() => setManageTarget(r)}>Yönet</button>}
      />

      {createOpen && (
        <Modal title="Yeni Platform Personeli" onClose={() => setCreateOpen(false)}>
          <div className="form-grid-2">
            <label>
              Kullanıcı Adı
              <input value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} />
            </label>
            <label>
              Ad Soyad
              <input value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
            </label>
            <label>
              Geçici Parola
              <input type="password" autoComplete="new-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
            </label>
            <label>
              Rol
              <select value={form.platformRoleCode} onChange={(e) => setForm({ ...form, platformRoleCode: e.target.value })}>
                <option value="">Rol seçin…</option>
                {roles.map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}
              </select>
            </label>
          </div>
          <div className="card-actions" style={{ marginTop: '0.75rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" disabled={!form.username || !form.password || busy} onClick={create}>
              {busy ? 'Ekleniyor…' : 'Ekle'}
            </button>
          </div>
        </Modal>
      )}

      {manageTarget && (
        <Modal title={manageTarget.username} onClose={() => setManageTarget(null)}>
          <div className="form-grid-2">
            <button type="button" className="btn btn-secondary" disabled={busy}
              onClick={() => run(() => apiClient.put(`/api/platform/users/${manageTarget.id}`, { active: !manageTarget.active }), 'Durum güncellendi.').then((ok) => { if (ok) setManageTarget(null) })}>
              {manageTarget.active ? 'Pasifleştir' : 'Aktifleştir'}
            </button>
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              <select value={editRoleCode} onChange={(e) => setEditRoleCode(e.target.value)} style={{ flex: 1 }}>
                <option value="">Rol yok</option>
                {roles.map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}
              </select>
              <button type="button" className="btn btn-secondary" disabled={busy}
                onClick={() => run(() => apiClient.put(`/api/platform/users/${manageTarget.id}`, { platformRoleCode: editRoleCode }), 'Rol güncellendi.')}>
                Rolü Kaydet
              </button>
            </div>
            <div style={{ display: 'flex', gap: '0.5rem', gridColumn: '1 / -1' }}>
              <input type="password" placeholder="Yeni parola" autoComplete="new-password" value={newPw} onChange={(e) => setNewPw(e.target.value)} style={{ flex: 1 }} />
              <button type="button" className="btn btn-secondary" disabled={!newPw || busy}
                onClick={async () => { if (await run(() => apiClient.post(`/api/platform/users/${manageTarget.id}/reset-password`, { password: newPw }), 'Parola sıfırlandı.')) setNewPw('') }}>
                Parolayı Sıfırla
              </button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  )
}
