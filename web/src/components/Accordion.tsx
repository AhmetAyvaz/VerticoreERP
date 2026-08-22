import { ChevronDown } from 'lucide-react'
import { useState, type ReactNode } from 'react'

/**
 * bkz. "ERP Frontend UI/UX İyileştirmeleri" master prompt (bölüm 3.C/D) - Yevmiye Fişi
 * Detayı QuickDetailDrawer'ındaki Fatura Master ve İrsaliye Nested akordiyonları için genel
 * amaçlı, tekrar kullanılabilir bir akordiyon bileşeni.
 */
export function Accordion({ title, defaultOpen, children }: { title: ReactNode; defaultOpen?: boolean; children: ReactNode }) {
  const [open, setOpen] = useState(!!defaultOpen)
  return (
    <div className="accordion-item">
      <button type="button" className="accordion-header" onClick={() => setOpen((v) => !v)}>
        <ChevronDown size={15} strokeWidth={2} className={`accordion-chevron${open ? ' accordion-chevron-open' : ''}`} />
        <div className="accordion-header-content">{title}</div>
      </button>
      {open && <div className="accordion-body">{children}</div>}
    </div>
  )
}
