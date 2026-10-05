import { redirect } from 'next/navigation'
import { ProductPage, StoreApiError, storeFetch } from '@/lib/api'
import { Facets, ProductGrid } from './ProductGrid'

/** bkz. Faz S / S4c - ana sayfa / kategori / arama için ortak ürün listesi (süzgeç + sayfalama). Bayi portalında oturumsuz erişim girişe yönlendirir. */
export async function Listing({ basePath, category, q, attrs, page }: { basePath: string; category?: string; q?: string; attrs: string[]; page: number }) {
  const params = new URLSearchParams({ page: String(page), size: '24' })
  if (category) params.set('category', category)
  if (q) params.set('q', q)
  attrs.forEach((a) => params.append('attr', a))
  let data: ProductPage
  try {
    data = await storeFetch<ProductPage>(`/products?${params.toString()}`)
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  const query: Record<string, string> = {}
  if (q) query.q = q
  return (
    <div className="layout">
      <Facets data={data} basePath={basePath} query={query} attrs={attrs} />
      <section><ProductGrid data={data} basePath={basePath} query={{ ...query, ...Object.fromEntries(attrs.length ? [] : []) }} /></section>
    </div>
  )
}

export function asArray(v: string | string[] | undefined): string[] {
  return v === undefined ? [] : Array.isArray(v) ? v : [v]
}
