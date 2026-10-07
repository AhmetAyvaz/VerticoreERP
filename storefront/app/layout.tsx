import type { Metadata } from 'next'
import Link from 'next/link'
import type { ReactNode } from 'react'
import './globals.css'
import { Analytics } from '@/components/Analytics'
import { CartBadge, MotionRoot } from '@/components/Motion'
import { Category, StoreApiError, StoreConfig, sessionToken, storeFetch, storeHost } from '@/lib/api'

const FONTS: Record<string, string> = {
  INTER: 'Inter, system-ui, sans-serif',
  ROBOTO: 'Roboto, system-ui, sans-serif',
  OPEN_SANS: '"Open Sans", system-ui, sans-serif',
  LATO: 'Lato, system-ui, sans-serif',
  POPPINS: 'Poppins, system-ui, sans-serif',
  NUNITO: 'Nunito, system-ui, sans-serif',
  MONTSERRAT: 'Montserrat, system-ui, sans-serif',
  SOURCE_SANS: '"Source Sans 3", system-ui, sans-serif',
}
const COLOR = /^#[0-9A-Fa-f]{6}$/

async function loadConfig(): Promise<{ config?: StoreConfig; error?: StoreApiError }> {
  try {
    return { config: await storeFetch<StoreConfig>('/config') }
  } catch (e) {
    if (e instanceof StoreApiError) return { error: e }
    throw e
  }
}

export async function generateMetadata(): Promise<Metadata> {
  const { config } = await loadConfig()
  const host = await storeHost()
  return {
    metadataBase: /^[a-z0-9.-]+$/i.test(host) ? new URL(`https://${host}`) : undefined,
    title: { default: config?.name ?? 'Mağaza', template: `%s | ${config?.name ?? 'Mağaza'}` },
    robots: config?.test || config?.loginRequired ? { index: false, follow: false } : undefined,
  }
}

export default async function RootLayout({ children }: { children: ReactNode }) {
  const { config, error } = await loadConfig()

  if (!config) {
    return (
      <html lang="tr"><body><main className="wrap">
        <h1>{error?.status === 503 ? 'Mağaza şu anda hizmet vermiyor' : 'Mağaza bulunamadı'}</h1>
        <p>{error?.status === 503 ? 'Lütfen daha sonra tekrar deneyin.' : 'Bu adreste bir mağaza yok.'}</p>
      </main></body></html>
    )
  }
  if (config.maintenance) {
    return (
      <html lang="tr"><body><main className="wrap">
        <h1>{config.name}</h1>
        <p>Mağazamız kısa süreli bakımda. Lütfen birazdan tekrar deneyin.</p>
      </main></body></html>
    )
  }

  const signedIn = Boolean(await sessionToken())
  let categories: Category[] = []
  if (!config.loginRequired || signedIn) {
    categories = await storeFetch<Category[]>('/categories').catch(() => [])
  }
  // sepet rozeti: yalnız oturum açmışsa ve vitrin açıksa; hata sayfayı bozmaz
  const cartCount = signedIn ? await storeFetch<{ lines: unknown[] }>('/cart').then((c) => c.lines.length).catch(() => 0) : 0
  const t = config.theme
  const style = {
    '--primary': t.primaryColor && COLOR.test(t.primaryColor) ? t.primaryColor : '#1f6feb',
    '--secondary': t.secondaryColor && COLOR.test(t.secondaryColor) ? t.secondaryColor : '#6e7781',
    fontFamily: (t.font && FONTS[t.font]) || 'system-ui, sans-serif',
  } as React.CSSProperties
  const logo = t.logo?.startsWith('data:image/') ? t.logo : null

  return (
    <html lang="tr">
      <body style={style}>
        <noscript><style>{'[style*="opacity: 0"]{opacity:1!important;transform:none!important}'}</style></noscript>
        <MotionRoot>
          {config.test && <div className="banner">TEST MODU — gerçek sipariş/ödeme alınmaz.</div>}
          <header className="site">
            <div className="wrap">
              <Link href="/" className="brand">{logo && <img src={logo} alt="" />}{config.name}</Link>
              <nav>
                {categories.map((c) => <Link key={c.slug} href={`/kategori/${c.slug}`}>{c.name}</Link>)}
              </nav>
              {(!config.loginRequired || signedIn) && (
                <form action="/ara" method="get"><input name="q" placeholder="Ürün ara…" aria-label="Ürün ara" /><button type="submit">Ara</button></form>
              )}
              <div className="actions-nav">
                {signedIn ? <><Link href="/sepet" className="cart-link">Sepetim<CartBadge count={cartCount} /></Link><Link href="/hesap">Hesabım</Link></> : <><Link href="/giris">Giriş</Link>{config.type === 'B2C' ? <Link href="/kayit">Üye Ol</Link> : <Link href="/basvuru">Bayi Başvurusu</Link>}</>}
              </div>
            </div>
          </header>
          <main><div className="wrap">{children}</div></main>
          {config.analytics && <Analytics ids={config.analytics} />}
          {config.turnstileSiteKey && <div id="ts-config" data-key={config.turnstileSiteKey} hidden />}
          <footer className="site">
            <div className="wrap">
              <div className="foot-brand"><strong>{config.name}</strong><span>© {new Date().getFullYear()} Tüm hakları saklıdır.</span></div>
              {config.pages.filter((p) => p.footer).length > 0 && (
                <div className="foot-links"><b>Kurumsal</b>{config.pages.filter((p) => p.footer).map((p) => <Link key={p.slug} href={`/sayfa/${p.slug}`}>{p.title}</Link>)}</div>
              )}
              <div className="foot-links"><b>Hesabım</b>{signedIn ? <><Link href="/siparislerim">Siparişlerim</Link><Link href="/hesap">Hesabım</Link></> : <><Link href="/giris">Giriş</Link>{config.type === 'B2C' ? <Link href="/kayit">Üye Ol</Link> : <Link href="/basvuru">Bayi Başvurusu</Link>}</>}</div>
            </div>
          </footer>
        </MotionRoot>
      </body>
    </html>
  )
}
