import type { MetadataRoute } from 'next'
import { Sitemap, storeFetch, storeHost } from '@/lib/api'

/** bkz. Faz S / S4d - yalnız indekslenebilir (canlı B2C) vitrinde taramaya izin; hesap/giriş/API yolları her zaman kapalı. */
export default async function robots(): Promise<MetadataRoute.Robots> {
  const map = await storeFetch<Sitemap>('/sitemap').catch(() => null)
  if (!map?.indexable) return { rules: { userAgent: '*', disallow: '/' } }
  const host = await storeHost()
  return {
    rules: { userAgent: '*', allow: '/', disallow: ['/hesap', '/giris', '/kayit', '/api/', '/dogrula', '/sifre-sifirla', '/sifre-unuttum', '/davet', '/ara'] },
    sitemap: `https://${host}/sitemap.xml`,
  }
}
