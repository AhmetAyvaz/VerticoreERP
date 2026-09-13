import { useMemo, useState } from 'react'
import type { Order } from '../../api/types'
import { Modal } from '../../components/Modal'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { qty } from './orderShared'

type Target = 'delivery-note' | 'invoice'

export interface ConvertExtraFields {
  vehiclePlate?: string
  carrierTaxNumber?: string
  carrierTitle?: string
  driverName?: string
  actualShipDate?: string
}

/**
 * bkz. PROGRESS madde 116 bölüm 10/14 - Sipariş → İrsaliye/Fatura dönüşümünde KISMİ sevkiyat:
 * kullanıcı kalem başına dönüştürülecek miktarı seçer (varsayılan = kalan). Sipariş miktarını
 * (kalan) aşamaz - hem burada hem backend'de guard.
 *
 * <p>bkz. canlı bulgu (kullanıcı) - "Dönüştür" ile "Belge Çağır" AYNI dinamiğe sahip olmalı: bu
 * modal artık gerçek İrsaliye formuyla AYNI `field_definitions` kaynağını (useFieldDefinitions)
 * okuyup, şirket ayarında zorunlu/aktif kılınan Araç Plakası/Taşıyıcı VKN/Fiili Sevk Tarihi gibi
 * alanları burada, aynı adımda sorar - hiçbir alan aktif değilse (çoğu şirket) modal eskisi gibi
 * hızlı kalır, sıfır ekstra sürtünme. Nihai doğrulama yine backend'de (aynı
 * FieldDefinitionValidationService) tekrarlanır - burası yalnızca UX kolaylığı.
 */
