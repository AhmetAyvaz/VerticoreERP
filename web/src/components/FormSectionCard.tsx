import { HelpButton } from '../help/HelpButton'
import type { LucideIcon } from 'lucide-react'
import { forwardRef, type ReactNode } from 'react'

/**
 * bkz. GÖREV bölüm 3.2 (madde 44) - "Modern Kart Yapısı": her form bölümü
 * daima açık (akordeon YOK), beyaz, ince kenarlıklı, hafif yuvarlatılmış
 * köşeli bir Div bloğu - üstünde belirgin bir ikon + başlık.
 *
 * bkz. kullanıcı talebi (5. tur) - `flat` verilirse kutu (arka plan/kenarlık/gölge) tamamen
 * kalkar, bölüm düz bir başlık + ince ayırıcı çizgiyle akan bir doküman bölümüne dönüşür
 * (bkz. `.form-section-flow`, index.css) - çok-kartlı grid/masonry paketleme sorununun kök
 * nedenini (farklı yükseklikte kutuları yan yana sığdırma) YAPISAL olarak ortadan kaldırır.
 */
export const FormSectionCard = forwardRef<
  HTMLDivElement,
  { icon?: LucideIcon; title: string; description?: string; children: ReactNode; className?: string; flat?: boolean; helpKey?: string }
>(function FormSectionCard({ icon: Icon, title, description, children, className, flat, helpKey }, ref) {
  return (
    <div className={`form-section-card${flat ? ' form-section-flow' : ''}${className ? ` ${className}` : ''}`} ref={ref}>
      <div className="form-section-card-header">
        {Icon && (
          <span className="form-section-card-icon">
            <Icon size={16} strokeWidth={2} />
          </span>
        )}
        <h3 className="form-section-card-title">{title}</h3>
        {helpKey && <HelpButton helpKey={helpKey} />}
      </div>
      {description && <p className="form-section-card-description">{description}</p>}
      {flat ? <div className="form-section-flow-body">{children}</div> : children}
    </div>
  )
})
