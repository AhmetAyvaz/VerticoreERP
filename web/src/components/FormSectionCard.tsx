import type { LucideIcon } from 'lucide-react'
import { forwardRef, type ReactNode } from 'react'

/**
 * bkz. GÖREV bölüm 3.2 (madde 44) - "Modern Kart Yapısı": her form bölümü
 * daima açık (akordeon YOK), beyaz, ince kenarlıklı, hafif yuvarlatılmış
 * köşeli bir Div bloğu - üstünde belirgin bir ikon + başlık.
 */
export const FormSectionCard = forwardRef<
  HTMLDivElement,
  { icon?: LucideIcon; title: string; description?: string; children: ReactNode; className?: string }
>(function FormSectionCard({ icon: Icon, title, description, children, className }, ref) {
  return (
    <div className={`form-section-card${className ? ` ${className}` : ''}`} ref={ref}>
      <div className="form-section-card-header">
        {Icon && <Icon size={18} strokeWidth={2} />}
        <h3 className="form-section-card-title">{title}</h3>
      </div>
      {description && <p className="form-section-card-description">{description}</p>}
      {children}
    </div>
  )
})
