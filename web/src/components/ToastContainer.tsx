import { useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { AlertTriangle, CheckCircle2, Info, X, XCircle } from 'lucide-react'
import { useNotification, type NotificationType, type ToastItem } from '../layout/NotificationContext'

/**
 * bkz. "GLOBAL NOTIFICATION & TOAST POPUP SYSTEM ARCHITECTURE" master promptu bölüm 1/2.
 *
 * <p>bkz. `AccountOrTokenPicker.tsx`/`ActionsMenu.tsx`'teki AYNI, önceden bulunan gerçek hata
 * deseniyle (bkz. o dosyaların sınıf yorumu): `.topbar` gibi `backdrop-filter` taşıyan bir ata,
 * `position:fixed` torunlar için viewport DEĞİL kendisi bir "containing block" olur. Bu
 * konteyner `AppLayout` ağacının İÇİNDE (o ata zincirinin altında) render edilse konumu
 * bozulurdu - bu yüzden {@code createPortal(..., document.body)} ile doğrudan body'nin
 * altına, ata zincirinden TAMAMEN bağımsız monte edilir.
 */
export function ToastContainer() {
  const { toasts, dismissToast } = useNotification()

  return createPortal(
    <div
      style={{
        position: 'fixed',
        right: '1.5rem',
        top: '1.5rem',
        display: 'flex',
        flexDirection: 'column',
        gap: '0.75rem',
        zIndex: 9999,
        // GÖREV bölüm 1 - kapsayıcı tıklama geçirmez, yalnızca kartların kendisi tıklanabilir.
        pointerEvents: 'none',
      }}
    >
      {toasts.map((toast) => (
        <ToastCard key={toast.id} toast={toast} onDismiss={() => dismissToast(toast.id)} />
      ))}
    </div>,
    document.body,
  )
}

const STYLE_BY_TYPE: Record<NotificationType, { stripe: string; iconColor: string; Icon: typeof CheckCircle2 }> = {
  success: { stripe: '#10b981', iconColor: '#059669', Icon: CheckCircle2 },
  error: { stripe: '#f43f5e', iconColor: '#e11d48', Icon: XCircle },
  warning: { stripe: '#f59e0b', iconColor: '#d97706', Icon: AlertTriangle },
  info: { stripe: '#60a5fa', iconColor: '#2563eb', Icon: Info },
}

function ToastCard({ toast, onDismiss }: { toast: ToastItem; onDismiss: () => void }) {
  const { stripe, iconColor, Icon } = STYLE_BY_TYPE[toast.type]
  // bkz. GÖREV bölüm 2 "Dinamik Zamanlayıcı, Progress Bar ve Hover Mimarisi" - progress bar SAF
  // CSS `transition: width linear` ile sürülür (requestAnimationFrame/state-per-frame YOK,
  // tarayıcı kasması riski taşımaz). GERÇEK bir CSS inceliği burada bilinçle ele alınır: bir
  // devam eden `transition`u DURDURMAK için yalnızca `transition-duration`u değiştirmek
  // İŞE YARAMAZ (tarayıcı zaten başlamış animasyonu KENDİ orijinal süresine göre bitirmeye
  // devam eder, React state'i "duraklat" demiş olsa bile). Bu yüzden bar DOM'a doğrudan bir
  // `ref` ile, imperatif olarak yazılır: duraklatmada `getComputedStyle` ile O ANKİ piksel
  // genişliği okunup `transition:none` ile SABİTLENİR (görsel olarak donar); devam ettirmede
  // bir reflow zorlanıp (`offsetWidth` okunarak) YENİ, kalan-süreye göre bir transition
  // başlatılır. Bu teknik hem görsel çubuğu hem GERÇEK kapanma zamanlayıcısını (setTimeout)
  // ayrı ayrı ama SENKRON olarak duraklatır/devam ettirir.
  const barRef = useRef<HTMLDivElement>(null)
  const remainingMsRef = useRef(toast.duration)
  const startedAtRef = useRef<number>(0)
  const timerRef = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  const onDismissRef = useRef(onDismiss)
  onDismissRef.current = onDismiss

  const start = (ms: number) => {
    startedAtRef.current = Date.now()
    timerRef.current = setTimeout(() => onDismissRef.current(), ms)
    const bar = barRef.current
    if (bar) {
      bar.style.transition = 'none'
      bar.style.width = '100%'
      // bir sonraki frame'de yeni transition + hedef genislik verilir ki tarayici
      // GERCEKTEN animasyonlasin (ayni frame'de yazilirsa sicrama olur, transition atlanir).
      requestAnimationFrame(() => {
        requestAnimationFrame(() => {
          if (!barRef.current) return
          barRef.current.style.transition = `width ${ms}ms linear`
          barRef.current.style.width = '0%'
        })
      })
    }
  }

  useEffect(() => {
    start(remainingMsRef.current)
    // bkz. GÖREV bölüm 2 "Bellek Sızıntısı Koruması" - unmount/manuel kapatmada zamanlayıcı temizlenir.
    return () => {
      if (timerRef.current) clearTimeout(timerRef.current)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const onMouseEnter = () => {
    if (timerRef.current) clearTimeout(timerRef.current)
    const elapsed = Date.now() - startedAtRef.current
    remainingMsRef.current = Math.max(remainingMsRef.current - elapsed, 0)
    const bar = barRef.current
    if (bar) {
      // o anki GERCEK genisligi piksel olarak oku ve donu - width'i degistirmeden
      // sadece transition'i kapatmak devam eden animasyonu durdurmaz (bkz. yorum yukarida).
      const currentPx = getComputedStyle(bar).width
      bar.style.transition = 'none'
      bar.style.width = currentPx
    }
  }

  const onMouseLeave = () => {
    const bar = barRef.current
    if (bar) {
      // reflow zorla ki bir sonraki transition SIFIRDAN degil, dondurulan noktadan baslasin.
      // eslint-disable-next-line @typescript-eslint/no-unused-expressions
      bar.offsetWidth
    }
    start(remainingMsRef.current)
  }

  return (
    <div
      onMouseEnter={onMouseEnter}
      onMouseLeave={onMouseLeave}
      style={{
        pointerEvents: 'auto',
        position: 'relative',
        display: 'flex',
        gap: '0.7rem',
        minWidth: '320px',
        maxWidth: '400px',
        padding: '0.9rem 1rem',
        background: 'white',
        border: '1px solid #f1f5f9',
        borderRadius: 'var(--radius-lg, 12px)',
        boxShadow: '0 20px 40px -8px rgba(15, 23, 42, 0.25), 0 4px 12px rgba(15, 23, 42, 0.08)',
        overflow: 'hidden',
      }}
    >
      <div style={{ position: 'absolute', left: 0, top: 0, bottom: 0, width: '4px', background: stripe }} />
      <div style={{ flexShrink: 0, color: iconColor, marginLeft: '0.3rem' }}>
        <Icon size={20} />
      </div>
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontWeight: 600, fontSize: '0.88rem', color: '#0f172a' }}>{toast.title}</div>
        <div style={{ fontSize: '0.82rem', color: '#475569', marginTop: '0.15rem', wordBreak: 'break-word', whiteSpace: 'pre-line' }}>{toast.message}</div>
      </div>
      <button
        type="button"
        onClick={onDismiss}
        aria-label="Kapat"
        style={{
          flexShrink: 0,
          border: 'none',
          background: 'none',
          cursor: 'pointer',
          color: '#94a3b8',
          padding: 0,
          height: '18px',
        }}
      >
        <X size={16} />
      </button>
      <div
        style={{
          position: 'absolute',
          left: 0,
          right: 0,
          bottom: 0,
          height: '4px',
          background: '#f1f5f9',
        }}
      >
        <div ref={barRef} style={{ height: '100%', width: '100%', background: stripe }} />
      </div>
    </div>
  )
}
