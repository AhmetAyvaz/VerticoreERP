import { NextResponse } from 'next/server'
import { API_URL, storeHost } from '@/lib/api'

/**
 * bkz. Faz S / S5c - iyzico Checkout Form dönüşü (tarayıcı buraya POST ile yönlendirilir, form alanı `token`). Oturum çerezi cross-site POST'ta gelmez;
 * bu yüzden sonuç Store API'den jeton ile (iyzico'ya sorularak) doğrulanır ve müşteri 303 ile sonuç sayfasına gönderilir (yenileme çift işlem yapmaz).
 */
export async function POST(req: Request) {
  const token = String((await req.formData()).get('token') ?? '')
  const proto = req.headers.get('x-forwarded-proto') ?? new URL(req.url).protocol.replace(':', '')
  const host = req.headers.get('x-forwarded-host') ?? req.headers.get('host') ?? new URL(req.url).host
  const go = (q: string) => NextResponse.redirect(`${proto}://${host}/odeme/tamam?${q}`, 303)
  const res = await fetch(`${API_URL}/api/store/payments/iyzico/complete`, {
    method: 'POST',
    cache: 'no-store',
    headers: { 'Content-Type': 'application/json', 'X-Store-Host': await storeHost(), 'X-Store-Client-IP': req.headers.get('x-forwarded-for')?.split(',')[0]?.trim() ?? '' },
    body: JSON.stringify({ token }),
  })
  const body = await res.json().catch(() => ({}))
  if (!res.ok) return go(`hata=${encodeURIComponent(body.message ?? 'Ödeme doğrulanamadı.')}`)
  if (!body.ok) return go(`hata=${encodeURIComponent(body.message ?? 'Ödeme tamamlanamadı.')}`)
  return go(`no=${encodeURIComponent(body.orderNo)}&durum=${encodeURIComponent(body.status)}`)
}
