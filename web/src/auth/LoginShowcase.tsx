import { Boxes } from 'lucide-react'
import { useEffect, useState, type ReactNode } from 'react'

const INTERVAL_MS = 4000

interface Slide {
  key: string
  eyebrow: string
  title: string
  text: string
  points: string[]
  art: ReactNode
}

const F = 'inherit'

/** Ortak ürün penceresi çerçevesi (başlık çubuğu + gövde). */
function Win({ x, y, w, h, title, children }: { x: number; y: number; w: number; h: number; title: string; children?: ReactNode }) {
  return (
    <g transform={`translate(${x} ${y})`}>
      <rect width={w} height={h} rx="16" fill="#0b1836" stroke="#fff" strokeOpacity="0.16" />
      <rect width={w} height="40" rx="16" fill="#fff" fillOpacity="0.06" />
      <circle cx="22" cy="20" r="4.5" fill="#fff" fillOpacity="0.35" />
      <circle cx="38" cy="20" r="4.5" fill="#fff" fillOpacity="0.22" />
      <circle cx="54" cy="20" r="4.5" fill="#fff" fillOpacity="0.14" />
      <text x="78" y="25" fontSize="12" fill="#cbd5e1" fontFamily={F}>{title}</text>
      {children}
    </g>
  )
}

/** Küçük gösterge kartı (etiket + değer + isteğe bağlı vurgu rengi). */
function Kpi({ x, y, label, value, tone = '#fff' }: { x: number; y: number; label: string; value: string; tone?: string }) {
  return (
    <g transform={`translate(${x} ${y})`}>
      <rect width="130" height="66" rx="12" fill="#fff" fillOpacity="0.07" stroke="#fff" strokeOpacity="0.12" />
      <text x="14" y="24" fontSize="11" fill="#94a3b8" fontFamily={F}>{label}</text>
      <text x="14" y="50" fontSize="20" fontWeight="700" fill={tone} fontFamily={F}>{value}</text>
    </g>
  )
}

/** Slayt 1: yönetim panosu. */
function DashboardArt() {
  const bars = [46, 68, 58, 88, 74, 112, 98, 136]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <Win x={90} y={130} w={620} h={360} title="Yönetim Panosu">
        <Kpi x={24} y={60} label="Bu ay satış" value="₺ 2.480.000" />
        <Kpi x={174} y={60} label="Tahsilat" value="₺ 1.910.000" tone="#4ade80" />
        <Kpi x={324} y={60} label="Açık sipariş" value="128" />
        <Kpi x={474} y={60} label="Kritik stok" value="7" tone="#fbbf24" />
        <rect x="24" y="146" width="360" height="190" rx="12" fill="#fff" fillOpacity="0.05" />
        {bars.map((h, i) => (
          <rect key={i} x={46 + i * 42} y={318 - h} width="24" height={h} rx="6" fill={i === bars.length - 1 ? '#fbbf24' : '#60a5fa'} fillOpacity={i === bars.length - 1 ? 1 : 0.85} />
        ))}
        <rect x="400" y="146" width="196" height="190" rx="12" fill="#fff" fillOpacity="0.05" />
        {[0, 1, 2, 3].map((i) => (
          <g key={i} transform={`translate(416 ${164 + i * 42})`}>
            <rect width="30" height="30" rx="8" fill="#60a5fa" fillOpacity={0.45 - i * 0.07} />
            <rect x="42" y="4" width={100 - i * 12} height="8" rx="4" fill="#e2e8f0" fillOpacity="0.8" />
            <rect x="42" y="19" width="60" height="6" rx="3" fill="#94a3b8" fillOpacity="0.6" />
          </g>
        ))}
      </Win>
    </svg>
  )
}

/** Slayt 2: stok ve depo. */
function StockArt() {
  const rows = [
    ['STK-1042', 'Koli 40x30', '1.240', '#4ade80'],
    ['STK-2210', 'Palet EUR', '86', '#fbbf24'],
    ['STK-3307', 'Etiket rulo', '3.900', '#4ade80'],
    ['STK-4125', 'Bant 48mm', '12', '#f87171'],
    ['STK-5561', 'Streç film', '410', '#4ade80'],
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <Win x={70} y={140} w={430} h={330} title="Depo · Stok Durumu">
        {rows.map((r, i) => (
          <g key={r[0]} transform={`translate(22 ${62 + i * 52})`}>
            <rect width="386" height="42" rx="10" fill="#fff" fillOpacity={i % 2 ? 0.04 : 0.08} />
            <text x="14" y="26" fontSize="12" fill="#94a3b8" fontFamily={F}>{r[0]}</text>
            <text x="108" y="26" fontSize="13" fontWeight="600" fill="#f1f5f9" fontFamily={F}>{r[1]}</text>
            <text x="310" y="26" fontSize="13" fontWeight="700" fill="#fff" textAnchor="end" fontFamily={F}>{r[2]}</text>
            <circle cx="360" cy="21" r="6" fill={r[3]} />
          </g>
        ))}
      </Win>
      <g transform="translate(530 190)">
        <rect width="190" height="120" rx="16" fill="#fff" />
        <text x="18" y="30" fontSize="12" fill="#64748b" fontFamily={F}>Sevkiyata hazır</text>
        <text x="18" y="70" fontSize="34" fontWeight="800" fill="#0b1836" fontFamily={F}>24</text>
        <rect x="18" y="88" width="154" height="8" rx="4" fill="#e2e8f0" />
        <rect x="18" y="88" width="112" height="8" rx="4" fill="#2563eb" />
      </g>
      <g transform="translate(530 330)">
        <rect width="190" height="120" rx="16" fill="#fbbf24" />
        <text x="18" y="30" fontSize="12" fill="#78350f" fontFamily={F}>Raf doluluğu</text>
        <text x="18" y="70" fontSize="34" fontWeight="800" fill="#451a03" fontFamily={F}>%78</text>
        <text x="18" y="98" fontSize="12" fill="#78350f" fontFamily={F}>Lot ve SKT takipli</text>
      </g>
    </svg>
  )
}