export function OrderConvertModal({
  order,
  target,
  kind,
  onClose,
  onConvert,
}: {
  order: Order
  target: Target
  kind: 'SALES' | 'PURCHASE'
  onClose: () => void
  onConvert: (lines: { orderItemId: number; quantity: number }[], extra: ConvertExtraFields) => Promise<void>
}) {
  const done = (it: Order['items'][number]) =>
    kind === 'SALES' ? Number(it.dispatchedQuantity ?? 0) : Number(it.receivedQuantity ?? 0)
  const remaining = (it: Order['items'][number]) => Number(it.quantity ?? 0) - done(it)

  const eligible = useMemo(() => order.items.filter((it) => remaining(it) > 0), [order.items])

  const [amounts, setAmounts] = useState<Record<number, string>>(() =>
    Object.fromEntries(eligible.map((it) => [it.id!, String(remaining(it))])),
  )
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const titleWord = target === 'delivery-note' ? 'İrsaliye' : 'Fatura'
  const qtyWord = kind === 'SALES' ? (target === 'delivery-note' ? 'Sevk' : 'Fatura') : (target === 'delivery-note' ? 'Mal Kabul' : 'Fatura')

  // bkz. sınıf yorumu - yalnızca İrsaliye hedefinde (canlı bulgunun kapsamı); Fatura hedefinde
  // eksik olabilecek tek alanlar (invoice_profile/invoice_type) backend'de zaten varsayılanla dolar.
  const screenKey = kind === 'SALES' ? 'sales.delivery_notes.form' : 'purchases.delivery_notes.form'
  const { fields } = useFieldDefinitions(target === 'delivery-note' ? screenKey : '')
  const vehiclePlateActive = target === 'delivery-note' && isFieldActive(fields, 'vehicle_plate')
  const vehiclePlateRequired = isFieldRequired(fields, 'vehicle_plate')
  const carrierTaxNumberActive = target === 'delivery-note' && isFieldActive(fields, 'carrier_tax_number')
  const carrierTaxNumberRequired = isFieldRequired(fields, 'carrier_tax_number')
  const actualShipDateActive = target === 'delivery-note' && isFieldActive(fields, 'actual_ship_date')
  const actualShipDateRequired = isFieldRequired(fields, 'actual_ship_date')
  const showExtraFields = vehiclePlateActive || carrierTaxNumberActive || actualShipDateActive

  const [vehiclePlate, setVehiclePlate] = useState('')
  const [carrierTaxNumber, setCarrierTaxNumber] = useState('')
  const [carrierTitle, setCarrierTitle] = useState('')
  const [driverName, setDriverName] = useState('')
  const [actualShipDate, setActualShipDate] = useState('')

  const submit = async () => {
    setError(null)
    const lines: { orderItemId: number; quantity: number }[] = []
    for (const it of eligible) {
      const v = Number(amounts[it.id!] ?? 0)
      if (v <= 0) continue
      if (v > remaining(it)) {
        setError(`${it.productName ?? 'Kalem'}: ${qtyWord} miktarı kalan (${qty(remaining(it))}) miktarını aşamaz.`)
        return
      }
      lines.push({ orderItemId: it.id!, quantity: v })
    }
    if (lines.length === 0) {
      setError('En az bir kalem için miktar girilmelidir.')
      return
    }
    if (vehiclePlateRequired && !vehiclePlate.trim()) {
      setError('Araç Plakası zorunludur.')
      return
    }
    if (carrierTaxNumberRequired && !carrierTaxNumber.trim()) {
      setError('Taşıyıcı VKN/TCKN zorunludur.')
      return
    }
    if (actualShipDateRequired && !actualShipDate) {
      setError('Fiili Sevk Tarihi/Saati zorunludur.')
      return
    }
    setSubmitting(true)
    try {
      await onConvert(lines, {
        vehiclePlate: vehiclePlate.trim() || undefined,
        carrierTaxNumber: carrierTaxNumber.trim() || undefined,
        carrierTitle: carrierTitle.trim() || undefined,
        driverName: driverName.trim() || undefined,
        actualShipDate: actualShipDate || undefined,
      })
      onClose()
    } catch (e: any) {
      setError(e?.response?.data?.message ?? e?.response?.data?.error ?? 'Dönüşüm başarısız.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal title={`${order.orderNumber} → ${titleWord} Taslağı`} onClose={onClose} wide>
      <p className="form-hint" style={{ marginTop: 0 }}>
        Kalem başına dönüştürülecek miktarı belirleyin. Stok hareketi bu adımda DEĞİL, oluşan {titleWord}'nin onayında işlenir.
      </p>
      <div style={{ width: '100%', overflowX: 'auto' }}>
        <table className="items-table" style={{ minWidth: '600px' }}>
          <thead>
            <tr>
              <th style={{ width: '40%' }}>ÜRÜN</th>
              <th>SİPARİŞ MİK.</th>
              <th>{kind === 'SALES' ? 'SEVK EDİLEN' : 'ALINAN'}</th>
              <th>KALAN</th>
              <th>{qtyWord.toUpperCase()} MİKTARI</th>
            </tr>
          </thead>
          <tbody>
            {eligible.map((it) => (
              <tr key={it.id}>
                <td>{it.productName ?? `#${it.productId}`}</td>
                <td style={{ textAlign: 'right' }}>{qty(it.quantity)}</td>
                <td style={{ textAlign: 'right' }}>{qty(done(it))}</td>
                <td style={{ textAlign: 'right' }}>{qty(remaining(it))}</td>
                <td>
                  <input
                    type="number"
                    step="0.001"
                    min={0}
                    max={remaining(it)}
                    value={amounts[it.id!] ?? ''}
                    onChange={(e) => setAmounts((p) => ({ ...p, [it.id!]: e.target.value }))}
                    style={{ width: '110px' }}
                  />
                </td>
              </tr>
            ))}
            {eligible.length === 0 && (
              <tr>
                <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Dönüştürülecek kalan kalem yok.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {showExtraFields && (
        <div className="card-field-grid" style={{ marginTop: '1rem' }}>
          {vehiclePlateActive && (
            <label>
              Araç Plakası{vehiclePlateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
              <input value={vehiclePlate} onChange={(e) => setVehiclePlate(e.target.value)} placeholder="34 ABC 123" />
            </label>
          )}
          {carrierTaxNumberActive && (
            <label>
              Taşıyıcı VKN/TCKN{carrierTaxNumberRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
              <input value={carrierTaxNumber} onChange={(e) => setCarrierTaxNumber(e.target.value.replace(/\D/g, ''))} maxLength={11} />
            </label>
          )}
          {(vehiclePlateActive || carrierTaxNumberActive) && (
            <label>
              Taşıyıcı Firma İsmi
              <input value={carrierTitle} onChange={(e) => setCarrierTitle(e.target.value)} />
            </label>
          )}
          {(vehiclePlateActive || carrierTaxNumberActive) && (
            <label>
              Şoför Adı Soyadı
              <input value={driverName} onChange={(e) => setDriverName(e.target.value)} />
            </label>
          )}
          {actualShipDateActive && (
            <label>
              Fiili Sevk Tarihi/Saati{actualShipDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
              <input type="datetime-local" value={actualShipDate} onChange={(e) => setActualShipDate(e.target.value)} />
            </label>
          )}
        </div>
      )}
      {error && (
        <div className="status-badge status-cancelled" style={{ display: 'block', marginTop: '0.75rem', padding: '0.5rem 0.75rem' }}>
          {error}
        </div>
      )}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem' }}>
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={submitting}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" onClick={submit} disabled={submitting || eligible.length === 0}>
          {submitting ? 'Oluşturuluyor...' : `${titleWord} Taslağı Oluştur`}
        </button>
      </div>
    </Modal>
  )
}
