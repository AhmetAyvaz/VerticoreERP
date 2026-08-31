import { Modal } from './Modal'

/**
 * bkz. PROGRESS madde 115 (Denetim İzi - Full Data Diff) - bir audit_logs kaydının
 * `entityBefore`/`entityAfter` JSON'larını alan-alan yan yana gösterir; değişen alanlar
 * vurgulanır (eski kırmızı zemin / yeni yeşil zemin). CREATE'te yalnızca yeni, DELETE'te
 * yalnızca eski değerler dolu olur.
 */
export function AuditDiffModal({
  title,
  before,
  after,
  onClose,
}: {
  title: string
  before?: string
  after?: string
  onClose: () => void
}) {
  const oldObj = parse(before)
  const newObj = parse(after)
  const keys = Array.from(new Set([...Object.keys(oldObj), ...Object.keys(newObj)])).sort()

  return (
    <Modal title={title} onClose={onClose} wide>
      {keys.length === 0 ? (
        <p className="form-hint">Bu kayıt için alan bazlı değişiklik detayı yok.</p>
      ) : (
        <div className="audit-diff">
          <div className="audit-diff-head">
            <span>Alan</span>
            <span>Önceki Değer</span>
            <span>Yeni Değer</span>
          </div>
          {keys.map((k) => {
            const o = fmt(oldObj[k])
            const n = fmt(newObj[k])
            const changed = o !== n
            return (
              <div key={k} className={`audit-diff-row${changed ? ' audit-diff-row-changed' : ''}`}>
                <span className="audit-diff-key">{k}</span>
                <span className={changed && before ? 'audit-diff-old' : ''}>{before ? o : '—'}</span>
                <span className={changed && after ? 'audit-diff-new' : ''}>{after ? n : '—'}</span>
              </div>
            )
          })}
        </div>
      )}
    </Modal>
  )
}

function parse(raw?: string): Record<string, unknown> {
  if (!raw) return {}
  try {
    const v = JSON.parse(raw)
    return v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : { _değer: v }
  } catch {
    return { _ham: raw }
  }
}

function fmt(v: unknown): string {
  if (v === null || v === undefined) return '∅'
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}
