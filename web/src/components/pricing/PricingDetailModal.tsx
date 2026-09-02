import { Modal } from '../Modal'
import type { PricingLineResult } from '../../api/types'

const SOURCE_LABEL: Record<string, string> = {
  COMMERCIAL_AGREEMENT: 'Cari Anlaşma',
  PRICE_LIST: 'Fiyat Listesi',
  PRODUCT_CARD: 'Ürün Kartı',
  MANUAL_OVERRIDE: 'Manuel Fiyat Girişi',
}

const ADJ_LABEL: Record<string, string> = {
  AGREEMENT_DISCOUNT: 'Anlaşma İskontosu',
  QUANTITY_TIER_DISCOUNT: 'Kademeli İskonto',
  DISCOUNT_AMOUNT: 'Tutar İskontosu',
}

function fmt(n?: number, digits = 4) {
  if (n === undefined || n === null) return '-'
  return n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: digits })
}

/**
 * bkz. PROGRESS madde 126 FAZ 5 (spec §2) - "Fiyat Hesaplama Detay Modalı".
 * Fiyatın nasıl çözüldüğünü (kaynak, iskonto zinciri, kur, ham vs. nihai fiyat, doğrulama)
 * salt-okunur gösterir. Hiçbir alanı DÜZENLETMEZ (RULE-001).
 */
export function PricingDetailModal({
  result,
  productName,
  onClose,
}: {
  result: PricingLineResult
  productName?: string
  onClose: () => void
}) {
  const currency = result.currency ?? 'TRY'
  return (
    <Modal title={`Fiyat Hesaplama Detayı${productName ? ' — ' + productName : ''}`} onClose={onClose} wide>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.5rem 1.5rem', marginBottom: '1rem' }}>
        <Field label="Fiyat Kaynağı" value={SOURCE_LABEL[result.priceSourceType ?? ''] ?? result.priceSourceType ?? '-'} />
        <Field label="Uygulanan Kural" value={result.appliedRuleSummary ?? '-'} />
        <Field label="Liste / Baz Birim Fiyat" value={`${fmt(result.baseUnitPrice)} ${currency}`} />
        <Field label="Döviz Kuru" value={fmt(result.exchangeRate, 6)} />
        {result.agreementId != null && (
          <Field label="Anlaşma" value={`#${result.agreementId}${result.agreementVersion != null ? ' v' + result.agreementVersion : ''}`} />
        )}
      </div>

      {result.adjustments && result.adjustments.length > 0 && (
        <>
          <h4 style={{ margin: '0.5rem 0' }}>İskonto Zinciri (spec §4.3)</h4>
          <table className="items-table" style={{ marginBottom: '1rem' }}>
            <thead>
              <tr>
                <th>#</th>
                <th>Tür</th>
                <th>Oran %</th>
                <th>Birim Başına Düşülen ({currency})</th>
              </tr>
            </thead>
            <tbody>
              {result.adjustments
                .slice()
                .sort((a, b) => (a.order ?? 0) - (b.order ?? 0))
                .map((a, i) => (
                  <tr key={i}>
                    <td>{a.order ?? i + 1}</td>
                    <td>{ADJ_LABEL[a.type] ?? a.type}</td>
                    <td>{a.rate != null ? fmt(a.rate, 4) : '-'}</td>
                    <td>{fmt(a.amount)}</td>
                  </tr>
                ))}
            </tbody>
          </table>
        </>
      )}

      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.5rem 1.5rem' }}>
        <Field label="Ham Birim Fiyat (yuvarlanmamış)" value={`${fmt(result.rawUnitPrice, 6)} ${currency}`} />
        <Field label="Nihai Birim Fiyat" value={`${fmt(result.netUnitPrice, 2)} ${currency}`} strong />
      </div>

      {result.validationAction && result.validationAction !== 'ALLOWED' && (
        <div
          style={{ marginTop: '1rem', padding: '0.6rem 0.8rem', borderRadius: '8px', fontSize: '0.85rem' }}
          className={result.validationAction === 'BLOCKED' ? 'status-badge-red' : 'status-badge-amber'}
        >
          <strong>{result.validationAction === 'BLOCKED' ? 'Engellendi: ' : 'Uyarı: '}</strong>
          {(result.validationMessages ?? []).join(' ')}
        </div>
      )}
    </Modal>
  )
}

function Field({ label, value, strong }: { label: string; value: string; strong?: boolean }) {
  return (
    <div>
      <div style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)', textTransform: 'uppercase', letterSpacing: '0.03em' }}>
        {label}
      </div>
      <div style={{ fontWeight: strong ? 700 : 500 }}>{value}</div>
    </div>
  )
}
