import { redirect } from 'next/navigation'
import { ApprovalActions } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Sipariş onayları', robots: { index: false } }

type Approval = { id: number; requester: string; status: string; total: number; decisionNote?: string; orderNo?: string; createdAt: string; lines: { name: string; quantity: number }[] }
type Me = { dealerRole?: string }
const STATUS: Record<string, string> = { PENDING: 'Onay bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi' }

export default async function ApprovalsPage() {
  let list: Approval[]
  let me: Me
  try {
    list = await storeFetch<Approval[]>('/approvals')
    me = await storeFetch<Me>('/account/me')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) return (<><h1>Onaylar</h1><p className="error" role="alert">{e.message}</p></>)
    throw e
  }
  return (
    <>
      <h1>Sipariş onayları</h1>
      {list.length === 0 ? <p>Onay isteği yok.</p> : (
        <table>
          <thead><tr><th>Talep eden</th><th>Ürünler</th><th>Tutar</th><th>Durum</th><th></th></tr></thead>
          <tbody>
            {list.map((a) => (
              <tr key={a.id}>
                <td>{a.requester}</td>
                <td>{a.lines.map((l) => `${l.name} × ${l.quantity}`).join(', ')}</td>
                <td>{a.total.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}</td>
                <td>{STATUS[a.status] ?? a.status}{a.orderNo ? ` (${a.orderNo})` : ''}{a.decisionNote ? ` — ${a.decisionNote}` : ''}</td>
                <td>{a.status === 'PENDING' && me.dealerRole === 'ADMIN' && <ApprovalActions id={a.id} />}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
