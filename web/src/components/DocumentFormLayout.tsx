import type { ReactNode } from 'react'

/**
 * bkz. PROGRESS madde 155 FAZ 4D (FRONTEND UI REFACTORING DIRECTIVE) — 4 satış formunun
 * (Teklif / Sipariş / İrsaliye / Fatura) ortak yapısı. KART BAŞLIĞI / NUMARA YAZILMAZ.
 * Stiller `src/index.css` içinde `.doc-header*` / `.doc-footer*` altında.
 */

/** Temiz kart — başlık/numara YOK. */
export function FormCard({ children, style }: { children: ReactNode; style?: React.CSSProperties }) {
  return (
    <section className="card" style={{ marginBottom: '0.75rem', padding: '1rem 1.25rem', ...style }}>
      {children}
    </section>
  )
}

/**
 * Üst panel: sol dikey stack (Cari / Ödeme / Para Birimi) + sağ 2-kolonlu grid
 * (Tarih / Vade / Senaryo / Tip …). `bottom` tam genişlik (Not / Açıklama).
 * Tam genişlik kaplaması gereken sağ alanlar için `<label className="doc-col-2">`.
 */
export function HeaderGrid({
  left,
  right,
  bottom,
}: {
  left: ReactNode
  right: ReactNode
  bottom?: ReactNode
}) {
  return (
    <>
      <div className="doc-header">
        <div className="doc-header-left">{left}</div>
        <div className="doc-header-right">{right}</div>
      </div>
      {bottom && <div className="doc-header-bottom">{bottom}</div>}
    </>
  )
}

/** Dip toplam paneli: sağ alt, tek başına dar kart. */
export function FooterSummary({ children }: { children: ReactNode }) {
  return (
    <div className="doc-footer">
      <div className="doc-footer-card">{children}</div>
    </div>
  )
}

/** Dip toplam satırı. */
export function SummaryRow({
  label,
  value,
  grand,
  muted,
}: {
  label: string
  value: string
  grand?: boolean
  muted?: boolean
}) {
  return (
    <div className={`doc-footer-row${grand ? ' grand' : muted ? ' muted' : ''}`}>
      <span>{label}</span>
      <span>{value}</span>
    </div>
  )
}
