import Link from 'next/link'
import { Listing, asArray } from '@/components/Listing'
import { Reveal } from '@/components/Motion'
import { Category, StoreConfig, storeFetch } from '@/lib/api'

type SP = Promise<{ page?: string; attr?: string | string[] }>

export default async function Home({ searchParams }: { searchParams: SP }) {
  const sp = await searchParams
  const attrs = asArray(sp.attr)
  const page = Number(sp.page) || 1
  // karşılama alanı yalnız süzgeçsiz ilk sayfada; veriler mevcut API'den (bayi portalında oturumsuz erişim Listing'de girişe yönlenir)
  const intro = page === 1 && attrs.length === 0
  const [config, categories] = intro
    ? await Promise.all([storeFetch<StoreConfig>('/config').catch(() => null), storeFetch<Category[]>('/categories').catch(() => [] as Category[])])
    : [null, [] as Category[]]
  const logo = config?.theme.logo?.startsWith('data:image/') ? config.theme.logo : null
  return (
    <>
      {config && (
        <Reveal>
          <section className="hero">
            {logo && <img src={logo} alt="" />}
            <h1>{config.name}</h1>
            <p>{config.type === 'B2B' ? 'Bayilerimize özel fiyat ve stok bilgisiyle sipariş verin; teklif ve cari hareketlerinizi tek yerden izleyin.' : 'İhtiyacınız olan ürünleri güvenle sipariş edin; stok durumunu anında görün.'}</p>
            <a className="btn light" href="#urunler">Ürünleri incele</a>
          </section>
        </Reveal>
      )}
      {categories.length > 0 && (
        <>
          <h2>Kategoriler</h2>
          <div className="cat-grid">
            {categories.map((c, i) => (
              <Reveal key={c.slug} delay={Math.min(i, 7) * 0.04}>
                <Link className="cat-card" href={`/kategori/${c.slug}`}><span className="dot" aria-hidden="true">{c.name.charAt(0).toLocaleUpperCase('tr-TR')}</span>{c.name}</Link>
              </Reveal>
            ))}
          </div>
        </>
      )}
      {intro && <h2 id="urunler">Öne çıkan ürünler</h2>}
      <Listing basePath="/" attrs={attrs} page={page} />
    </>
  )
}
