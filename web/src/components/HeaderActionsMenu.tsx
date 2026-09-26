import { ChevronDown } from 'lucide-react'
import { useRef, useState, type ReactNode } from 'react'
import { PortalMenu } from './PortalMenu'

export interface HeaderMenuItem {
  key: string
  label: string
  icon?: ReactNode
  onClick: () => void
  disabled?: boolean
}

/**
 * Ekran standardı (docs/EKRAN_STANDARDI.md A.2): başlıkta birden çok ikincil eylem varsa hepsi tek bir
 * "İşlemler ▾" menüsünde toplanır; birincil düğme ("+ Yeni …") menünün yanında tek başına durur.
 * Görünüm `ExcelDataOperationsDropdown` / `BulkInvoiceActionsBar` ile aynıdır (`btn-secondary` + `PortalMenu`).
 */
export function HeaderActionsMenu({ items, label = 'İşlemler' }: { items: HeaderMenuItem[]; label?: string }) {
  const triggerRef = useRef<HTMLButtonElement>(null)
  const [open, setOpen] = useState(false)

  return (
    <>
      <button ref={triggerRef} type="button" className="btn btn-secondary no-print" onClick={() => setOpen((v) => !v)}>
        {label} <ChevronDown size={14} />
      </button>
      <PortalMenu open={open} anchorRef={triggerRef} onClose={() => setOpen(false)} align="right" minWidth={240}>
        {items.map((it) => (
          <button
            key={it.key}
            type="button"
            className="dropdown-item"
            disabled={it.disabled}
            onClick={() => {
              setOpen(false)
              it.onClick()
            }}
          >
            {it.icon} {it.label}
          </button>
        ))}
      </PortalMenu>
    </>
  )
}
