import type { Metadata } from 'next'
import Link from 'next/link'
import { notFound, redirect } from 'next/navigation'
import { AddToCartButton, FavoriteButton, ReviewForm, StockAlertButton } from '@/components/Forms'
import { ProductCard, StockBadge } from '@/components/ProductGrid'
import { Product, StoreApiError, imageUrl, money, sessionToken, storeFetch } from '@/lib/api'

async function load(slug: string): Promise<Product> {
  try {
    return await storeFetch<Product>(`/products/${encodeURIComponent(slug)}`)
  } catch (e) {
    if (e instanceof StoreApiError) {
      if (e.status === 401) redirect('/giris')
      if (e.status === 404) notFound()
    }
    throw e
  }
}

export async function generateMetadata({ params }: { params: Promise<{ slug: string }> }): Promise<Metadata> {
  const p = await load((await params).slug)
  const raw = p as Product & { seoTitle?: string; seoDescription?: string }
  return { title: raw.seoTitle || p.name, description: raw.seoDescription || p.shortDescription, alternates: { canonical: `/urun/${p.slug}` } }
}

/** schema.org Product (JSON-LD). '<' kaçışlanır: içerikteki '</script>' etiketi sayfayı bozamaz. */
function jsonLd(p: Product): string {
  const data: Record<string, unknown> = { '@context': 'https://schema.org', '@type': 'Product', name: p.name, sku: p.sku, description: p.shortDescription }
  if (p.reviews && p.reviews.count > 0) data.aggregateRating = { '@type': 'AggregateRating', ratingValue: p.reviews.average, reviewCount: p.reviews.count }
  if (p.price != null) {
    data.offers = {
      '@type': 'Offer',
      price: p.price.toFixed(2),
      priceCurrency: p.currency ?? 'TRY',
      availability: p.stock === 'OUT_OF_STOCK' ? 'https://schema.org/OutOfStock' : 'https://schema.org/InStock',
    }
  }
  return JSON.stringify(data).replace(/</g, '\\u003c')
}

export default async function ProductPage({ params }: { params: Promise<{ slug: string }> }) {
  const p = await load((await params).slug)
  // oturum açmış üyede favori durumu (anonim ziyaretçide düğme gösterilmez)
  const favorite = (await sessionToken()) ? (await storeFetch<{ slug: string }[]>("/cart/favorites").catch(() => [])).some((f) => f.slug === p.slug) : null
  return (
    <>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd(p) }} />
      <div className="detail">
        <div className="card"><div className="img">{p.hasImage ? <img src={imageUrl(p.slug)} alt={p.name} /> : <span>Görsel yok</span>}</div></div>
        <div>
          <h1>{p.name}</h1>
          {p.sku && <p className="badge">Stok kodu: {p.sku}</p>}
          <p className="price" style={{ fontSize: '1.5rem' }}>{money(p)}</p>
          <StockBadge p={p} />
          <div className="actions">
            {p.purchasable && <AddToCartButton slug={p.slug} step={p.quantityStep ?? 1} min={p.minQuantity ?? 1} />}
            {favorite !== null && p.stock === 'OUT_OF_STOCK' && !p.purchasable && <StockAlertButton slug={p.slug} />}
            {favorite !== null && <FavoriteButton slug={p.slug} initial={favorite} />}
          </div>
          {p.minQuantity ? <p className="badge">Asgari sipariş: {p.minQuantity}</p> : null}
          {p.quantityStep ? <p className="badge">Adet adımı: {p.quantityStep}</p> : null}
          {p.description && <pre className="text">{p.description}</pre>}
          {p.attributes && p.attributes.length > 0 && (
            <table className="attrs"><tbody>{p.attributes.map((a) => <tr key={a.name}><td>{a.name}</td><td>{a.value}</td></tr>)}</tbody></table>
          )}
          {p.variants && p.variants.length > 0 && (
            <>
              <h3>Diğer seçenekler</h3>
              <ul>{p.variants.map((v) => <li key={v.slug}><Link href={`/urun/${v.slug}`}>{v.name}</Link> — {v.attributes?.map((a) => `${a.name}: ${a.value}`).join(', ')} — {money(v)}</li>)}</ul>
            </>
          )}
          {p.reviews && (
            <section>
              <h3>Yorumlar{p.reviews.count > 0 ? ` (${p.reviews.average} / 5 · ${p.reviews.count} yorum)` : ''}</h3>
              {p.reviews.items.map((r, i) => <article key={i}><strong>{'★'.repeat(r.rating)}</strong> {r.title} <small>— {r.author}</small><p>{r.body}</p></article>)}
              {favorite !== null && <ReviewForm slug={p.slug} />}
            </section>
          )}
        </div>
      </div>
      {p.alsoBought && p.alsoBought.length > 0 && (
        <>
          <h2>Birlikte alınanlar</h2>
          <div className="grid">{p.alsoBought.map((r) => <ProductCard key={r.slug} p={r} />)}</div>
        </>
      )}
      {p.related && p.related.length > 0 && (
        <>
          <h2>İlginizi çekebilecek ürünler</h2>
          <div className="grid">{p.related.map((r) => <ProductCard key={r.slug} p={r} />)}</div>
        </>
      )}
    </>
  )
}
