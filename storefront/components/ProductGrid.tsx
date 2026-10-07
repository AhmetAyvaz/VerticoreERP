import Link from 'next/link'
import { RevealItem } from './Motion'
import { Product, ProductPage, imageUrl, money } from '@/lib/api'

const STOCK = { IN_STOCK: ['Stokta', 'in'], LOW: ['Son birkaç adet', 'low'], OUT_OF_STOCK: ['Tükendi', 'out'] } as const

export function StockBadge({ p }: { p: Product }) {
  if (p.stockQuantity != null) return <span className="badge">Stok: {p.stockQuantity}</span>
  if (!p.stock) return null
  const [label, cls] = STOCK[p.stock]
  return <span className={`badge ${cls}`}>{label}{p.stock === 'OUT_OF_STOCK' && p.preorderLeadDays ? ` · ön sipariş (${p.preorderLeadDays} gün)` : ''}</span>
}

export function ProductCard({ p }: { p: Product }) {
  return (
    <div className="card">
      <Link href={`/urun/${p.slug}`} className="img">{p.hasImage ? <img src={imageUrl(p.slug)} alt={p.name} loading="lazy" /> : <span>Görsel yok</span>}</Link>
      <div className="body">
        <Link href={`/urun/${p.slug}`}>{p.name}</Link>
        {p.shortDescription && <span className="badge">{p.shortDescription}</span>}
        <span className="price">{money(p)}</span>
        <StockBadge p={p} />
      </div>
    </div>
  )
}

export function ProductGrid({ data, basePath, query }: { data: ProductPage; basePath: string; query: Record<string, string> }) {
  const pages = Math.max(1, Math.ceil(data.total / data.size))
  const href = (n: number) => `${basePath}?${new URLSearchParams({ ...query, page: String(n) }).toString()}`
  if (data.items.length === 0) return <p>Ürün bulunamadı.</p>
  return (
    <>
      <div className="grid">{data.items.map((p, i) => <RevealItem key={p.slug} index={i}><ProductCard p={p} /></RevealItem>)}</div>
      {pages > 1 && (
        <div className="pager">
          {data.page > 1 && <Link href={href(data.page - 1)} className="btn secondary">‹ Önceki</Link>}
          <span>Sayfa {data.page} / {pages}</span>
          {data.page < pages && <Link href={href(data.page + 1)} className="btn secondary">Sonraki ›</Link>}
        </div>
      )}
    </>
  )
}

/** Özellik süzgeçleri (facet): seçili değer tıklanınca kalkar. */
export function Facets({ data, basePath, query, attrs }: { data: ProductPage; basePath: string; query: Record<string, string>; attrs: string[] }) {
  const entries = Object.entries(data.facets)
  if (entries.length === 0) return null
  const link = (next: string[]) => {
    const p = new URLSearchParams(query)
    next.forEach((a) => p.append('attr', a))
    return `${basePath}?${p.toString()}`
  }
  return (
    <aside>
      {entries.map(([name, values]) => (
        <div key={name}>
          <h4>{name}</h4>
          <ul>
            {Object.entries(values).map(([value, count]) => {
              const key = `${name}:${value}`
              const active = attrs.includes(key)
              return <li key={key}><Link href={link(active ? attrs.filter((x) => x !== key) : [...attrs, key])}>{active ? '✓ ' : ''}{value} ({count})</Link></li>
            })}
          </ul>
        </div>
      ))}
    </aside>
  )
}
