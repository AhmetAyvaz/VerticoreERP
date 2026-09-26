import { Boxes } from 'lucide-react'
import { useEffect, useState, type ReactNode } from 'react'

const INTERVAL_MS = 5000

interface Slide {
  key: string
  title: string
  text: string
  points: string[]
  art: ReactNode
}

/** Slayt 1: büyüme — pano penceresi, yükselen çubuklar ve trend çizgisi. */
function GrowthArt() {
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <defs>
        <linearGradient id="g1a" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#ffffff" stopOpacity="0.22" />
          <stop offset="1" stopColor="#ffffff" stopOpacity="0.06" />
        </linearGradient>
        <linearGradient id="g1b" x1="0" y1="1" x2="0" y2="0">
          <stop offset="0" stopColor="#93c5fd" />
          <stop offset="1" stopColor="#ffffff" />
        </linearGradient>
      </defs>
      <circle cx="640" cy="120" r="150" fill="#ffffff" opacity="0.06" />
      <circle cx="120" cy="520" r="200" fill="#ffffff" opacity="0.05" />
      <rect x="150" y="150" width="500" height="330" rx="22" fill="url(#g1a)" stroke="#fff" strokeOpacity="0.35" />
      <circle cx="185" cy="182" r="6" fill="#fff" opacity="0.7" />
      <circle cx="207" cy="182" r="6" fill="#fff" opacity="0.5" />
      <circle cx="229" cy="182" r="6" fill="#fff" opacity="0.35" />
      {[0, 1, 2, 3, 4, 5].map((i) => {
        const h = 60 + i * 34
        return <rect key={i} x={205 + i * 62} y={440 - h} width="36" height={h} rx="8" fill="url(#g1b)" opacity={0.55 + i * 0.08} />
      })}
      <polyline points="205,380 267,352 329,362 391,318 453,296 515,254 577,214" fill="none" stroke="#fff" strokeWidth="4" strokeLinecap="round" strokeLinejoin="round" />
      <circle cx="577" cy="214" r="9" fill="#fff" />
      <circle cx="577" cy="214" r="18" fill="#fff" opacity="0.25" />
      <g transform="translate(470 120)">
        <rect width="190" height="56" rx="14" fill="#fff" />
        <text x="18" y="24" fontSize="12" fill="#64748b" fontFamily="inherit">Aylık ciro</text>
        <text x="18" y="45" fontSize="20" fontWeight="700" fill="#0f172a" fontFamily="inherit">▲ %24 büyüme</text>
      </g>
      <g transform="translate(120 404)">
        <rect width="170" height="52" rx="14" fill="#ffffff" />
        <text x="16" y="22" fontSize="12" fill="#64748b" fontFamily="inherit">Nakit akışı</text>
        <text x="16" y="42" fontSize="17" fontWeight="700" fill="#16a34a" fontFamily="inherit">Pozitif</text>
      </g>
    </svg>
  )
}

/** Slayt 2: iş ortağı — merkezde VertiCore, çevresinde birlikte çalışan ekipler. */
function PartnerArt() {
  const nodes = [
    { x: 190, y: 190, label: 'Muhasebe' },
    { x: 610, y: 190, label: 'Satış' },
    { x: 190, y: 430, label: 'Depo' },
    { x: 610, y: 430, label: 'Finans' },
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <circle cx="400" cy="310" r="250" fill="none" stroke="#fff" strokeOpacity="0.18" strokeDasharray="6 10" />
      <circle cx="400" cy="310" r="170" fill="none" stroke="#fff" strokeOpacity="0.22" />
      {nodes.map((n) => (
        <line key={n.label} x1="400" y1="310" x2={n.x} y2={n.y} stroke="#fff" strokeOpacity="0.4" strokeWidth="2" />
      ))}
      <circle cx="400" cy="310" r="78" fill="#fff" />
      <circle cx="400" cy="310" r="98" fill="#fff" opacity="0.18" />
      <g transform="translate(372 282)" fill="none" stroke="#2563eb" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round">
        <path d="M28 4 L52 16 L52 44 L28 56 L4 44 L4 16 Z" />
        <path d="M4 16 L28 28 L52 16 M28 28 L28 56" />
      </g>
      {nodes.map((n) => (
        <g key={n.label}>
          <circle cx={n.x} cy={n.y} r="58" fill="#fff" opacity="0.16" />
          <circle cx={n.x} cy={n.y} r="42" fill="#fff" />
          <circle cx={n.x} cy={n.y - 8} r="12" fill="#93c5fd" />
          <path d={`M${n.x - 20} ${n.y + 26} q20 -26 40 0`} fill="#93c5fd" />
          <rect x={n.x - 46} y={n.y + 60} width="92" height="26" rx="13" fill="#fff" opacity="0.92" />
          <text x={n.x} y={n.y + 78} textAnchor="middle" fontSize="13" fontWeight="600" fill="#1e3a8a" fontFamily="inherit">{n.label}</text>
        </g>
      ))}
    </svg>
  )
}

