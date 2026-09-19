import type { LucideIcon } from 'lucide-react'
import { ArrowDown, ExternalLink, GitBranch } from 'lucide-react'
import { Modal } from './Modal'

export interface TraceStep {
  key: string
  icon: LucideIcon
  colorClass: string
  typeLabel: string
  number: string
  /** bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt bölüm
   * 4 - Yevmiye Kaydı ekranındaki Bağlı Belgeler listesiyle AYNI veri modeli: tarih + tutar. */
  date?: string
  amount?: number
  /** Modalı açan satırın kendisi - vurgulanır. */
  current?: boolean
  /** Verilirse satır tıklanabilir olur (yeni sekmede ilgili evraka geçiş) - GÖREV'in "Tıklandığında
   * ilgili evrağa geçiş imkanı sağlanacaktır" gereksinimi. */
  onOpen?: () => void
}

const money = (n?: number) => (n == null ? null : `${n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} TRY`)

/**
 * bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt bölüm 4
 * "Bağlı Evraklar Modalı Dönüşümü (Yevmiye Kaydı Modeli)" - Satış/Satın Alma/Stok Hareketleri
 * sayfalarının `[🔗 Bağlı Evraklar]` aksiyonunda açılan, evrakın bağlı olduğu zinciri gösteren
 * PAYLAŞILAN bileşen. Veri modeli artık `JournalEntryTraceability.tsx`nin (Yevmiye Kaydı
 * ekranının Bağlı Belgeler paneli) "tarih, evrak no, tutar + tıklanabilir geçiş" üçlüsüyle
 * BİREBİR aynı alanları taşır (`date`/`amount`/`onOpen`).
 *
 * <p>Bilinçli tasarım uyarlaması: `JournalEntryTraceability`nin TAM sayfa genişliğindeki
 * stepper+genişletilmiş-kart düzeni (ürün kalemleri dahil) bu bileşenin yaşadığı KOMPAKT Modal
 * bağlamı için orantısız olurdu - aynı veri üçlüsü (tarih/evrak no/tutar) ve tıklanabilir geçiş
 * davranışı KORUNARAK, dikey ok-bağlantılı bir LİSTE'ye (GÖREV'in kendi "liste halinde
 * sunulacaktır" ifadesiyle TUTARLI) yoğunlaştırıldı.
 *
 * <p>GÖREV'in "Teklif -> Sipariş -> İrsaliye -> Fatura -> Yevmiye Fişi" zinciri bu projede
 * OLMAYAN bir Teklif/Sipariş modülü varsayıyor (bkz. PROGRESS.md madde 89/90) - zincir GERÇEKTEN
 * VAR OLAN bağlantılara (İrsaliye<->Fatura, İade->Orijinal Fatura, Fatura/İade->kendi Yevmiye
 * Fişi) uyarlandı.
 */
export function LinkedDocumentsModal({ steps, onClose }: { steps: TraceStep[]; onClose: () => void }) {
  return (
    <Modal title="Bağlı Evraklar" onClose={onClose}>
      <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'stretch', gap: 0 }}>
        {steps.map((step, idx) => {
          const StepIcon = step.icon
          const amountLabel = money(step.amount)
          const content = (
            <>
              <span className={`kpi-card-icon ${step.colorClass}`} style={{ width: 32, height: 32 }}>
                <StepIcon size={16} />
              </span>
              <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minWidth: 0 }}>
                <span style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--color-text-muted)', textTransform: 'uppercase' }}>
                  {step.typeLabel}
                </span>
                <span style={{ fontWeight: 600 }}>{step.number}</span>
              </div>
              {step.date && <span className="form-hint">{new Date(step.date).toLocaleDateString('tr-TR')}</span>}
              {amountLabel && <span style={{ fontWeight: 600, minWidth: '110px', textAlign: 'right' }}>{amountLabel}</span>}
              {step.onOpen && <ExternalLink size={14} style={{ color: 'var(--color-text-muted)', flexShrink: 0 }} />}
            </>
          )
          return (
            <div key={step.key} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
              {step.onOpen ? (
                <button
                  type="button"
                  onClick={step.onOpen}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.6rem',
                    width: '100%',
                    padding: '0.6rem 0.8rem',
                    borderRadius: 'var(--radius-md, 8px)',
                    border: step.current ? '2px solid var(--color-primary, #2563eb)' : '1px solid var(--color-border)',
                    background: step.current ? 'rgba(79, 70, 229, 0.06)' : 'var(--color-surface, #fff)',
                    cursor: 'pointer',
                    textAlign: 'left',
                    font: 'inherit',
                  }}
                >
                  {content}
                </button>
              ) : (
                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.6rem',
                    width: '100%',
                    padding: '0.6rem 0.8rem',
                    borderRadius: 'var(--radius-md, 8px)',
                    border: step.current ? '2px solid var(--color-primary, #2563eb)' : '1px solid var(--color-border)',
                    background: step.current ? 'rgba(79, 70, 229, 0.06)' : 'var(--color-surface, #fff)',
                  }}
                >
                  {content}
                </div>
              )}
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
