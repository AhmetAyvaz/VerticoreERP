import { Trash2 } from 'lucide-react'
import { useState } from 'react'
import { apiClient } from '../api/client'
import type { ProductBarcode } from '../api/types'

const DESCRIPTION_SUGGESTIONS = ['Tedarikci Koli Barkodu', 'Kutu Barkodu', 'Eski Urun Barkodu', 'Palet Barkodu']

export type GenerationStatus = 'idle' | 'loading' | 'success' | 'retrying' | 'error'

/**
 * bkz. GÖREV bölüm 2 (madde 45) - Ürün Kartı'nın "Barkod Yönetimi" bölümü.
 * TAMAMEN KONTROLLU (controlled) - `PartyContactManager` ile AYNI desen.
 * `index:0`daki Sistem Barkodu (varsa) her zaman ayrı bir rozet/pill
 * satırıyla en üstte, salt-okunur olarak gösterilir; geri kalan (Harici/
 * Tedarikçi) satırlar DAİMA düzenlenebilir. Çakışma kontrolü (`onBlur`)
 * ve "Ana Barkod" exclusive radio mantığı üst bileşenden (`ProductFormPage`)
 * gelen callback'lerle yönetilir - bu bileşen yalnızca render/etkileşim.
 */
export function ProductBarcodeManager({
  value,
  onChange,
  generationStatus,
  generationMessage,
  productId,
  onDuplicateCheck,
}: {
  value: ProductBarcode[]
  onChange: (next: ProductBarcode[]) => void
  generationStatus: GenerationStatus
  generationMessage?: string
  productId?: number
  /** bkz. GÖREV bölüm 3.1 - `onBlur` anlık çakışma kontrolü; sonucu üst bileşene bildirir (Kaydet'i engellemek için). */
  onDuplicateCheck: (index: number, conflictMessage: string | null) => void
}) {
  const [checking, setChecking] = useState<Record<number, boolean>>({})
  const [conflicts, setConflicts] = useState<Record<number, string | null>>({})

  const systemRow = value.find((b) => b.sourceType === 'SYSTEM')
  const manualRows = value.filter((b) => b.sourceType === 'MANUAL');
  // bkz. yorum - manuel satirlarin gercek `value` dizisindeki index'i (silme/guncelleme icin gerekli).
  const manualIndexes = value.map((b, i) => (b.sourceType === 'MANUAL' ? i : -1)).filter((i) => i !== -1)

  const update = (index: number, patch: Partial<ProductBarcode>) => {
    onChange(value.map((b, i) => (i === index ? { ...b, ...patch } : b)))
  }

  const setPrimary = (index: number) => {
    onChange(value.map((b, i) => ({ ...b, isPrimary: i === index })))
  }

  const add = () => {
    onChange([...value, { barcode: '', sourceType: 'MANUAL', description: '', isPrimary: value.length === 0 }])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
    setConflicts((prev) => {
      const next = { ...prev }
      delete next[index]
      return next
    })
    onDuplicateCheck(index, null)
  }

  const checkDuplicate = async (index: number, barcode: string) => {
    if (!barcode.trim()) {
      setConflicts((prev) => ({ ...prev, [index]: null }))
      onDuplicateCheck(index, null)
      return
    }
    setChecking((prev) => ({ ...prev, [index]: true }))
    try {
      const res = await apiClient.get<{ conflict: boolean; conflictingProductName?: string }>('/api/inventory/products/barcodes/check', {
        params: { barcode: barcode.trim(), excludeProductId: productId },
      })
      const message = res.data.conflict
        ? `Bu barkod "${res.data.conflictingProductName}" stok kartında zaten eşleştirilmiş!`
        : null
      setConflicts((prev) => ({ ...prev, [index]: message }))
      onDuplicateCheck(index, message)
    } finally {
      setChecking((prev) => ({ ...prev, [index]: false }))
    }
  }

  return (
    <div>
      {generationStatus !== 'idle' && (
        <div className={`barcode-status-pill barcode-status-${generationStatus}`}>
          {generationStatus === 'loading' && '⏳ Sistem Barkodu Oluşturuluyor...'}
          {generationStatus === 'retrying' && '⚠️ Mükerrer Önleniyor, Yeniden Deneniyor...'}
          {generationStatus === 'success' && systemRow && `✓ Sistem Barkodu Üretildi: ${systemRow.barcode}`}
          {generationStatus === 'error' && `❌ ${generationMessage ?? 'Sistem barkodu üretilemedi'}`}
        </div>
      )}
      {generationStatus === 'idle' && systemRow && (
        <div className="barcode-status-pill barcode-status-success">✓ Sistem Barkodu: {systemRow.barcode}</div>
      )}
      {!systemRow && generationStatus === 'idle' && (
        <p className="form-hint">Kategori seçildiğinde Sistem Barkodu otomatik üretilecektir.</p>
      )}

      {manualRows.length > 0 && (
        <div className="dynamic-row-list" style={{ marginTop: 'var(--space-4)' }}>
          {manualIndexes.map((index) => {
            const row = value[index]
            const conflict = conflicts[index]
            return (
              <div key={row.id ?? `manual-${index}`} className="dynamic-row-card">
                <div className="dynamic-row-card-header">
                  <span className="dynamic-row-card-badge">Harici Barkod</span>
                  <button type="button" className="btn btn-danger btn-sm" onClick={() => remove(index)} title="Sil">
                    <Trash2 size={14} />
                  </button>
                </div>
                <div className="form-grid-2">
                  <label>
                    Barkod <span style={{ color: 'var(--color-danger)' }}>*</span>
                    <input
                      value={row.barcode}
                      onChange={(e) => update(index, { barcode: e.target.value })}
                      onBlur={(e) => checkDuplicate(index, e.target.value)}
                      className={conflict ? 'field-error' : undefined}
                      required
                      placeholder="Barkod okuyucu ile okutun veya elle girin"
                    />
                    {checking[index] && <span className="form-hint">Kontrol ediliyor...</span>}
                    {conflict && <span className="form-error">❌ {conflict}</span>}
                  </label>
                  <label>
                    Barkod Tipi / Aciklama
                    <input
                      value={row.description ?? ''}
                      onChange={(e) => update(index, { description: e.target.value })}
                      list={`barcode-desc-suggestions-${index}`}
                      placeholder="orn. Tedarikci Koli Barkodu"
                    />
                    <datalist id={`barcode-desc-suggestions-${index}`}>
                      {DESCRIPTION_SUGGESTIONS.map((s) => (
                        <option key={s} value={s} />
                      ))}
                    </datalist>
                  </label>
                  <label className="field-checkbox form-col-span-2">
                    <input type="checkbox" checked={row.isPrimary ?? false} onChange={() => setPrimary(index)} />
                    Ana Barkod Yap
                  </label>
                </div>
              </div>
            )
          })}
        </div>
      )}

      <button type="button" className="btn btn-secondary" style={{ marginTop: 'var(--space-4)' }} onClick={add}>
        + Disaridan / Tedarikci Barkodu Eslestir
      </button>
    </div>
  )
}
