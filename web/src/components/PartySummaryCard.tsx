/**
 * bkz. PROGRESS madde 155 FAZ 4D (MASTER ERP FORM SPEC bölüm 2.A) — "Cari Kart Özet Bloğu":
 * seçili cari için VKN/TCKN + Bakiye + Risk Limiti kompakt gösterimi. Cari seçilmemişse gizli.
 */
export function PartySummaryCard({
  name,
  taxNumber,
  balance,
  riskLimit,
}: {
  name?: string
  taxNumber?: string
  balance?: number
  riskLimit?: number
}) {
  if (!name) return null
  const money = (n?: number) =>
    n == null ? '—' : n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  const overLimit = riskLimit != null && riskLimit > 0 && balance != null && balance > riskLimit
  return (
    <div
      className="card"
      style={{
        padding: '0.5rem 0.75rem',
        display: 'flex',
        flexWrap: 'wrap',
        gap: '0.25rem 1.25rem',
        alignItems: 'center',
        fontSize: '0.85em',
      }}
    >
      <span style={{ fontWeight: 600 }}>{name}</span>
      {taxNumber && (
        <span style={{ color: 'var(--color-text-muted)' }}>
          VKN/TCKN: <span style={{ fontFamily: 'monospace' }}>{taxNumber}</span>
        </span>
      )}
      <span>
        Bakiye:{' '}
        <strong style={{ color: (balance ?? 0) > 0 ? 'var(--color-danger, #dc2626)' : 'inherit' }}>
          {money(balance)}
        </strong>
      </span>
      {riskLimit != null && riskLimit > 0 && (
        <span>
          Risk Limiti: <strong>{money(riskLimit)}</strong>
        </span>
      )}
      {overLimit && (
        <span className="status-badge status-rejected" style={{ fontSize: '0.9em' }}>
          ⚠ Risk limiti aşıldı
        </span>
      )}
    </div>
  )
}
