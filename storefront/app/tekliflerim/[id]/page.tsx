import { notFound, redirect } from 'next/navigation'
import { QuoteActions } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Teklif', robots: { index: false } }

type Quote = {
  id: number; status: string; note?: string
  requested: { name: string; quantity: number }[]
  offer?: { offerNumber: string; status: string; validUntil?: string; net: number; vat: number; total: number; currency: string; lines: { name: string; quantity: number; unitPrice: number; lineTotal: number }[] } | null
  messages: { author: string; body: string; createdAt: string }[]
}
const money = (n: number, c: string) => `${n.toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`

export default async function QuotePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params
  let q: Quote
  try {
    q = await storeFetch<Quote>(`/quotes/${encodeURIComponent(id)}`)
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) notFound()
    throw e
  }
  return (
    <>
      <h1>Teklif talebi #{q.id}</h1>
      <h2>İstenen ürünler</h2>
      <ul>{q.requested.map((l, i) => <li key={i}>{l.name} × {l.quantity}</li>)}</ul>
      {q.offer && (
        <>
          <h2>Teklif {q.offer.offerNumber}{q.offer.validUntil ? ` (geçerlilik: ${q.offer.validUntil})` : ''}</h2>
          <table>
            <thead><tr><th>Ürün</th><th>Miktar</th><th>Birim fiyat (KDV hariç)</th><th>Tutar</th></tr></thead>
            <tbody>{q.offer.lines.map((l, i) => <tr key={i}><td>{l.name}</td><td>{l.quantity}</td><td>{money(l.unitPrice, q.offer!.currency)}</td><td>{money(l.lineTotal, q.offer!.currency)}</td></tr>)}</tbody>
          </table>
          <p>Ara toplam: {money(q.offer.net, q.offer.currency)} · KDV: {money(q.offer.vat, q.offer.currency)} · <strong>Toplam: {money(q.offer.total, q.offer.currency)}</strong></p>
        </>
      )}
      <h2>Mesajlar</h2>
      <ul>{q.messages.map((m, i) => <li key={i}><strong>{m.author === 'STAFF' ? 'Firma' : 'Siz'}:</strong> {m.body}</li>)}</ul>
      {!['ACCEPTED', 'REJECTED'].includes(q.status) && <QuoteActions id={q.id} canAnswer={q.status === 'OFFERED' && q.offer?.status === 'SENT'} />}
      {q.status === 'ACCEPTED' && <p>Teklif kabul edildi; siparişiniz oluşturuldu.</p>}
    </>
  )
}
