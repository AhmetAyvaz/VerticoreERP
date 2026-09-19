import { useEffect, useRef, useState } from 'react'
import { MessageSquare } from 'lucide-react'

/**
 * bkz. PROGRESS madde 155 FAZ 4 (MASTER ERP FORM SPEC bölüm 1.10 / 2.B) — Satır Bazlı Not.
 * Tabloyu dikeyde GENİŞLETMEZ: İşlem kolonunda 💬 ikonu; tıklanınca popover açılır. Not varsa
 * ikon renkli/dolu gözükür.
 */
export function LineNotePopover({
  value,
  onChange,
  disabled,
}: {
  value: string
  onChange: (v: string) => void
  disabled?: boolean
}) {
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const has = (value ?? '').trim().length > 0

  useEffect(() => {
    if (!open) return
    const onDoc = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', onDoc)
    return () => document.removeEventListener('mousedown', onDoc)
  }, [open])

  return (
    <div ref={ref} style={{ position: 'relative', display: 'inline-block' }}>
      <button
        type="button"
        className="icon-btn"
        title={has ? `Satır notu: ${value}` : 'Satır notu ekle'}
        onClick={() => setOpen((o) => !o)}
        style={{ color: has ? 'var(--color-primary, #2563eb)' : undefined }}
      >
        <MessageSquare size={15} fill={has ? 'currentColor' : 'none'} />
      </button>
      {open && (
        <div
          style={{
            position: 'absolute',
            right: 0,
            zIndex: 50,
            background: 'var(--color-surface, #fff)',
            border: '1px solid var(--color-border, #E2E8F0)',
            borderRadius: 8,
            padding: 8,
            width: 260,
            boxShadow: '0 8px 24px rgba(0,0,0,0.12)',
          }}
        >
          <textarea
            autoFocus
            rows={3}
            value={value ?? ''}
            disabled={disabled}
            placeholder="Satır açıklaması / not…"
            onChange={(e) => onChange(e.target.value)}
            style={{ width: '100%', resize: 'vertical' }}
          />
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 4 }}>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => setOpen(false)}>
              Kapat
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
