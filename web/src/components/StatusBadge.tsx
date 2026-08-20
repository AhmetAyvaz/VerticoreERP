const LABELS: Record<string, string> = {
  DRAFT: 'Taslak',
  APPROVED: 'Onaylandi',
  CANCELLED: 'Iptal Edildi',
  OPEN: 'Acik',
  INVOICED: 'Faturalandi',
  PENDING: 'Beklemede',
  RECONCILED: 'Mutabik',
  DISCREPANCY_FLAGGED: 'Fark Tespit Edildi',
  DISCREPANCY_CORRECTED: 'Fark Duzeltildi',
  PORTFOYDE: 'Portfoyde',
  TAHSILDE: 'Tahsilde',
  TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi',
  KARSILIKSIZ: 'Karsiliksiz',
  IADE_EDILDI: 'Iade Edildi',
}

// bkz. index.css - her key icin ozel bir .status-xxx renk kurali var;
// listede olmayanlar .status-default (noturk gri) alir.
const KNOWN_STATUS_KEYS = new Set([
  'draft',
  'approved',
  'cancelled',
  'open',
  'invoiced',
  'pending',
  'reconciled',
  'discrepancy_flagged',
  'discrepancy_corrected',
  'portfoyde',
  'tahside',
  'tahsil_edildi',
  'ciro_edildi',
  'karsiliksiz',
])

/** bkz. docs/ui-patterns.md SS5 (Belge Olusturma Ekranlari - Durum Rozetleri). */
export function StatusBadge({ status }: { status?: string | null }) {
  if (!status) return null
  const cssKey = status.toLowerCase()
  const colorClass = KNOWN_STATUS_KEYS.has(cssKey) ? `status-${cssKey}` : 'status-default'
  return <span className={`status-badge ${colorClass}`}>{LABELS[status] ?? status}</span>
}
