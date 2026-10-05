import type { MetadataRoute } from 'next'
import { Sitemap, storeFetch, storeHost } from '@/lib/api'

/** bkz. Faz S / S4d - yalnız yayındaki ürün/kategori/sayfa adresleri; indekslenebilir değilse boş. */
export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  const map = await storeFetch<Sitemap>('/sitemap').catch(() => null)
  if (!map?.indexable) return []
  const base = `https://${await storeHost()}`
  return [
    { url: `${base}/` },
    ...map.categories.map((s) => ({ url: `${base}/kategori/${s}` })),
    ...map.products.map((s) => ({ url: `${base}/urun/${s}` })),
    ...map.pages.map((s) => ({ url: `${base}/sayfa/${s}` })),
  ]
}
