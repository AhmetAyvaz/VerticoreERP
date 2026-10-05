import { redirect } from 'next/navigation'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Tekliflerim', robots: { index: false } }

const STATUS: Record<string, string> = { REQUESTED: 'Kurum inceliyor', OFFERED: 'Teklif geldi', COUNTERED: 'Karşı teklifiniz iletildi', ACCEPTED: 'Kabul edildi', REJECTED: 'Reddedildi' }

export default async function QuotesPage() {
  let quotes: { id: number; status: string; createdAt: string; note?: string }[]
  try {
    quotes = await storeFetch('/quotes')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) return (<><h1>Tekliflerim</h1><p className="error" role="alert">{e.message}</p></>)
    throw e
  }
  return (
    <>
      <h1>Tekliflerim</h1>
      {quotes.length === 0 ? <p>Henüz teklif talebiniz yok. Sepetinizden teklif isteyebilirsiniz.</p> : (
        <ul>{quotes.map((q) => <li key={q.id}><a href={`/tekliflerim/${q.id}`}>Talep #{q.id}</a> — {STATUS[q.status] ?? q.status} — {new Date(q.createdAt).toLocaleDateString('tr-TR')}</li>)}</ul>
      )}
    </>
  )
}
