import { redirect } from 'next/navigation'
import { CartLineControls, RequestQuoteForm } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'
import { Steps } from '@/components/Steps'
import { formatMoney } from '@/lib/format'

export const metadata = { title: 'Sepetim', robots: { index: false } }

type Line = { slug: string; name: string; quantity: number; unitNet?: number; lineGross?: number; issue?: string }
type Cart = { lines: Line[]; net: number; vat: number; gross: number; currency: string; warnings: string[]; checkoutAllowed: boolean }

const money = (n: number | undefined, c: string) => (n == null ? '-' : formatMoney(n, c))

export default async function CartPage() {
  let cart: Cart
  let type: 'B2B' | 'B2C'
  try {
    ;[cart, { type }] = await Promise.all([storeFetch<Cart>('/cart'), storeFetch<{ type: 'B2B' | 'B2C' }>('/config')])
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  if (cart.lines.length === 0) return (<><h1>Sepetim</h1><p>Sepetiniz boş.</p><p><a href="/">Alışverişe başla</a></p></>)
  return (
    <>
      <Steps current={1} />
      <h1>Sepetim</h1>
      {cart.warnings.map((w) => <p key={w} className="error" role="alert">{w}</p>)}
      <div className="table-scroll"><table className="stack">
        <thead><tr><th>Ürün</th><th>Miktar</th><th>Birim (KDV hariç)</th><th>Tutar (KDV dahil)</th></tr></thead>
        <tbody>
          {cart.lines.map((l) => (
            <tr key={l.slug}>
              <td data-label="Ürün"><a href={`/urun/${l.slug}`}>{l.name}</a>{l.issue && <div className="error">{l.issue}</div>}</td>
              <td data-label="Miktar"><CartLineControls slug={l.slug} quantity={l.quantity} /></td>
              <td data-label="Birim (KDV hariç)">{money(l.unitNet, cart.currency)}</td>
              <td data-label="Tutar (KDV dahil)">{money(l.lineGross, cart.currency)}</td>
            </tr>
          ))}
        </tbody>
      </table></div>
      <div className="summary">
        <p><span>Ara toplam</span><span>{money(cart.net, cart.currency)}</span></p>
        <p><span>KDV</span><span>{money(cart.vat, cart.currency)}</span></p>
        <p><strong>Genel toplam</strong><strong>{money(cart.gross, cart.currency)}</strong></p>
      </div>
      <div className="actions">
        {cart.checkoutAllowed && <a className="btn" href="/odeme">Ödemeye geç</a>}
        <a className="btn secondary" href="/">Alışverişe devam et</a>
      </div>
      {type === 'B2B' && <RequestQuoteForm />}
    </>
  )
}
