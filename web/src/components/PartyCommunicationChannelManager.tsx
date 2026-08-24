import { Trash2 } from 'lucide-react'
import type { PartyCommunicationChannel } from '../api/types'

const CONTACT_TYPE_LABELS: Record<PartyCommunicationChannel['contactType'], string> = {
  GENEL: 'Genel',
  FATURA: 'Fatura',
  MUHASEBE: 'Muhasebe',
  LOJISTIK: 'Lojistik',
}

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 7 -
 * `PartyContactManager` ile AYNI desen: statik tekli E-Posta/Telefon alanlarının yerine geçen
 * genel "İletişim" (departman/amaç bazlı) dinamik listesi - kişi bazlı "İletişim Kişileri"nden
 * (PartyContactManager) FARKLI, `fullName` içermez.
 */
export function PartyCommunicationChannelManager({
  value,
  onChange,
}: {
  value: PartyCommunicationChannel[]
  onChange: (next: PartyCommunicationChannel[]) => void
}) {
  const update = (index: number, patch: Partial<PartyCommunicationChannel>) => {
    onChange(value.map((c, i) => (i === index ? { ...c, ...patch } : c)))
  }

  const setDefault = (index: number) => {
    onChange(value.map((c, i) => ({ ...c, isDefault: i === index })))
  }

  const add = () => {
    onChange([...value, { contactType: 'GENEL', email: '', phone: '', phoneExtension: '', isDefault: value.length === 0 }])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
  }

  return (
    <div>
      {value.length === 0 && <div className="dynamic-row-empty">Henuz iletisim bilgisi eklenmedi.</div>}
      <div className="dynamic-row-list">
        {value.map((channel, index) => (
          <div key={channel.id ?? `new-${index}`} className="dynamic-row-card">
            <div className="dynamic-row-card-header">
              <span className="dynamic-row-card-badge">İletişim {index + 1}</span>
              <button type="button" className="btn btn-danger btn-sm" onClick={() => remove(index)} title="Sil">
                <Trash2 size={14} />
              </button>
            </div>
            <div className="form-grid-2">
              <label>
                İletişim Tipi
                <select
                  value={channel.contactType}
                  onChange={(e) => update(index, { contactType: e.target.value as PartyCommunicationChannel['contactType'] })}
                >
                  {Object.entries(CONTACT_TYPE_LABELS).map(([code, label]) => (
                    <option key={code} value={code}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                E-Posta Adresi
                <input type="email" value={channel.email ?? ''} onChange={(e) => update(index, { email: e.target.value })} />
              </label>
              <label>
                Telefon Numarası
                <input value={channel.phone ?? ''} onChange={(e) => update(index, { phone: e.target.value })} />
              </label>
              <label>
                Dahili No
                <input value={channel.phoneExtension ?? ''} onChange={(e) => update(index, { phoneExtension: e.target.value })} maxLength={10} />
              </label>
              <label className="field-checkbox form-col-span-2">
                <input type="radio" name="party-communication-channel-default" checked={channel.isDefault ?? false} onChange={() => setDefault(index)} />
                Varsayılan mı?
              </label>
            </div>
          </div>
        ))}
      </div>
      <button type="button" className="btn btn-secondary" style={{ marginTop: 'var(--space-4)' }} onClick={add}>
        + Yeni İletişim Bilgisi Ekle
      </button>
    </div>
  )
}