/** Slayt 3: muhasebe — dengeli yevmiye. */
function LedgerArt() {
  const lines = [
    ['120.01 Alıcılar', '11.800,00', ''],
    ['600.01 Yurt İçi Satışlar', '', '10.000,00'],
    ['391.20 Hesaplanan KDV', '', '1.800,00'],
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <Win x={80} y={140} w={640} h={330} title="Yevmiye Fişi · YEV-2026-000412">
        <g transform="translate(24 60)" fontFamily={F}>
          <text x="14" y="0" fontSize="11" fill="#94a3b8">HESAP</text>
          <text x="330" y="0" fontSize="11" fill="#94a3b8" textAnchor="end">BORÇ</text>
          <text x="470" y="0" fontSize="11" fill="#94a3b8" textAnchor="end">ALACAK</text>
          {lines.map((r, i) => (
            <g key={r[0]} transform={`translate(0 ${16 + i * 46})`}>
              <rect width="592" height="36" rx="9" fill="#fff" fillOpacity="0.07" />
              <text x="14" y="23" fontSize="13" fill="#f1f5f9">{r[0]}</text>
              <text x="330" y="23" fontSize="13" fontWeight="700" fill="#fff" textAnchor="end">{r[1]}</text>
              <text x="470" y="23" fontSize="13" fontWeight="700" fill="#fff" textAnchor="end">{r[2]}</text>
            </g>
          ))}
          <line x1="0" y1="168" x2="592" y2="168" stroke="#fff" strokeOpacity="0.18" />
          <text x="330" y="200" fontSize="15" fontWeight="800" fill="#fff" textAnchor="end">11.800,00</text>
          <text x="470" y="200" fontSize="15" fontWeight="800" fill="#fff" textAnchor="end">11.800,00</text>
          <g transform="translate(490 180)">
            <rect width="102" height="30" rx="15" fill="#22c55e" />
            <text x="51" y="20" fontSize="12" fontWeight="700" fill="#052e16" textAnchor="middle">Dengeli ✓</text>
          </g>
        </g>
      </Win>
    </svg>
  )
}

/** Slayt 4: resmî belgeler ve uyum. */
function ComplianceArt() {
  const docs = [
    { x: 90, y: 170, label: 'e-Fatura', tag: 'UBL-TR' },
    { x: 290, y: 140, label: 'e-Defter', tag: 'XBRL-GL' },
    { x: 490, y: 170, label: 'e-İrsaliye', tag: 'UBL-TR' },
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      {docs.map((d) => (
        <g key={d.label} transform={`translate(${d.x} ${d.y})`}>
          <rect width="190" height="250" rx="16" fill="#fff" />
          <rect x="20" y="22" width="64" height="20" rx="10" fill="#dbeafe" />
          <text x="52" y="36" fontSize="10" fontWeight="700" fill="#1d4ed8" textAnchor="middle" fontFamily={F}>{d.tag}</text>
          <text x="20" y="80" fontSize="18" fontWeight="800" fill="#0b1836" fontFamily={F}>{d.label}</text>
          {[104, 122, 140].map((y, i) => (
            <rect key={y} x="20" y={y} width={150 - i * 26} height="7" rx="3.5" fill="#e2e8f0" />
          ))}
          <rect x="20" y="186" width="150" height="40" rx="10" fill="#f0fdf4" stroke="#bbf7d0" />
          <circle cx="42" cy="206" r="10" fill="#22c55e" />
          <path d="M37 206 l4 5 l8 -10" fill="none" stroke="#fff" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
          <text x="60" y="210" fontSize="12" fontWeight="700" fill="#166534" fontFamily={F}>Şemaya uygun</text>
        </g>
      ))}
    </svg>
  )
}

