import type { ReactNode } from 'react'

/**
 * bkz. PROGRESS madde 155 FAZ 4D (MASTER ERP FORM SPEC) — 4 satış formunun (Teklif / Sipariş /
 * İrsaliye / Fatura) BİREBİR aynı 3-blok iskeleti:
 *
 *   1. EVRAK ÜST BİLGİLERİ  →  <FormSection number="1"> { <FormSplit left={A} right={B} /> + C } </FormSection>
 *   2. BELGE KALEMLERİ      →  <FormSection number="2"> {tablo} </FormSection>
 *   3. DİP TOPLAM ÖZET KARTI →  sağa hizalı tek kart (DocumentTotalsCard / form kendi bloğu)
 *
 * Alt bölümler "🏢 A. CARİ VE MÜŞTERİ BİLGİLERİ" / "📅 B. ... PARAMETRELERİ" başlıklıdır.
 */

export function FormSection({
  number,
  icon,
  title,
  headerRight,
  children,
}: {
  number: string | number
  icon?: string
  title: string
  headerRight?: ReactNode
  children: ReactNode
}) {
  return (
    <section className="card" style={{ marginBottom: '0.85rem', padding: 0, overflow: 'hidden' }}>
      <header
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: '0.5rem',
          padding: '0.6rem 0.9rem',
          background: 'var(--color-surface-alt, #F8FAFC)',
          borderBottom: '1px solid var(--color-border, #E2E8F0)',
          fontWeight: 600,
        }}
      >
        <span
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            minWidth: 22,
            height: 22,
            borderRadius: 6,
            background: 'var(--color-primary, #4F46E5)',
            color: '#fff',
            fontSize: '0.8em',
          }}
        >
          {number}
        </span>
        {icon && <span>{icon}</span>}
        <span style={{ flex: 1 }}>{title}</span>
        {headerRight}
      </header>
      <div style={{ padding: '0.9rem' }}>{children}</div>
    </section>
  )
}

export function FormSplit({ left, right }: { left: ReactNode; right: ReactNode }) {
  return (
    <div
      style={{
        display: 'grid',
        gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))',
        gap: '1.25rem',
        alignItems: 'start',
      }}
    >
      <div>{left}</div>
      <div>{right}</div>
    </div>
  )
}

export function FormSubSection({
  icon,
  title,
  children,
}: {
  icon?: string
  title: string
  children: ReactNode
}) {
  return (
    <div>
      <div
        style={{
          fontSize: '0.78em',
          fontWeight: 700,
          letterSpacing: '0.03em',
          color: 'var(--color-text-muted, #64748B)',
          textTransform: 'uppercase',
          margin: '0 0 0.5rem',
          display: 'flex',
          gap: '0.4rem',
          alignItems: 'center',
        }}
      >
        {icon && <span>{icon}</span>}
        {title}
      </div>
      <div className="form-grid-2" style={{ gap: '0.6rem 1rem' }}>
        {children}
      </div>
    </div>
  )
}

/** Alt bölüm dışı, tam-genişlik alan (ör. "📝 C. BELGE GENEL AÇIKLAMASI"). */
export function FormFullRow({ icon, title, children }: { icon?: string; title: string; children: ReactNode }) {
  return (
    <div style={{ marginTop: '1rem', borderTop: '1px dashed var(--color-border, #E2E8F0)', paddingTop: '0.85rem' }}>
      <div
        style={{
          fontSize: '0.78em',
          fontWeight: 700,
          letterSpacing: '0.03em',
          color: 'var(--color-text-muted, #64748B)',
          textTransform: 'uppercase',
          margin: '0 0 0.4rem',
        }}
      >
        {icon && <span style={{ marginRight: '0.4rem' }}>{icon}</span>}
        {title}
      </div>
      {children}
    </div>
  )
}
