import type { PricingLineResult } from '../../api/types'

/** spec §2 rozet rengi -> mevcut `.status-badge-*` ailesi. */
const COLOR_CLASS: Record<string, string> = {
  green: 'status-badge-green',
  purple: 'status-badge-purple',
  blue: 'status-badge-blue',
  amber: 'status-badge-amber',
  red: 'status-badge-red',
}

/**
 * bkz. PROGRESS madde 126 FAZ 5 (spec §2) - Belge satırı içi fiyat rozetleri.
 * Rozete tıklanınca üst bileşen "Fiyat Hesaplama Detay Modalı"nı açar.
 */
export function PricingBadges({
  result,
  onOpenDetail,
}: {
  result?: PricingLineResult
  onOpenDetail?: () => void
}) {
  if (!result || !result.badges || result.badges.length === 0) return null
  return (
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.25rem', alignItems: 'center' }}>
      {result.badges.map((b, i) => (
        <button
          key={i}
          type="button"
          className={`status-badge ${COLOR_CLASS[b.color] ?? 'status-badge-gray'}`}
          title={b.tooltip}
          onClick={onOpenDetail}
          style={{ cursor: onOpenDetail ? 'pointer' : 'default', border: 'none' }}
        >
          {b.text}
        </button>
      ))}
    </div>
  )
}
