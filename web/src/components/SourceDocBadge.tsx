import { X } from 'lucide-react'

/**
 * bkz. PROGRESS madde 162 FAZ 3 - "Bağlı Belgeler" barındaki tek bir kaynak belge rozeti.
 * `.doc-number-badge` ile AYNI görsel dili kullanır (bkz. index.css madde 118/119) ama
 * navigasyon değil kaldırma amaçlıdır - gövde tıklanabilir değildir, yalnızca sağdaki ✕
 * aktiftir. `disabled` (belge artık TASLAK değilse - madde 162 Karar 1) ✕'i gizler.
 */
export function SourceDocBadge({
  label,
  onRemove,
  disabled,
  title,
}: {
  label: string
  onRemove: () => void
  disabled?: boolean
  title?: string
}) {
  return (
    <span className="source-doc-badge" title={title}>
      🔗 {label}
      {!disabled && (
        <button
          type="button"
          className="source-doc-badge-remove"
          onClick={onRemove}
          aria-label={`${label} bağlantısını kaldır`}
          title="Bağlantıyı kaldır"
        >
          <X size={12} />
        </button>
      )}
    </span>
  )
}
