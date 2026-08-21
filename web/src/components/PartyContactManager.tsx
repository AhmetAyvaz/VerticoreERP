import { Trash2 } from 'lucide-react'
import type { PartyContact } from '../api/types'

const JOB_TITLE_SUGGESTIONS = ['Finans Sorumlusu', 'Satin Alma', 'Depo Sorumlusu', 'Genel Mudur', 'Muhasebe', 'Lojistik']

/**
 * bkz. GÖREV bölüm 4.A (madde 44) - Müşteri/Tedarikçi Tanımlama'nın yeni
 * "İletişim Kişileri" bölümü. TAMAMEN KONTROLLU (controlled) - `PartyAddressManager`
 * ile AYNI desen: `value`/`onChange` ile üst formun state'inin bir parçası,
 * Kaydet'e basılana kadar yerel state'te yönetilir, tek bir POST/PUT
 * payload'ında (`contacts[]`) backend'e gönderilir (bkz. `PartyContactUpsertService`).
 *
 * <p>Her satır DAİMA doğrudan düzenlenebilir (bkz. GÖREV bölüm 4 - ayrı bir
 * "Düzenle" tetikleyicisi YOK, `PartyAddressManager`'ın eski "tıkla-aç" deseninin
 * AKSİNE - bu görevin "dinamik satır/kart ekleme" ifadesiyle daha tutarlı).
 *
 * <p>"Birincil İletişim Kişisi Mi?" - exclusive: bir satır işaretlenince
 * DİĞER TÜM satırların bayrağı istemci tarafında da anında `false`'a çekilir
 * (nihai kural yine sunucuda `PartyContactUpsertService` ile tekrar zorlanır).
 */
export function PartyContactManager({ value, onChange }: { value: PartyContact[]; onChange: (next: PartyContact[]) => void }) {
  const update = (index: number, patch: Partial<PartyContact>) => {
    onChange(value.map((c, i) => (i === index ? { ...c, ...patch } : c)))
  }

  const setPrimary = (index: number) => {
    onChange(value.map((c, i) => ({ ...c, isPrimary: i === index })))
  }

  const add = () => {
    onChange([...value, { fullName: '', jobTitle: '', email: '', phone: '', phoneExtension: '', isPrimary: value.length === 0 }])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
  }

  return (
    <div>
      {value.length === 0 && <div className="dynamic-row-empty">Henuz iletisim kisisi eklenmedi.</div>}
      <div className="dynamic-row-list">
        {value.map((contact, index) => (
          <div key={contact.id ?? `new-${index}`} className="dynamic-row-card">
            <div className="dynamic-row-card-header">
              <span className="dynamic-row-card-badge">Iletisim Kisisi {index + 1}</span>
              <button type="button" className="btn btn-danger btn-sm" onClick={() => remove(index)} title="Sil">
                <Trash2 size={14} />
              </button>
            </div>
            <div className="form-grid-2">
              <label>
                Ad Soyad <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={contact.fullName} onChange={(e) => update(index, { fullName: e.target.value })} required />
              </label>
              <label>
                Unvan / Gorev
                <input
                  value={contact.jobTitle ?? ''}
                  onChange={(e) => update(index, { jobTitle: e.target.value })}
                  list={`job-title-suggestions-${index}`}
                  placeholder="orn. Finans Sorumlusu"
                />
                <datalist id={`job-title-suggestions-${index}`}>
                  {JOB_TITLE_SUGGESTIONS.map((s) => (
                    <option key={s} value={s} />
                  ))}
                </datalist>
              </label>
              <label>
                E-Posta
                <input type="email" value={contact.email ?? ''} onChange={(e) => update(index, { email: e.target.value })} />
              </label>
              <label>
                Telefon
                <input value={contact.phone ?? ''} onChange={(e) => update(index, { phone: e.target.value })} />
              </label>
              <label>
                Dahili No
                <input value={contact.phoneExtension ?? ''} onChange={(e) => update(index, { phoneExtension: e.target.value })} maxLength={10} placeholder="orn. 105" />
              </label>
              <label className="field-checkbox form-col-span-2">
                <input type="checkbox" checked={contact.isPrimary ?? false} onChange={() => setPrimary(index)} />
                Birincil Iletisim Kisisi Mi?
              </label>
            </div>
          </div>
        ))}
      </div>
      <button type="button" className="btn btn-secondary" style={{ marginTop: 'var(--space-4)' }} onClick={add}>
        + Yeni Iletisim Kisisi Ekle
      </button>
    </div>
  )
}
