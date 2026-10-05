import { redirect } from 'next/navigation'
import { CartLineControls, RequestQuoteForm } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Sepetim', robots: { index: false } }

type Line = { slug: string; name: string; quantity: number; unitNet?: number; lineGross?: number; issue?: string }
type Cart = { lines: Line[]; net: number; vat: number; gross: number; currency: string; warnings: string[]; checkoutAllowed: boolean }

const money = (n: number | undefined, c: string) => (n == null ? '-' : `${n.toLocaleString('tr-TR', { minimumFractionDigits: 2 })} ${c}`)

export default async function CartPage() {
  let cart: Cart
  try {
    cart = await storeFetch<Cart>('/cart')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  if (cart.lines.length === 0) return (<><h1>Sepetim</h1><p>Sepetiniz boş.</p></>)
  return (
    <>
      <h1>Sepetim</h1>
      {cart.warnings.map((w) => <p key={w} className="error" role="alert">{w}</p>)}
      <table>
        <thead><tr><th>Ürün</th><th>Miktar</th><th>Birim (KDV hariç)</th><th>Tutar (KDV dahil)</th></tr></thead>
        <tbody>
          {cart.lines.map((l) => (
            <tr key={l.slug}>
              <td><a href={`/urun/${l.slug}`}>{l.name}</a>{l.issue && <div className="error">{l.issue}</div>}</td>
              <td><CartLineControls slug={l.slug} quantity={l.quantity} /></td>
              <td>{money(l.unitNet, cart.currency)}</td>
              <td>{money(l.lineGross, cart.currency)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>Ara toplam: {money(cart.net, cart.currency)} · KDV: {money(cart.vat, cart.currency)}</p>
      <p><strong>Genel toplam: {money(cart.gross, cart.currency)}</strong></p>
      {cart.checkoutAllowed && <p><a href="/odeme">Ödemeye geç</a></p>}
      {cart.lines.length > 0 && <RequestQuoteForm />}
    </>
  )
}
