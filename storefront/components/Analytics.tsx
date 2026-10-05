'use client'

import Script from 'next/script'
import { usePathname } from 'next/navigation'
import { useEffect, useState } from 'react'

/**
 * bkz. Faz S / S9b - çerez onayı + analitik. Betikler YALNIZ ziyaretçi onay verdikten sonra yüklenir; sepet/ödeme/hesap sayfalarında hiç yüklenmez (PCI: ödeme sayfasında 3. taraf
 * betik yok). Kimlikler sunucuda doğrulanır; burada ayrıca sıkı biçim kontrolü yapılır (betik enjeksiyonu engeli). Seçim tarayıcıda (localStorage) tutulur.
 */
type Ids = { ga4?: string | null; gtm?: string | null; pixel?: string | null }
const KEY = 'vs_cookie_consent'
const NO_TRACKING = /^\/(odeme|sepet|hesap|giris|kayit|finans|siparislerim|tekliflerim)/

export function Analytics({ ids }: { ids: Ids }) {
  const path = usePathname()
  const [consent, setConsent] = useState<'granted' | 'denied' | null | undefined>(undefined)
  useEffect(() => {
    try { setConsent((localStorage.getItem(KEY) as 'granted' | 'denied' | null) ?? null) } catch { setConsent(null) }
  }, [])
  const has = Boolean(ids.ga4 || ids.gtm || ids.pixel)
  if (!has || consent === undefined) return null
  const choose = (v: 'granted' | 'denied') => { try { localStorage.setItem(KEY, v) } catch { /* depolama kapalı: bu oturum için geçerli */ } setConsent(v) }
  const ga4 = ids.ga4 && /^G-[A-Z0-9]{4,15}$/.test(ids.ga4) ? ids.ga4 : null
  const gtm = ids.gtm && /^GTM-[A-Z0-9]{4,10}$/.test(ids.gtm) ? ids.gtm : null
  const pixel = ids.pixel && /^[0-9]{8,20}$/.test(ids.pixel) ? ids.pixel : null
  return (
    <>
      {consent === null && (
        <div className="banner" role="dialog" aria-label="Çerez tercihleri">
          Deneyiminizi ölçmek için analitik çerezler kullanabiliriz.{' '}
          <button type="button" onClick={() => choose('granted')}>Kabul et</button>{' '}
          <button type="button" onClick={() => choose('denied')}>Reddet</button>
        </div>
      )}
      {consent === 'granted' && !NO_TRACKING.test(path ?? '') && (
        <>
          {gtm && <Script id="gtm" strategy="afterInteractive">{`(function(w,d,s,l,i){w[l]=w[l]||[];w[l].push({'gtm.start':new Date().getTime(),event:'gtm.js'});var f=d.getElementsByTagName(s)[0],j=d.createElement(s);j.async=true;j.src='https://www.googletagmanager.com/gtm.js?id='+i;f.parentNode.insertBefore(j,f);})(window,document,'script','dataLayer','${gtm}');`}</Script>}
          {ga4 && <><Script src={`https://www.googletagmanager.com/gtag/js?id=${ga4}`} strategy="afterInteractive" /><Script id="ga4" strategy="afterInteractive">{`window.dataLayer=window.dataLayer||[];function gtag(){dataLayer.push(arguments);}gtag('js',new Date());gtag('config','${ga4}');`}</Script></>}
          {pixel && <Script id="pixel" strategy="afterInteractive">{`!function(f,b,e,v,n,t,s){if(f.fbq)return;n=f.fbq=function(){n.callMethod?n.callMethod.apply(n,arguments):n.queue.push(arguments)};if(!f._fbq)f._fbq=n;n.push=n;n.loaded=!0;n.version='2.0';n.queue=[];t=b.createElement(e);t.async=!0;t.src=v;s=b.getElementsByTagName(e)[0];s.parentNode.insertBefore(t,s)}(window,document,'script','https://connect.facebook.net/en_US/fbevents.js');fbq('init','${pixel}');fbq('track','PageView');`}</Script>}
        </>
      )}
    </>
  )
}
