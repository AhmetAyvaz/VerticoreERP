import { API_URL, sessionToken, storeHost } from '@/lib/api'

/** bkz. Faz S / S4c - ürün görseli: Store API'den alınıp önbellek başlığıyla iletilir (görsel adresi vitrin alan adında kalır). */
export async function GET(_req: Request, ctx: { params: Promise<{ slug: string; index: string }> }) {
  const { slug, index } = await ctx.params
  if (!/^\d{1,2}$/.test(index)) return new Response('Bulunamadı', { status: 404 })
  const token = await sessionToken()
  const res = await fetch(`${API_URL}/api/store/products/${encodeURIComponent(slug)}/images/${index}`, {
    headers: { 'X-Store-Host': await storeHost(), ...(token ? { Authorization: `Bearer ${token}` } : {}) },
  })
  if (!res.ok) return new Response('Bulunamadı', { status: 404 })
  return new Response(res.body, {
    headers: {
      'Content-Type': res.headers.get('content-type') ?? 'image/jpeg',
      'X-Content-Type-Options': 'nosniff',
      'Cache-Control': token ? 'private, max-age=600' : 'public, max-age=3600',
    },
  })
}
