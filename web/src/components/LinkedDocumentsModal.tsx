import type { LucideIcon } from 'lucide-react'
import { ArrowDown, GitBranch } from 'lucide-react'
import { Modal } from './Modal'

export interface TraceStep {
  key: string
  icon: LucideIcon
  colorClass: string
  typeLabel: string
  number: string
  statusLabel?: string
  /** Modalı açan satırın kendisi - vurgulanır. */
  current?: boolean
}

/**
 * bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 1 "İlişkili Evrak Modalı
 * (Traceability)" - her satırın `[🔗 Bağlı Evraklar]` aksiyonunda açılan, evrakın bağlı olduğu
 * zinciri dikey bir ağaç (tree) olarak gösteren PAYLAŞILAN bileşen (Satış/Satın Alma/Stok
 * Hareketleri sayfalarının ÜÇÜ de bunu kullanır - GÖREV'in ortak UI/UX standardı gereği tek
 * yerde yazılır).
 *
 * GÖREV'in "Teklif -> Sipariş -> İrsaliye -> Fatura" zinciri bu projede OLMAYAN bir Teklif/Sipariş
 * modülü varsayıyor (serp-spec.md'de bu kavramlar hiç yok - bkz. PROGRESS.md madde 89). Zincir bu
 * yüzden GERÇEKTEN VAR OLAN bağlantılara uyarlandı: İrsaliye <-> Fatura (Invoice/DeliveryNote'un
 * zaten taşıdığı `linkedDeliveryNoteId(s)`/`linkedInvoiceId` alanları, "SERP UI Refactoring...
 * Multi-Despatch Invoicing" master promptundan) ve İade -> Orijinal Fatura
 * (`CreditNote.originalInvoiceId`). Bağlı evrak yoksa zincir yalnızca "current" adımı içerir.
 */
export function LinkedDocumentsModal({ steps, onClose }: { steps: TraceStep[]; onClose: () => void }) {
  return (
    <Modal title="Bağlı Evraklar" onClose={onClose}>
      <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 0 }}>
        {steps.map((step, idx) => {
          const StepIcon = step.icon
          return (
            <div key={step.key} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: '0.6rem',
                  width: '100%',
                  padding: '0.6rem 0.8rem',
                  borderRadius: 'var(--radius-md, 8px)',
                  border: step.current ? '2px solid var(--color-primary, #4f46e5)' : '1px solid var(--color-border)',
                  background: step.current ? 'rgba(79, 70, 229, 0.06)' : 'var(--color-surface, #fff)',
                }}
              >
                <span className={`kpi-card-icon ${step.colorClass}`} style={{ width: 32, height: 32 }}>
                  <StepIcon size={16} />
                </span>
                <div style={{ display: 'flex', flexDirection: 'column' }}>
                  <span style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--color-text-muted)', textTransform: 'uppercase' }}>
                    {step.typeLabel}
                  </span>
                  <span style={{ fontWeight: 600 }}>{step.number}</span>
                </div>
                {step.statusLabel && (
                  <span className="status-badge status-badge-gray" style={{ marginLeft: 'auto' }}>
                    {step.statusLabel}
                  </span>
                )}
              </div>
              {idx < steps.length - 1 && (
                <div style={{ padding: '0.3rem 0', color: 'var(--color-text-muted)' }}>
                  <ArrowDown size={16} />
                </div>
              )}
            </div>
          )
        })}
        {steps.length <= 1 && (
          <p className="form-hint" style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', marginTop: '0.5rem' }}>
            <GitBranch size={14} /> Bu evraka bağlı başka bir evrak bulunamadı.
          </p>
        )}
      </div>
    </Modal>
  )
}
