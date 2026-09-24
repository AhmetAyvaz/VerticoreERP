import { useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { FieldDefinition } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'
import { screensForModule } from './screenRegistry'

const SCOPE_LABELS: Record<FieldDefinition['fieldScope'], string> = {
  HEADER: 'Genel',
  LINE_ITEM: 'Kalem',
  LIST_COLUMN: 'Liste Kolonu',
}
const TYPES: FieldDefinition['fieldType'][] = ['TEXT', 'NUMBER', 'DATE', 'DROPDOWN', 'READ_ONLY_STATUS']

/**
 * bkz. serp-spec.md SS1 madde 11 (Alan Tanimi Tek Form Kaynagi) + SS4.
 * `existing` verilmezse yeni alan tanimi (Ekran/Kapsam/Tip dahil hepsi
 * girilir), verilirse yalnizca kurallar (Aktif/Zorunlu/Kisit/Raporda
 * Gorunsun) duzenlenir - Ekran/Alan Adi/Kapsam/Tip olusturma aninda
 * sabitlenir (SettingsParameterForm'daki "en azindan Deger" deseniyle
 * ayni mantik).
 */
export function FieldDefinitionForm({
  module,
  existing,
  defaultScreenKey,
  onSaved,
}: {
  module: string
  existing?: FieldDefinition
  defaultScreenKey?: string
  onSaved: () => void
}) {
  const screens = screensForModule(module)
  const [fieldLabel, setFieldLabel] = useState(existing?.fieldLabel ?? '')
  const [description, setDescription] = useState(existing?.description ?? '')
  const [screenKey, setScreenKey] = useState(existing?.screenKey ?? defaultScreenKey ?? screens[0]?.screenKey ?? '')
  const [fieldScope, setFieldScope] = useState<FieldDefinition['fieldScope']>(existing?.fieldScope ?? 'HEADER')
  const [fieldType, setFieldType] = useState<FieldDefinition['fieldType']>(existing?.fieldType ?? 'TEXT')
  const [dropdownOptions, setDropdownOptions] = useState(existing?.dropdownOptions ?? '')
  const [isActive, setIsActive] = useState(existing?.isActive ?? true)
  const [isRequired, setIsRequired] = useState(existing?.isRequired ?? false)
  const [minValue, setMinValue] = useState(existing?.minValue?.toString() ?? '')
  const [maxValue, setMaxValue] = useState(existing?.maxValue?.toString() ?? '')
  const [exactLength, setExactLength] = useState(existing?.exactLength?.toString() ?? '')
  const [formatPattern, setFormatPattern] = useState(existing?.formatPattern ?? '')
  const [showInReport, setShowInReport] = useState(existing?.showInReport ?? true)
  const { showNotification } = useNotification()

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const payload = {
      description: description || undefined,
      dropdownOptions: fieldType === 'DROPDOWN' ? dropdownOptions : undefined,
      isActive,
      isRequired,
      minValue: minValue === '' ? undefined : Number(minValue),
      maxValue: maxValue === '' ? undefined : Number(maxValue),
      exactLength: exactLength === '' ? undefined : Number(exactLength),
      formatPattern: formatPattern || undefined,
      showInReport,
    }
    try {
      if (existing) {
        await apiClient.put(`/api/field-definitions/${existing.id}`, payload)
      } else {
        await apiClient.post('/api/field-definitions', { screenKey, fieldLabel, fieldScope, fieldType, ...payload })
      }
      showNotification({ type: 'success', title: 'Alan Tanımı Kaydedildi', message: `${fieldLabel} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Alan Tanımı Kaydedilemedi', message: err.response?.data?.message ?? 'Alan tanımı kaydedilemedi' })
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      <label>
        Alan Adı
        <input value={fieldLabel} onChange={(e) => setFieldLabel(e.target.value)} disabled={!!existing} required />
      </label>
      <label>
        Açıklama
        <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Bu alanin ne için kullanıldığı" />
      </label>
      <label>
        Ekran
        <select value={screenKey} onChange={(e) => setScreenKey(e.target.value)} disabled={!!existing} required>
          {screens.map((s) => (
            <option key={s.screenKey} value={s.screenKey}>
              {s.screenLabel}
            </option>
          ))}
        </select>
      </label>
      <label>
        Kapsam
        <select value={fieldScope} onChange={(e) => setFieldScope(e.target.value as FieldDefinition['fieldScope'])} disabled={!!existing}>
          {(Object.keys(SCOPE_LABELS) as FieldDefinition['fieldScope'][]).map((s) => (
            <option key={s} value={s}>
              {SCOPE_LABELS[s]}
            </option>
          ))}
        </select>
      </label>
      <label>
        Tip
        <select value={fieldType} onChange={(e) => setFieldType(e.target.value as FieldDefinition['fieldType'])} disabled={!!existing}>
          {TYPES.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      </label>
      {fieldType === 'DROPDOWN' && (
        <label>
          Secenekler (virgülle ayrilmis)
          <input
            value={dropdownOptions}
            onChange={(e) => setDropdownOptions(e.target.value)}
            placeholder="AKTIF,PASIF,BEKLEMEDE"
          />
        </label>
      )}
      {fieldType === 'NUMBER' && (
        <div className="card-field-grid">
          <label>
            Min Değer
            <input type="number" value={minValue} onChange={(e) => setMinValue(e.target.value)} />
          </label>
          <label>
            Max Değer
            <input type="number" value={maxValue} onChange={(e) => setMaxValue(e.target.value)} />
          </label>
        </div>
      )}
      {fieldType === 'TEXT' && (
        <label>
          Tam Uzunluk
          <input type="number" value={exactLength} onChange={(e) => setExactLength(e.target.value)} />
        </label>
      )}
      {fieldType === 'DATE' && (
        <label>
          Format Deseni
          <input value={formatPattern} onChange={(e) => setFormatPattern(e.target.value)} placeholder="dd.MM.yyyy" />
        </label>
      )}
      <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
        <input
          type="checkbox"
          checked={isActive}
          onChange={(e) => setIsActive(e.target.checked)}
          disabled={!!existing?.isLocked}
        />
        Aktif mi
        {existing?.isLocked && (
          <span style={{ color: '#666', fontSize: '0.85em' }}>
            (sistem tarafından kilitlendi, değiştirilemez)
          </span>
        )}
      </label>
      <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
        <input type="checkbox" checked={isRequired} onChange={(e) => setIsRequired(e.target.checked)} />
        Zorunlu mu
      </label>
      {existing?.conditionalOnFieldKey && (
        <p style={{ color: '#666', fontSize: '0.85em' }}>
          Bu alanin zorunlulugu "{existing.conditionalOnFieldKey}" alaninin degerine ({existing.conditionalLengthRequired}{' '}
          hane) gore otomatik hesaplanir; yukaridaki "Zorunlu mu" degeri yalnizca o alan bos oldugunda gecerlidir.
        </p>
      )}
      <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
        <input type="checkbox" checked={showInReport} onChange={(e) => setShowInReport(e.target.checked)} />
        Raporda Gorunsun mu
      </label>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