/** Slayt 5: güvenlik — yetki, iki adımlı doğrulama, denetim izi. */
function SecurityArt() {
  const log = [
    ['09:41', 'Fatura onaylandı', '#4ade80'],
    ['09:38', 'Yetki değişikliği', '#fbbf24'],
    ['09:12', 'Giriş · 2FA doğrulandı', '#60a5fa'],
  ]
  return (
    <svg viewBox="0 0 800 600" className="lx-art" aria-hidden="true">
      <Win x={70} y={150} w={420} h={300} title="Denetim İzi">
        {log.map((r, i) => (
          <g key={r[1]} transform={`translate(22 ${62 + i * 58})`}>
            <rect width="376" height="46" rx="10" fill="#fff" fillOpacity="0.07" />
            <circle cx="24" cy="23" r="6" fill={r[2]} />
            <text x="44" y="28" fontSize="13" fontWeight="600" fill="#f1f5f9" fontFamily={F}>{r[1]}</text>
            <text x="352" y="28" fontSize="12" fill="#94a3b8" textAnchor="end" fontFamily={F}>{r[0]}</text>
          </g>
        ))}
        <text x="22" y="266" fontSize="11" fill="#94a3b8" fontFamily={F}>Değiştirilemez kayıt · yasal saklama süresi boyunca</text>
      </Win>
      <g transform="translate(520 170)">
        <rect width="200" height="260" rx="18" fill="#fff" />
        <path d="M100 34 L156 56 V112 C156 150 132 176 100 190 C68 176 44 150 44 112 V56 Z" fill="#dbeafe" />
        <rect x="80" y="98" width="40" height="32" rx="7" fill="#1d4ed8" />
        <path d="M88 98 v-10 a12 12 0 0 1 24 0 v10" fill="none" stroke="#1d4ed8" strokeWidth="6" />
        <text x="100" y="222" fontSize="14" fontWeight="800" fill="#0b1836" textAnchor="middle" fontFamily={F}>İki adımlı doğrulama</text>
        <text x="100" y="242" fontSize="11" fill="#64748b" textAnchor="middle" fontFamily={F}>Rol bazlı yetkilendirme</text>
      </g>
    </svg>
  )
}

const SLIDES: Slide[] = [
  {
    key: 'dashboard',
    eyebrow: 'Yönetim',
    title: 'Tüm işletmeniz, tek ekranda.',
    text: 'Satış, tahsilat, stok ve nakit durumunuz anlık görünür. Karar için rapor beklemeyin.',
    points: ['Anlık pano', 'Tek tıkla rapor', 'Rol bazlı görünüm'],
    art: <DashboardArt />,
  },
  {
    key: 'stock',
    eyebrow: 'Stok ve Depo',
    title: 'Raftaki her ürün, kayıtta.',
    text: 'Lot, seri ve son kullanma tarihine kadar izlenen stok; mal kabul ve sevkiyat aynı akışta.',
    points: ['Lot ve SKT takibi', 'Raf bazlı stok', 'Kritik stok uyarısı'],
    art: <StockArt />,
  },
  {
    key: 'ledger',
    eyebrow: 'Muhasebe',
    title: 'Fatura kesilir, yevmiye kendiliğinden yazılır.',
    text: 'Parametrik kural motoru her işlemi doğru hesaba işler; borç ve alacak her zaman dengede.',
    points: ['Otomatik yevmiye', 'Dönem kilidi', 'Mizan mutabakatı'],
    art: <LedgerArt />,
  },
  {
    key: 'compliance',
    eyebrow: 'Yasal Uyum',
    title: 'Mevzuata uyum, işin içinde.',
    text: 'e-Fatura, e-İrsaliye ve e-Defter süreçleri GİB şemalarına göre yürür; mali müşaviriniz aynı veriyle çalışır.',
    points: ['GİB şema doğrulaması', 'e-Defter berat', 'KVKK uyumlu'],
    art: <ComplianceArt />,
  },
  {
    key: 'security',
    eyebrow: 'Güvenlik',
    title: 'Verileriniz yalnızca sizin.',
    text: 'Şifrelenmiş sırlar, iki adımlı doğrulama ve her işlemin denetim izi: kim, ne zaman, ne yaptı, hep kayıtlı.',
    points: ['2 adımlı doğrulama', 'Denetim izi', 'Şirket bazlı izolasyon'],
    art: <SecurityArt />,
  },
]

/**
 * Giriş ekranının sol vitrini: 4 sn'de bir değişen 5 kurumsal slayt. Kendi fotoğraflarınızı `public/login-slides/slide-1.jpg`
 * … `slide-5.jpg` olarak koyarsanız illüstrasyon yerine fotoğraf görünür (bkz. public/login-slides/README.txt).
 */
export function LoginShowcase() {
  const [index, setIndex] = useState(0)
  const [paused, setPaused] = useState(false)
  const [photos, setPhotos] = useState<boolean[]>(SLIDES.map(() => false))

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
            <span className="lx-eyebrow">{s.eyebrow}</span>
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
