import { redirect } from 'next/navigation'
import { CheckoutForm, SavedAddress } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'
import { Steps } from '@/components/Steps'
import { formatMoney } from '@/lib/format'

export const metadata = { title: 'Ödeme', robots: { index: false } }

type Cart = { lines: unknown[]; net: number; vat: number; gross: number; currency: string; warnings: string[]; checkoutAllowed: boolean }
type Config = { type: 'B2B' | 'B2C' }

const CARD = { value: 'CREDIT_CARD', label: 'Kredi / banka kartı (iyzico güvencesiyle)' }
const B2C = [CARD, { value: 'BANK_TRANSFER', label: 'Havale / EFT' }]
const B2B = [{ value: 'ON_ACCOUNT', label: 'Cari hesaba (vadeli)' }, { value: 'CHEQUE_NOTE', label: 'Çek / senet (vadeli)' }, CARD, { value: 'BANK_TRANSFER', label: 'Havale / EFT' }]

export default async function CheckoutPage() {
  try {
    const [cart, cfg, addresses] = await Promise.all([storeFetch<Cart>('/cart'), storeFetch<Config>('/config'), storeFetch<SavedAddress[]>('/addresses')])
    if (cart.lines.length === 0 || !cart.checkoutAllowed) redirect('/sepet')
    return (
      <>
        <Steps current={2} />
        <h1>Ödeme</h1>
        <p><strong>Sepet toplamı: {formatMoney(cart.gross, cart.currency)}</strong></p>
        <CheckoutForm addresses={addresses} methods={cfg.type === 'B2B' ? B2B : B2C} />
      </>
    )
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
}
