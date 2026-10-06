import { NextResponse } from 'next/server'
import { API_URL, SESSION_COOKIE, storeHost } from '@/lib/api'

/**
 * bkz. PROGRESS Faz T / T6a - bayi çek/senet fotoğrafı yükleme geçidi (multipart). Oturum jetonu çerezden alınıp Store API'ye iletilir; tarayıcıya hiçbir şey sızmaz.
 * Başka kaynaktan gelen istekler reddedilir (CSRF); boyut/tür doğrulaması backend'dedir.
 */
export async function POST(req: Request) {
  const origin = req.headers.get('origin')
  const host = req.headers.get('x-forwarded-host') ?? req.headers.get('host')
  if (origin && host && new URL(origin).host !== host) return NextResponse.json({ message: 'Geçersiz istek kaynağı.' }, { status: 403 })

  const token = req.headers.get('cookie')?.match(new RegExp(`${SESSION_COOKIE}=([^;]+)`))?.[1]
  const form = await req.formData()
  const res = await fetch(`${API_URL}/api/store/cheques/images`, {
    method: 'POST',
    cache: 'no-store',
    headers: {
      'X-Store-Host': await storeHost(),
      'X-Store-Client-IP': req.headers.get('x-forwarded-for')?.split(',')[0]?.trim() ?? '',
      ...(token ? { Authorization: `Bearer ${decodeURIComponent(token)}` } : {}),
    },
    body: form,
  })
  return NextResponse.json(await res.json().catch(() => ({})), { status: res.status })
}
