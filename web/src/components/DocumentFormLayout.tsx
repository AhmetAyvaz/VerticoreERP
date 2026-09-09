import type { ReactNode } from 'react'

/**
 * bkz. PROGRESS madde 155 FAZ 4D (FRONTEND UI REFACTORING DIRECTIVE) — 4 satış formunun
 * (Teklif / Sipariş / İrsaliye / Fatura) ortak yapısı. KART BAŞLIĞI / NUMARA YAZILMAZ;
 * yalnızca temiz `.card` kutuları.
 */

/** Temiz kart — başlık/numara YOK. */
export function FormCard({ children, style }: { children: ReactNode; style?: React.CSSProperties }) {
  return (
    <section className="card" style={{ marginBottom: '1rem', padding: '1.25rem', ...style }}>
      {children}
    </section>
  )
}

/**
 * Üst panel: 2 kolonlu simetrik grid.
 *  - `left`  → dikey stack (Cari / Ödeme Tipi / Para Birimi)
 *  - `right` → 2 kolonlu iç grid (Tarih / Vade / Senaryo / Tip / Depo / PO No)
 *  - `bottom`→ tam genişlik (Not / Açıklama)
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
    <div style={{ display: 'grid', gap: '1.25rem' }}>
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))',
          gap: '1.5rem',
          alignItems: 'start',
        }}
      >
        <div style={{ display: 'flex', flexDirection: 'column', gap: '0.9rem' }}>{left}</div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: '0.9rem' }}>
          {right}
        </div>
      </div>
      {bottom && <div>{bottom}</div>}
    </div>
  )
}

/**
 * Dip toplam paneli: sol taraf (toggle'lar vb.) + sağ taraf (sağa dayalı, dar özet kutusu).
 */
export function FooterSummary({ leftSlot, children }: { leftSlot?: ReactNode; children: ReactNode }) {
  return (
    <div style={{ display: 'flex', gap: '1.5rem', flexWrap: 'wrap', alignItems: 'flex-start' }}>
      <div style={{ flex: 1, minWidth: 200 }}>{leftSlot}</div>
      <div
        style={{
          width: '100%',
          maxWidth: '28rem',
          marginLeft: 'auto',
          padding: '1rem',
          background: 'var(--color-surface-alt, #F8FAFC)',
          border: '1px solid var(--color-border, #E2E8F0)',
          borderRadius: 8,
          display: 'flex',
          flexDirection: 'column',
          gap: '0.5rem',
        }}
      >
        {children}
      </div>
    </div>
  )
}

/** Dip toplam satırı: etiket solda, tutar sağda. */
export function SummaryRow({
  label,
  value,
  strong,
  muted,
  neg,
}: {
  label: string
  value: string
  strong?: boolean
  muted?: boolean
  neg?: boolean
}) {
  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
      <span style={{ color: muted ? 'var(--color-text-muted, #64748B)' : 'inherit' }}>{label}</span>
      <span
        style={{
          fontVariantNumeric: 'tabular-nums',
          fontWeight: strong ? 700 : 400,
          fontSize: strong ? '1.125rem' : undefined,
          color: strong ? 'var(--color-primary, #4F46E5)' : neg ? 'var(--color-danger, #dc2626)' : 'inherit',
        }}
      >
        {value}
      </span>
    </div>
  )
}
