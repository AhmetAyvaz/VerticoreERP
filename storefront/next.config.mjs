/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §2 - tek Next.js uygulaması, tüm vitrinleri Host'a göre sunar. Store API adresi ortam değişkeninden gelir
 * (STORE_API_URL); tarayıcıya API adresi/anahtarı gömülmez, tüm API çağrıları sunucu tarafında yapılır.
 */
const securityHeaders = [
  { key: 'X-Content-Type-Options', value: 'nosniff' },
  { key: 'X-Frame-Options', value: 'DENY' },
  { key: 'Referrer-Policy', value: 'strict-origin-when-cross-origin' },
  { key: 'Permissions-Policy', value: 'camera=(), microphone=(), geolocation=()' },
]

export default {
  poweredByHeader: false,
  async headers() {
    return [{ source: '/:path*', headers: securityHeaders }]
  },
}
