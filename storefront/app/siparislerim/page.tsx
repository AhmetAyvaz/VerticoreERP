import { redirect } from 'next/navigation'
import { StoreApiError, storeFetch } from '@/lib/api'
import { formatMoney } from '@/lib/format'

export const metadata = { title: 'Siparişlerim', robots: { index: false } }

type Summary = { orderNo: string; statusText: string; total: number; currency: string; createdAt: string }

export default async function OrdersPage() {
  let orders: Summary[]
  try {
    orders = await storeFetch<Summary[]>('/orders')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  return (
    <>
      <h1>Siparişlerim</h1>
      {orders.length === 0 ? <p>Henüz siparişiniz yok.</p> : (
        <table>
          <thead><tr><th>Sipariş no</th><th>Tarih</th><th>Durum</th><th>Tutar</th></tr></thead>
          <tbody>
            {orders.map((o) => (
              <tr key={o.orderNo}>
                <td><a href={`/siparislerim/${o.orderNo}`}>{o.orderNo}</a></td>
                <td>{new Date(o.createdAt).toLocaleString('tr-TR')}</td>
                <td>{o.statusText}</td>
                <td>{formatMoney(o.total, o.currency)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