/** Slayt 3: güven ve uyum — belgeler, onay işareti ve kalkan. */
function ComplianceArt() {
  const docs = [
    { x: 130, y: 160, label: 'e-Fatura' },
    { x: 300, y: 130, label: 'e-Defter' },
    { x: 470, y: 160, label: 'e-İrsaliye' },
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <circle cx="400" cy="300" r="240" fill="#fff" opacity="0.06" />
      {docs.map((d) => (
        <g key={d.label} transform={`translate(${d.x} ${d.y})`}>
          <rect width="160" height="210" rx="16" fill="#fff" opacity="0.95" />
          <rect x="18" y="20" width="70" height="10" rx="5" fill="#93c5fd" />
          <rect x="18" y="44" width="124" height="7" rx="3.5" fill="#e2e8f0" />
          <rect x="18" y="62" width="104" height="7" rx="3.5" fill="#e2e8f0" />
          <rect x="18" y="80" width="118" height="7" rx="3.5" fill="#e2e8f0" />
          <text x="18" y="132" fontSize="15" fontWeight="700" fill="#1e3a8a" fontFamily="inherit">{d.label}</text>
          <circle cx="126" cy="170" r="20" fill="#22c55e" />
          <path d="M116 170 l7 8 l14 -16" fill="none" stroke="#fff" strokeWidth="4.5" strokeLinecap="round" strokeLinejoin="round" />
        </g>
      ))}
      <g transform="translate(300 350)">
        <path d="M100 0 L190 34 V110 C190 168 150 208 100 230 C50 208 10 168 10 110 V34 Z" fill="#fff" />
        <path d="M100 18 L172 46 V110 C172 156 140 190 100 210 C60 190 28 156 28 110 V46 Z" fill="#dbeafe" />
        <path d="M66 112 l26 26 l46 -54" fill="none" stroke="#2563eb" strokeWidth="11" strokeLinecap="round" strokeLinejoin="round" />
      </g>
      <text x="400" y="580" textAnchor="middle" fontSize="15" fill="#fff" opacity="0.85" fontFamily="inherit">KVKK ve VUK uyumlu kayıt · Yasal saklama süreleri</text>
    </svg>
  )
}

const SLIDES: Slide[] = [
  {
    key: 'growth',
    title: 'İşinizi VertiCore ile büyütün',
    text: 'Satıştan e-Defter\'e tüm süreçler tek platformda; verileriniz her an kontrolünüzde.',
    points: ['Anlık nakit ve stok görünürlüğü', 'Tek tıkla raporlama', 'Parametrik, işinize uyan yapı'],
    art: <GrowthArt />,
  },
  {
    key: 'partner',
    title: 'VertiCore, iş ortağınız',
    text: 'Muhasebe, satış, depo ve finans ekibiniz aynı veriyle, aynı anda çalışır.',
    points: ['Rol bazlı yetkilendirme', 'Birden çok şirket, tek hesap', 'Mali müşavirle güvenli paylaşım'],
    art: <PartnerArt />,
  },
  {
    key: 'compliance',
    title: 'Yasal uyum arka planda hazır',
    text: 'e-Fatura, e-İrsaliye ve e-Defter entegrasyonları; denetim izi ve yasal saklama süreleri hazır.',
    points: ['GİB entegrasyonları', 'Değiştirilemez denetim izi', 'KVKK\'ya uygun veri yönetimi'],
    art: <ComplianceArt />,
  },
]

/**
 * Giriş ekranının sol vitrini: 5 sn'de bir değişen 3 kurumsal slayt. Kendi fotoğraflarınızı `public/login-slides/slide-1.jpg`,
 * `slide-2.jpg`, `slide-3.jpg` olarak koyarsanız illüstrasyon yerine fotoğraf görünür (bkz. public/login-slides/README.txt).
 */
export function LoginShowcase() {
  const [index, setIndex] = useState(0)
  const [paused, setPaused] = useState(false)
  const [photos, setPhotos] = useState<boolean[]>([false, false, false])

  useEffect(() => {
    SLIDES.forEach((_, i) => {
      const img = new Image()
      img.onload = () => setPhotos((p) => p.map((v, k) => (k === i ? true : v)))
      img.src = `/login-slides/slide-${i + 1}.jpg`
    })
  }, [])

  useEffect(() => {
    if (paused) return
    const t = window.setTimeout(() => setIndex((i) => (i + 1) % SLIDES.length), INTERVAL_MS)
    return () => window.clearTimeout(t)
  }, [index, paused])

  return (
    <aside className="lx" onMouseEnter={() => setPaused(true)} onMouseLeave={() => setPaused(false)} aria-label="VertiCore tanıtım">
      {SLIDES.map((s, i) => (
        <div key={s.key} className={`lx-slide${i === index ? ' lx-slide-active' : ''}`} aria-hidden={i !== index}>
          {photos[i] ? <img className="lx-photo" src={`/login-slides/slide-${i + 1}.jpg`} alt="" /> : s.art}
          <div className="lx-shade" />
          <div className="lx-copy">
            <h2>{s.title}</h2>
            <p>{s.text}</p>
            <ul>
              {s.points.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          </div>
        </div>
      ))}
      <div className="lx-brand">
        <span className="lx-brand-mark">
          <Boxes size={20} strokeWidth={2.25} />
        </span>
        <span>VertiCore</span>
      </div>
      <div className="lx-dots" role="tablist" aria-label="Slaytlar">
        {SLIDES.map((s, i) => (
          <button
            key={s.key}
            type="button"
            role="tab"
            aria-selected={i === index}
            aria-label={`${i + 1}. slayt`}
            className={`lx-dot${i === index ? ' lx-dot-active' : ''}`}
            onClick={() => setIndex(i)}
          >
            {i === index && !paused && <span key={index} className="lx-dot-fill" style={{ animationDuration: `${INTERVAL_MS}ms` }} />}
          </button>
        ))}
      </div>
    </aside>
  )
}
