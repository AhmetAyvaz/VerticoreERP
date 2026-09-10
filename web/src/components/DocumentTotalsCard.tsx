import type { ReactNode } from 'react'
import { FooterSummary, SummaryRow } from './DocumentFormLayout'

/**
 * bkz. PROGRESS madde 155 FAZ 4D — "Dip Toplam Özet Kartı": en alt sağda tek başına.
 * Brüt Kalem Toplamı, 1./2./3. İskonto düşüşü, Ara Toplam (Matrah), KDV, GENEL TOPLAM.
 * `discount1/2/3` verilmezse (0) o satır gizlenir.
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
  documentDiscountInput,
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
  extraRows?: [string, number][]
  /** bkz. PROGRESS madde 157 - Satın Alma Siparişi: manuel "Dip / Genel İndirim" input'u
   * (Ara Toplam ile KDV arasında; KDV'den ÖNCE matrahı düşürür). */
  documentDiscountInput?: ReactNode
}) {
  const m = (n?: number) =>
    `${(n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ${currency}`
  return (
    <FooterSummary>
      {gross != null && <SummaryRow label="Brüt Kalem Toplamı" value={m(gross)} muted />}
      {discount1 != null && discount1 > 0 && <SummaryRow label="1. İskonto" value={`− ${m(discount1)}`} muted />}
      {discount2 != null && discount2 > 0 && <SummaryRow label="2. İskonto" value={`− ${m(discount2)}`} muted />}
      {discount3 != null && discount3 > 0 && <SummaryRow label="3. İskonto" value={`− ${m(discount3)}`} muted />}
      {discountAmount != null && discountAmount > 0 && (
        <SummaryRow label="İskonto (TL)" value={`− ${m(discountAmount)}`} muted />
      )}
      {extraRows?.map(([label, value]) => <SummaryRow key={label} label={label} value={`− ${m(value)}`} muted />)}
      <SummaryRow label="Ara Toplam (Matrah)" value={m(net)} />
      {documentDiscountInput && (
        <div className="doc-footer-row muted">
          <span>Dip / Genel İndirim (−)</span>
          <span>{documentDiscountInput}</span>
        </div>
      )}
      <SummaryRow label="Hesaplanan KDV" value={m(vat)} />
      <SummaryRow label="GENEL TOPLAM" value={m(grand)} grand />
    </FooterSummary>
  )
}
