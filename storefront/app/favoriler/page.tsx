import { redirect } from 'next/navigation'
import { FavoriteButton } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Favorilerim', robots: { index: false } }

export default async function FavoritesPage() {
  let items: { slug: string; name: string }[]
  try {
    items = await storeFetch('/cart/favorites')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  return (
    <>
      <h1>Favorilerim</h1>
      {items.length === 0 ? <p>Henüz favori ürününüz yok.</p> : (
        <ul>{items.map((i) => <li key={i.slug}><a href={`/urun/${i.slug}`}>{i.name}</a> <FavoriteButton slug={i.slug} initial /></li>)}</ul>
      )}
    </>
  )
}
