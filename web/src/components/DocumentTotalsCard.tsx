/**
 * bkz. PROGRESS madde 155 FAZ 4D (MASTER ERP FORM SPEC bölüm 2.C) — "Dip Toplam Özet Kartı":
 * en alt sağda YALNIZ başına. Brüt Kalem Toplamı, 1./2./3. İskonto tutar düşüşü, Ara Toplam
 * (Matrah), Hesaplanan KDV ve GENEL TOPLAM (büyük fontlu, vurgulu).
 *
 * Tutarlar ÇAĞIRAN tarafından hesaplanır (formların kendi hesap fonksiyonları) — bu bileşen
 * yalnızca standart görsel sunumu sağlar. `discount1/2/3` verilmezse o satır gizlenir.
 */
export function DocumentTotalsCard({
  currency = 'TRY',
  gross,
  discount1,
  discount2,
  discount3,
  discountAmount,
  net,
  vat,
  grand,
  extraRows,
}: {
  currency?: string
  gross?: number
  discount1?: number
  discount2?: number
  discount3?: number
  discountAmount?: number
  net: number
  vat: number
  grand: number
  /** Ek satırlar (ör. Sepet Kampanya İndirimi, Tevkifat, ÖTV) — [etiket, tutar]. */
  extraRows?: [string, number][]
}) {
  const m = (n?: number) =>
    (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  const row = (label: string, value?: number, opts?: { muted?: boolean; neg?: boolean }) => (
    <div style={{ display: 'flex', justifyContent: 'space-between', gap: '2rem', padding: '0.15rem 0' }}>
      <span style={{ color: opts?.muted ? 'var(--color-text-muted)' : 'inherit' }}>{label}</span>
      <span style={{ fontVariantNumeric: 'tabular-nums' }}>
        {opts?.neg && (value ?? 0) > 0 ? '−' : ''}
        {m(value)} {currency}
      </span>
    </div>
  )
  return (
    <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '1rem' }}>
      <div className="card" style={{ padding: '0.75rem 1rem', minWidth: '320px' }}>
        {gross != null && row('Brüt Kalem Toplamı', gross, { muted: true })}
        {discount1 != null && discount1 > 0 && row('1. İskonto', discount1, { muted: true, neg: true })}
        {discount2 != null && discount2 > 0 && row('2. İskonto', discount2, { muted: true, neg: true })}
        {discount3 != null && discount3 > 0 && row('3. İskonto', discount3, { muted: true, neg: true })}
        {discountAmount != null && discountAmount > 0 && row('İskonto (TL)', discountAmount, { muted: true, neg: true })}
        {extraRows?.map(([label, value]) => (
          <div key={label}>{row(label, value, { muted: true, neg: true })}</div>
        ))}
        <div style={{ borderTop: '1px solid var(--color-border, #E2E8F0)', margin: '0.35rem 0' }} />
        {row('Ara Toplam (Matrah)', net)}
        {row('Hesaplanan KDV', vat)}
        <div style={{ borderTop: '2px solid var(--color-border, #E2E8F0)', margin: '0.35rem 0' }} />
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: '2rem', alignItems: 'baseline' }}>
          <span style={{ fontWeight: 700 }}>GENEL TOPLAM</span>
          <span style={{ fontWeight: 700, fontSize: '1.25em', fontVariantNumeric: 'tabular-nums' }}>
            {m(grand)} {currency}
          </span>
        </div>
      </div>
    </div>
  )
}
