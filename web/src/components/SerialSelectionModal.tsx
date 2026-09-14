import { useState } from 'react'
import { Modal } from './Modal'

/**
 * bkz. PROGRESS madde 184 - kit/BOM bileşen lot/seri seçimi VE kit-dışı (plain) SERIAL takipli
 * kalemde miktar>1 iken çoklu seri no toplama - TEK genel modal, iki senaryoyu da kapsar (var
 * olan ekranlarda birebir emsal yoktu - bkz. plan dosyası). LOT/LOT_EXPIRY slot'ta Lot No
 * varsayılan olarak opsiyoneldir (boş = FEFO, ÇIKIŞ yönü için anlamlı); SERIAL slot'ta
 * `requiredQty` kadar seri no HER ZAMAN ZORUNLUDUR, tekrarsız. bkz. PROGRESS madde 185 - GİRİŞ
 * yönünde (iade/restore) FEFO anlamsızdır, bu yüzden `lotRequired: true` ile Lot No da zorunlu
 * kılınabilir (madde 185'in {@code KitComponentService.restoreInbound} kuralıyla tutarlı).
 */
export type SerialSlot = {
  key: string
  label: string
  requiredQty: number
  trackingType: 'SERIAL' | 'LOT' | 'LOT_EXPIRY'
  initialLotNo?: string | null
  initialSerialNumbers?: string[] | null
  lotRequired?: boolean
}

export type SerialSelectionResult = {
  key: string
  lotNo?: string | null
  serialNumbers?: string[] | null
}

export function SerialSelectionModal({
  title,
  slots,
  onClose,
  onSave,
}: {
  title: string
  slots: SerialSlot[]
  onClose: () => void
  onSave: (results: SerialSelectionResult[]) => void
}) {
  const [values, setValues] = useState<Record<string, { lotNo: string; serials: string[] }>>(() =>
    Object.fromEntries(
      slots.map((s) => [
        s.key,
        {
          lotNo: s.initialLotNo ?? '',
          serials:
            s.initialSerialNumbers && s.initialSerialNumbers.length === s.requiredQty
              ? [...s.initialSerialNumbers]
              : Array.from({ length: s.requiredQty }, () => ''),
        },
      ]),
    ),
  )

  const updateSerial = (key: string, idx: number, value: string) => {
    setValues((prev) => {
      const arr = [...prev[key].serials]
      arr[idx] = value
      return { ...prev, [key]: { ...prev[key], serials: arr } }
    })
  }
  const updateLot = (key: string, value: string) => {
    setValues((prev) => ({ ...prev, [key]: { ...prev[key], lotNo: value } }))
  }

  const slotIsValid = (s: SerialSlot) => {
    if (s.trackingType === 'SERIAL') {
      const serials = (values[s.key]?.serials ?? []).map((x) => x.trim()).filter(Boolean)
      return serials.length === s.requiredQty && new Set(serials).size === serials.length
    }
    if (s.lotRequired) {
      return (values[s.key]?.lotNo ?? '').trim().length > 0
    }
    return true
  }
  const isValid = slots.every(slotIsValid)

  const handleSave = () => {
    if (!isValid) return
    const results: SerialSelectionResult[] = slots.map((s) => {
      if (s.trackingType === 'SERIAL') {
        return { key: s.key, serialNumbers: values[s.key].serials.map((x) => x.trim()).filter(Boolean) }
      }
      const lotNo = values[s.key].lotNo.trim()
      return { key: s.key, lotNo: lotNo || null }
    })
    onSave(results)
  }

  return (
    <Modal title={title} onClose={onClose}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
        {slots.map((s) => {
          const valid = slotIsValid(s)
          return (
            <div key={s.key} style={{ display: 'flex', flexDirection: 'column', gap: '0.4rem' }}>
              <label style={{ fontWeight: 600 }}>
                {s.label}
                {s.trackingType === 'SERIAL'
                  ? ` — ${s.requiredQty} adet Seri No gerekli`
                  : s.lotRequired
                    ? ' — Lot/Parti No (zorunlu)'
                    : ' — Lot/Parti No (boş = FEFO)'}
              </label>
              {s.trackingType === 'SERIAL' ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '0.35rem' }}>
                  {Array.from({ length: s.requiredQty }).map((_, idx) => (
                    <input
                      key={idx}
                      type="text"
                      placeholder={`Seri No #${idx + 1}`}
                      value={values[s.key]?.serials[idx] ?? ''}
                      onChange={(e) => updateSerial(s.key, idx, e.target.value)}
                    />
                  ))}
                </div>
              ) : (
                <input
                  type="text"
                  placeholder={s.lotRequired ? 'Lot/Parti No (zorunlu)' : 'Lot/Parti No (boş bırakılırsa FEFO uygulanır)'}
                  value={values[s.key]?.lotNo ?? ''}
                  onChange={(e) => updateLot(s.key, e.target.value)}
                />
              )}
              {!valid && (
                <span className="form-hint" style={{ color: 'var(--color-danger, #c0392b)' }}>
                  {s.trackingType === 'SERIAL'
                    ? `${s.requiredQty} adet farklı, boş olmayan Seri No girilmeli.`
                    : 'Lot/Parti No zorunludur.'}
                </span>
              )}
            </div>
          )
        })}
        <div className="card-actions" style={{ marginTop: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            Vazgeç
          </button>
          <button type="button" className="btn btn-primary" disabled={!isValid} onClick={handleSave}>
            Kaydet
          </button>
        </div>
      </div>
    </Modal>
  )
}
