import { Users } from 'lucide-react'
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
  memberships: Membership[]
}
interface CompanyLite { id: number; name: string }

const ROLES = ['ADMIN', 'MANAGER', 'MUHASEBECI', 'SATIS_PERSONELI', 'DEPO_SORUMLUSU', 'KASIYER', 'SOFOR_SAHA_SATIS']
const errText = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'İşlem başarısız.'

/** Platform paneli: tüm kullanıcılar, şirket üyelikleri/rolleri; şirketsiz (yalnız platform) kullanıcı tanımlama. */
export function PlatformUsersPage() {
  const [rows, setRows] = useState<UserRow[]>([])
  const [companies, setCompanies] = useState<CompanyLite[]>([])
  const [selId, setSelId] = useState<number | null>(null)
  const [msg, setMsg] = useState<string | null>(null)
  const [form, setForm] = useState({ username: '', fullName: '', password: '', kind: 'company', companyId: '', role: 'MANAGER', platformAdmin: false })
  const [member, setMember] = useState({ companyId: '', role: 'MANAGER' })
  const [newPw, setNewPw] = useState('')

  const load = useCallback(() => {
    apiClient.get<UserRow[]>('/api/platform/users').then((r) => setRows(r.data))
  }, [])
  useEffect(() => {
    load()
    apiClient.get<CompanyLite[]>('/api/platform/companies').then((r) => setCompanies(r.data))
  }, [load])

  const sel = rows.find((u) => u.id === selId) ?? null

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
          platformAdmin: form.platformAdmin,
          platformOnly: form.kind === 'platform',
          companyId: form.kind === 'company' ? Number(form.companyId) : null,
          role: form.kind === 'company' ? form.role : null,
        }),
      'Kullanıcı oluşturuldu.',
    )
    if (ok) setForm({ ...form, username: '', fullName: '', password: '' })
  }

  const columns: ColumnDef<UserRow>[] = [
    { key: 'u', header: 'Kullanıcı', accessor: (r) => r.username, filterType: 'text', searchable: true, width: '160px' },
    { key: 'n', header: 'Ad Soyad', accessor: (r) => r.fullName ?? '', filterType: 'text', searchable: true },
    {
      key: 'm',
      header: 'Şirketler',
      accessor: (r) => r.memberships.map((m) => `${m.companyName} (${m.role})`).join(', ') || (r.platformOnly ? 'Şirketsiz' : '-'),
      filterType: 'text',
      searchable: true,
    },
    { key: 'p', header: 'Platform', accessor: (r) => (r.platformOnly ? 'Yalnız platform' : r.platformAdmin ? 'Evet' : ''), filterType: 'text', width: '130px' },
    { key: 't', header: '2FA', accessor: (r) => (r.totpEnabled ? 'Açık' : 'Kapalı'), filterType: 'text', width: '80px' },
    { key: 'a', header: 'Durum', accessor: (r) => (r.active ? 'Aktif' : 'Pasif'), filterType: 'text', width: '80px' },
  ]

  return (
    <div className="page">
      <PageHeader breadcrumb={['Platform', 'Kullanıcılar']} title="Kullanıcılar" subtitle="Tüm şirketlerin kullanıcıları, üyelikleri ve platform yetkisi" badge={{ icon: Users, text: `${rows.length} kullanıcı` }} />
      {msg && <p className="lx-notice">{msg}</p>}
      <div className="card" style={{ marginBottom: '1rem', padding: '1rem' }}>
        <strong>Yeni kullanıcı</strong>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.6rem', alignItems: 'center' }}>
          <input placeholder="Kullanıcı adı" value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} />
          <input placeholder="Ad Soyad" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
          <input type="password" placeholder="Parola" autoComplete="new-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
          <select value={form.kind} onChange={(e) => setForm({ ...form, kind: e.target.value })}>
            <option value="company">Şirkete üye</option>
            <option value="platform">Şirketsiz (yalnız platform)</option>
          </select>
          {form.kind === 'company' && (
            <>
              <select value={form.companyId} onChange={(e) => setForm({ ...form, companyId: e.target.value })}>
                <option value="">Şirket seçin</option>
                {companies.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
              <select value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value })}>
                {ROLES.map((r) => <option key={r}>{r}</option>)}
              </select>
            </>
          )}
          <label>
            <input type="checkbox" checked={form.platformAdmin || form.kind === 'platform'} disabled={form.kind === 'platform'} onChange={(e) => setForm({ ...form, platformAdmin: e.target.checked })} /> Platform yöneticisi
          </label>
          <button type="button" onClick={create} disabled={!form.username || !form.password || (form.kind === 'company' && !form.companyId)}>Oluştur</button>
        </div>
      </div>
      <DataTable
        columns={columns}
        rows={rows}
        getRowId={(r) => r.id}
        renderRowActions={(r) => <button type="button" onClick={() => setSelId(r.id)}>Yönet</button>}
      />
      {sel && (
        <div className="card" style={{ marginTop: '1rem', padding: '1rem' }}>
          <strong>{sel.username}</strong>
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', margin: '0.6rem 0' }}>
            <button type="button" onClick={() => run(() => apiClient.put(`/api/platform/users/${sel.id}`, { active: !sel.active }), 'Durum güncellendi.')}>{sel.active ? 'Pasifleştir' : 'Aktifleştir'}</button>
            {!sel.platformOnly && (
              <button type="button" onClick={() => run(() => apiClient.put(`/api/platform/users/${sel.id}`, { platformAdmin: !sel.platformAdmin }), 'Platform yetkisi güncellendi.')}>{sel.platformAdmin ? 'Platform yetkisini al' : 'Platform yöneticisi yap'}</button>
            )}
            <input type="password" placeholder="Yeni parola" autoComplete="new-password" value={newPw} onChange={(e) => setNewPw(e.target.value)} />
            <button type="button" disabled={!newPw} onClick={async () => { if (await run(() => apiClient.post(`/api/platform/users/${sel.id}/reset-password`, { password: newPw }), 'Parola sıfırlandı.')) setNewPw('') }}>Parolayı sıfırla</button>
          </div>
          <ul style={{ margin: 0, paddingLeft: '1.1rem' }}>
            {sel.memberships.map((m) => (
              <li key={m.companyId}>
                {m.companyName} — {m.role}{' '}
                <button type="button" onClick={() => run(() => apiClient.delete(`/api/platform/users/${sel.id}/memberships/${m.companyId}`), 'Üyelik kaldırıldı.')}>Kaldır</button>
              </li>
            ))}
          </ul>
          <div style={{ display: 'flex', gap: '0.5rem', marginTop: '0.6rem' }}>
            <select value={member.companyId} onChange={(e) => setMember({ ...member, companyId: e.target.value })}>
              <option value="">Şirket ekle…</option>
              {companies.filter((c) => !sel.memberships.some((m) => m.companyId === c.id)).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
            <select value={member.role} onChange={(e) => setMember({ ...member, role: e.target.value })}>
              {ROLES.map((r) => <option key={r}>{r}</option>)}
            </select>
            <button type="button" disabled={!member.companyId} onClick={() => run(() => apiClient.post(`/api/platform/users/${sel.id}/memberships`, { companyId: Number(member.companyId), role: member.role }), 'Üyelik eklendi.')}>Üyelik ekle</button>
          </div>
        </div>
      )}
    </div>
  )
}
