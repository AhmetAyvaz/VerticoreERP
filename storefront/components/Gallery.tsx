'use client'

import { useState } from 'react'

/** Ürün görselleri: büyük görsel + (birden çoksa) küçük resim şeridi. Görsel adresi vitrin alan adında kalır (/gorsel/<slug>/<n>). */
export function Gallery({ slug, name, count }: { slug: string; name: string; count: number }) {
  const [active, setActive] = useState(0)
  if (count < 1) return <div className="card"><div className="img"><span>Görsel yok</span></div></div>
  const src = (i: number) => `/gorsel/${encodeURIComponent(slug)}/${i}`
  return (
    <div className="gallery">
      <div className="card"><div className="img"><img src={src(active)} alt={name} /></div></div>
      {count > 1 && (
        <div className="thumbs" role="tablist" aria-label="Ürün görselleri">
          {Array.from({ length: Math.min(count, 12) }, (_, i) => (
            <button key={i} type="button" role="tab" aria-selected={i === active} aria-label={`${i + 1}. görsel`} className={i === active ? 'active' : ''} onClick={() => setActive(i)}>
              <img src={src(i)} alt="" loading="lazy" />
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
