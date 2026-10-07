import { NextResponse } from 'next/server'
import { API_URL, SESSION_COOKIE, storeHost } from '@/lib/api'

/**
 * bkz. Faz S / S4c - tarayıcı formlarının tek POST geçidi. Yalnız izin listesindeki Store API uçlarına iletir; oturum jetonu HİÇBİR ZAMAN tarayıcıya
 * gitmez: giriş yanıtındaki jeton httpOnly + sameSite=lax (+ https'te secure) çerezine yazılır. Başka kaynaktan gelen istekler reddedilir (CSRF).
 */
const ALLOWED = new Set([
  'auth/register', 'auth/login', 'auth/google', 'auth/forgot-password', 'auth/reset-password', 'auth/accept-invite', 'auth/verify-email',
  'auth/logout', 'applications', 'cart/add', 'cart/update', 'cart/remove', 'addresses', 'checkout', 'checkout/card', 'checkout/quote', 'cart/bulk', 'cart/reorder', 'cart/favorite', 'account/totp/begin', 'account/consents', 'account/totp/confirm', 'reviews', 'stock-alert', 'approvals/approve', 'approvals/reject', 'account/users', 'account/users/limit', 'account/users/role', 'account/users/status', 'quotes', 'quotes/accept', 'quotes/reject', 'quotes/counter', 'orders/cancel', 'orders/address', 'orders/return',
])

export async function POST(req: Request, ctx: { params: Promise<{ path: string[] }> }) {
  const { path } = await ctx.params
  const target = path.join('/')
  if (!ALLOWED.has(target)) return NextResponse.json({ message: 'Bulunamadı.' }, { status: 404 })

  const origin = req.headers.get('origin')
  const host = req.headers.get('x-forwarded-host') ?? req.headers.get('host')
  if (origin && host && new URL(origin).host !== host) return NextResponse.json({ message: 'Geçersiz istek kaynağı.' }, { status: 403 })

  // Turnstile jetonu form gövdesinden alınıp başlığa taşınır (gövdede kalmaz)
  let bodyText = await req.text()
  let captcha = ''
  if (['auth/register', 'auth/login', 'auth/forgot-password'].includes(target)) {
    try { const o = JSON.parse(bodyText); captcha = String(o.captcha ?? ''); delete o.captcha; bodyText = JSON.stringify(o) } catch { /* geçersiz gövde backend'de reddedilir */ }
  }
  const token = req.headers.get('cookie')?.match(new RegExp(`${SESSION_COOKIE}=([^;]+)`))?.[1]
  // sepet işlemleri tek POST geçidinden ilgili REST uçlarına çevrilir
  const raw = target.startsWith('cart/') || target.startsWith('orders/') || target.startsWith('quotes') || target === 'reviews' || target === 'stock-alert' || target.startsWith('approvals/') || target.startsWith('account/users') ? bodyText : null
  const cartBody = raw ? JSON.parse(raw) : {}
  const slug = encodeURIComponent(String(cartBody.slug ?? ''))
  const [url, method] = target === 'cart/add' ? ['cart/items', 'POST'] : target === 'cart/update' ? [`cart/items/${slug}`, 'PUT'] : target === 'cart/remove' ? [`cart/items/${slug}`, 'DELETE'] : target === 'cart/reorder' ? [`cart/reorder/${encodeURIComponent(String(cartBody.orderNo ?? ''))}`, 'POST'] : target === 'cart/favorite' ? [`cart/favorites/${slug}`, cartBody.on === false ? 'DELETE' : 'PUT'] : target.startsWith('approvals/') ? [`approvals/${encodeURIComponent(String(cartBody.id ?? ''))}/${target.slice(10)}`, 'POST'] : target === 'account/consents' ? ['account/consents', 'PUT'] : target.startsWith('account/users/') ? [`account/users/${encodeURIComponent(String(cartBody.id ?? ''))}/${target.slice(14)}`, 'PUT'] : target === 'reviews' ? [`products/${slug}/reviews`, 'POST'] : target === 'stock-alert' ? [`products/${slug}/stock-alert`, cartBody.on === false ? 'DELETE' : 'PUT'] : target.startsWith('quotes/') ? [`quotes/${encodeURIComponent(String(cartBody.id ?? ''))}/${target.slice(7)}`, 'POST'] : target.startsWith('orders/') ? [`orders/${encodeURIComponent(String(cartBody.orderNo ?? ''))}/${target.slice(7)}`, 'POST'] : [target, 'POST']
  const res = await fetch(`${API_URL}/api/store/${url}`, {
    method,
    cache: 'no-store',
    headers: {
      'Content-Type': 'application/json',
      ...(captcha ? { 'X-Captcha-Token': captcha } : {}),
      'X-Store-Host': await storeHost(),
      'X-Store-Client-IP': req.headers.get('x-forwarded-for')?.split(',')[0]?.trim() ?? '',
      ...(token ? { Authorization: `Bearer ${decodeURIComponent(token)}` } : {}),
    },
    body: method === 'DELETE' ? undefined : raw ?? bodyText,
  })
  const body = await res.json().catch(() => ({}))
  const out = NextResponse.json(target === 'auth/login' || target === 'auth/google' ? { ok: res.ok, ...(res.ok ? {} : body) } : body, { status: res.status })

  if (res.ok && (target === 'auth/login' || target === 'auth/google') && body.token) {
    out.cookies.set(SESSION_COOKIE, body.token, {
      httpOnly: true,
      sameSite: 'lax',
      secure: (req.headers.get('x-forwarded-proto') ?? new URL(req.url).protocol.replace(':', '')) === 'https',
      path: '/',
      expires: new Date(body.expiresAt),
    })
  }
  if (target === 'auth/logout') out.cookies.delete(SESSION_COOKIE)
  return out
}
