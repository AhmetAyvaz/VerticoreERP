import { notFound, redirect } from 'next/navigation'
import { CancelOrderButton, ChangeAddressForm, ReorderButton, ReturnRequestForm, SavedAddress } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'
import { formatMoney } from '@/lib/format'

export const metadata = { title: 'Sipariş detayı', robots: { index: false } }

type Line = { name: string; quantity: number; unitNet: number; lineNet: number; lineVat: number }
type Detail = {
  summary: { orderNo: string; statusText: string; paymentMethod: string; net: number; vat: number; shippingFee: number; total: number; currency: string }
  deliveryMethod: string
  lines: Line[]
  shipTo?: { fullName: string; addressLine: string; district: string; city: string } | null
  cancellable?: boolean
  payBy?: string | null
  transferAccounts?: { bankName?: string; accountName?: string; iban: string; currency?: string; reference: string }[]
  returnStatus?: string | null
  returnable?: boolean
  shipment?: { carrier: string; trackingNo?: string | null; trackingUrl?: string | null; status: string } | null
}

const METHODS: Record<string, string> = { CREDIT_CARD: 'Kredi / banka kartı', BANK_TRANSFER: 'Havale / EFT', COD: 'Kapıda ödeme', ON_ACCOUNT: 'Cari hesap' }
const money = formatMoney

export default async function OrderPage({ params }: { params: Promise<{ no: string }> }) {
  const { no } = await params
  let d: Detail
  let addresses: SavedAddress[] = []
  try {
    d = await storeFetch<Detail>(`/orders/${encodeURIComponent(no)}`)
    if (d.cancellable && d.deliveryMethod === 'SHIPMENT') addresses = await storeFetch<SavedAddress[]>('/addresses')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    if (e instanceof StoreApiError) notFound()
    throw e
  }
  const s = d.summary
  return (
    <>
      <h1>Sipariş {s.orderNo}</h1>
      <p>Durum: <strong>{s.statusText}</strong> · Ödeme: {METHODS[s.paymentMethod] ?? s.paymentMethod}</p>
      <p>Teslimat: {d.deliveryMethod === 'PICKUP' ? 'Mağazadan teslim' : d.shipTo ? `${d.shipTo.fullName}, ${d.shipTo.addressLine}, ${d.shipTo.district}/${d.shipTo.city}` : 'Kargo'}</p>
      {d.shipment && (
        <p>
          Kargo: {d.shipment.carrier} · {d.shipment.status === 'DELIVERED' ? 'Teslim edildi' : d.shipment.status === 'RETURNED' ? 'İade döndü' : 'Yolda'}
          {d.shipment.trackingNo && <> · Takip no: {d.shipment.trackingUrl ? <a href={d.shipment.trackingUrl} rel="noopener noreferrer">{d.shipment.trackingNo}</a> : d.shipment.trackingNo}</>}
        </p>
      )}
      {d.transferAccounts && d.transferAccounts.length > 0 && (
        <section>
          <h2>Havale / EFT bilgileri</h2>
          <p>Ödemenizi aşağıdaki hesaplardan birine yapın; <strong>açıklama kısmına yalnızca sipariş numaranızı ({s.orderNo}) yazın, başka bir şey eklemeyin</strong> (ödemeniz bu numarayla eşleştirilir). Ödemeniz hesaba geçtiğinde siparişiniz oluşturulur ve işleme alınır.{d.payBy ? <> Son ödeme zamanı: <strong>{new Date(d.payBy).toLocaleString('tr-TR')}</strong>; bu süre içinde ödeme alınmazsa sipariş iptal edilir.</> : null}</p>
          <ul>{d.transferAccounts.map((a) => <li key={a.iban}>{a.bankName} — {a.accountName} — <code>{a.iban}</code> ({a.currency})</li>)}</ul>
        </section>
      )}
      {s.paymentMethod === 'BANK_TRANSFER' && !d.transferAccounts?.length && d.cancellable && (
        <p className="error" role="alert">Havale bilgileri şu an görüntülenemiyor. Lütfen ödeme için mağaza ile iletişime geçin ve sipariş numaranızı ({s.orderNo}) iletin.</p>
      )}
      <table className="stack">
        <thead><tr><th>Ürün</th><th>Miktar</th><th>Birim (KDV hariç)</th><th>Tutar (KDV hariç)</th></tr></thead>
        <tbody>{d.lines?.map((l, i) => <tr key={i}><td data-label="Ürün">{l.name}</td><td data-label="Miktar">{l.quantity}</td><td data-label="Birim (KDV hariç)">{money(l.unitNet, s.currency)}</td><td data-label="Tutar (KDV hariç)">{money(l.lineNet, s.currency)}</td></tr>)}</tbody>
      </table>
      <p>Ara toplam: {money(s.net, s.currency)} · KDV: {money(s.vat, s.currency)}{s.shippingFee > 0 ? ` · Kargo: ${money(s.shippingFee, s.currency)}` : ''}</p>
      <p><strong>Genel toplam: {money(s.total, s.currency)}</strong></p>
      <div className="actions">
        <ReorderButton orderNo={s.orderNo} />
        {d.cancellable && <CancelOrderButton orderNo={s.orderNo} />}
      </div>
      {d.cancellable && addresses.length > 0 && <ChangeAddressForm orderNo={s.orderNo} addresses={addresses} />}
      {d.returnable && <ReturnRequestForm orderNo={s.orderNo} />}
      {d.returnStatus && <p>İade talebi durumu: <strong>{({ REQUESTED: 'İnceleniyor', APPROVED: 'Onaylandı — ürünü gönderin', REJECTED: 'Reddedildi', REFUNDED: 'Geri ödeme yapıldı' } as Record<string, string>)[d.returnStatus] ?? d.returnStatus}</strong></p>}
    </>
  )
}
