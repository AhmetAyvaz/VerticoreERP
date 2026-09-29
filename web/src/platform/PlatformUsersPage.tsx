import { ShieldCheck } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { PageHeader } from '../components/PageHeader'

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

const errText = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'İşlem başarısız.'

/**
 * Platform ekibi (personel): burada yalnızca sizin destek/yönetim ekibiniz listelenir - şirket çalışanları değil.
 * Şirket kullanıcıları (satış, muhasebe, depo vb.) her şirketin kendi "/users" ekranından, o şirketin yöneticisi
 * tarafından yönetilir (bkz. platform-panel araştırması: kiracı kullanıcı yönetimi platformda tutulmaz).
 */
export function PlatformUsersPage() {
  const [rows, setRows] = useState<UserRow[]>([])
  const [roles, setRoles] = useState<StaffRole[]>([])
  const [selId, setSelId] = useState<number | null>(null)
  const [msg, setMsg] = useState<string | null>(null)
  const [form, setForm] = useState({ username: '', fullName: '', password: '', platformRoleCode: '' })
  const [newPw, setNewPw] = useState('')
  const [editRoleCode, setEditRoleCode] = useState('')

  const load = useCallback(() => {
    apiClient.get<UserRow[]>('/api/platform/users').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])
  useEffect(() => {
    apiClient.get<StaffRole[]>('/api/platform/platform-roles').then((r) => setRoles(r.data))
  }, [])

  const sel = rows.find((u) => u.id === selId) ?? null
  useEffect(() => {
    setEditRoleCode(sel?.platformRoleCode ?? '')
  }, [sel])

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try {
      await fn()
      setMsg(ok)
      load()
      return true
    } catch (e) {
      setMsg(errText(e))
      return false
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
    if (ok) setForm({ ...form, username: '', fullName: '', password: '' })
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
      />
      {msg && <p className="lx-notice">{msg}</p>}
      <div className="card" style={{ marginBottom: '1rem', padding: '1rem' }}>
        <strong>Yeni platform personeli</strong>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.6rem', alignItems: 'center' }}>
          <input placeholder="Kullanıcı adı" value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} />
          <input placeholder="Ad Soyad" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
          <input type="password" placeholder="Parola" autoComplete="new-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
          <select value={form.platformRoleCode} onChange={(e) => setForm({ ...form, platformRoleCode: e.target.value })}>
            <option value="">Rol seçin…</option>
            {roles.map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}
          </select>
          <button type="button" onClick={create} disabled={!form.username || !form.password}>Ekle</button>
        </div>
      </div>
      <DataTable
        columns={columns}
        rows={rows}
        getRowId={(r) => r.id}
        searchPlaceholder="Personel ara..."
        storageKey="table_platform_staff_v1"
        emptyMessage="Platform personeli yok."
        renderRowActions={(r) => <button type="button" title="Yönet" onClick={() => setSelId(r.id)}>Yönet</button>}
      />
      {sel && (
        <div className="card" style={{ marginTop: '1rem', padding: '1rem' }}>
          <strong>{sel.username}</strong>
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', margin: '0.6rem 0' }}>
            <button type="button" onClick={() => run(() => apiClient.put(`/api/platform/users/${sel.id}`, { active: !sel.active }), 'Durum güncellendi.')}>{sel.active ? 'Pasifleştir' : 'Aktifleştir'}</button>
            <select value={editRoleCode} onChange={(e) => setEditRoleCode(e.target.value)}>
              <option value="">Rol yok</option>
              {roles.map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}
            </select>
            <button type="button" onClick={() => run(() => apiClient.put(`/api/platform/users/${sel.id}`, { platformRoleCode: editRoleCode }), 'Rol güncellendi.')}>Rolü Kaydet</button>
            <input type="password" placeholder="Yeni parola" autoComplete="new-password" value={newPw} onChange={(e) => setNewPw(e.target.value)} />
            <button type="button" disabled={!newPw} onClick={async () => { if (await run(() => apiClient.post(`/api/platform/users/${sel.id}/reset-password`, { password: newPw }), 'Parola sıfırlandı.')) setNewPw('') }}>Parolayı sıfırla</button>
          </div>
        </div>
      )}
    </div>
  )
}
