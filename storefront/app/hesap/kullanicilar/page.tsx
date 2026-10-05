import { redirect } from 'next/navigation'
import { UserLimitForm } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Bayi kullanıcıları', robots: { index: false } }

type User = { id: number; email: string; fullName?: string; dealerRole: string; status: string; totpEnabled: boolean; orderLimit?: number | null }
const ROLE: Record<string, string> = { ADMIN: 'Yönetici', ORDERER: 'Sipariş veren', VIEWER: 'Görüntüleyen' }

export default async function UsersPage() {
  let users: User[]
  try {
    users = await storeFetch<User[]>('/account/users')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) return (<><h1>Kullanıcılar</h1><p className="error" role="alert">{e.message}</p></>)
    throw e
  }
  return (
    <>
      <h1>Bayi kullanıcıları</h1>
      <p>Sipariş verenlere bir sipariş limiti tanımlarsanız, limiti aşan siparişler <a href="/onaylar">onayınıza</a> düşer.</p>
      <table>
        <thead><tr><th>Kullanıcı</th><th>Rol</th><th>Durum</th><th>2FA</th><th>Sipariş limiti (TL)</th></tr></thead>
        <tbody>
          {users.map((u) => (
            <tr key={u.id}>
              <td>{u.fullName} <small>{u.email}</small></td>
              <td>{ROLE[u.dealerRole] ?? u.dealerRole}</td>
              <td>{u.status}</td>
              <td>{u.totpEnabled ? 'Açık' : '-'}</td>
              <td>{u.dealerRole === 'ORDERER' ? <UserLimitForm id={u.id} limit={u.orderLimit} /> : '-'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}
