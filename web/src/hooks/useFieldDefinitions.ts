import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { FieldDefinition } from '../api/types'

/**
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13. Bir ekranin field_definitions
 * kurallarini (GET /api/config/fields?screen_key=...) okuyup gercek
 * formların (Musteri/Fatura/Urun/Tedarikci vb.) dinamik render/validation
 * icin kullanmasini saglar. DB'de o ekrana ait hic kayit yoksa (henuz
 * Kurulum'dan tanimlanmamis) `fields` bos dizi doner - asagidaki yardimci
 * fonksiyonlar bu durumda hepsini "aktif, zorunlu degil, kisitsiz" kabul
 * eder (fallback), boylece sistem cokmez/kilitlenmez.
 */
export function useFieldDefinitions(screenKey: string) {
  const [fields, setFields] = useState<FieldDefinition[]>([])
  const [loaded, setLoaded] = useState(false)

  useEffect(() => {
    let cancelled = false
    setLoaded(false)
    apiClient
      .get<FieldDefinition[]>('/api/config/fields', { params: { screen_key: screenKey } })
      .then((res) => {
        if (!cancelled) {
          setFields(res.data)
          setLoaded(true)
        }
      })
      .catch(() => {
        if (!cancelled) {
          setFields([])
          setLoaded(true)
        }
      })
    return () => {
      cancelled = true
    }
  }, [screenKey])

  return { fields, loaded }
}

const find = (fields: FieldDefinition[], fieldKey: string): FieldDefinition | undefined =>
  fields.find((f) => f.fieldKey === fieldKey)

/** Kayit yoksa varsayilan: aktif (true). */
export function isFieldActive(fields: FieldDefinition[], fieldKey: string): boolean {
  const f = find(fields, fieldKey)
  return f ? f.isActive !== false : true
}

/** Kayit yoksa varsayilan: zorunlu degil (false). */
export function isFieldRequired(fields: FieldDefinition[], fieldKey: string): boolean {
  const f = find(fields, fieldKey)
  return f ? f.isRequired === true : false
}

/** bkz. PROGRESS.md madde 34 - Sekmeli form UI'sinin bir alani hangi sekmede
 * gosterecegini group_key'den okur (bkz. V15, GENERAL/CONTACT/FINANCE vb.). */
export function getFieldGroup(fields: FieldDefinition[], fieldKey: string): string | undefined {
  return find(fields, fieldKey)?.groupKey ?? undefined
}

/**
 * bkz. V11 (conditional_on_field_key/conditional_length_required) - Bireysel/Kurumsal (TCKN/VKN)
 * turu kosullu zorunluluk kurallari icin. `currentValues` o an formdaki diger alanlarin CANLI
 * degerlerini field_key'e gore tasir (orn. { tax_number: '1234567890' }). Referans alan doluysa,
 * onun DEGER UZUNLUGU conditional_length_required'e esit mi diye bakilir ve bu, statik
 * isRequired'in YERINE gecer; referans alan bos/tanimsizsa statik isRequired'e dusulur - backend
 * FieldDefinitionValidationService.effectiveRequired ile birebir ayni mantik.
 */
export function isFieldRequiredEffective(
  fields: FieldDefinition[],
  fieldKey: string,
  currentValues: Record<string, string>,
): boolean {
  const f = find(fields, fieldKey)
  if (!f) return false
  if (f.conditionalOnFieldKey && f.conditionalLengthRequired != null) {
    const referenced = currentValues[f.conditionalOnFieldKey]
    if (referenced && referenced.trim() !== '') {
      return referenced.trim().length === f.conditionalLengthRequired
    }
  }
  return f.isRequired === true
}

export interface FieldConstraints {
  min?: number
  max?: number
  exactLength?: number
  pattern?: string
  dropdownOptions?: string[]
}

/** Kayit yoksa varsayilan: kisitsiz (bos obje). */
export function getFieldConstraints(fields: FieldDefinition[], fieldKey: string): FieldConstraints {
  const f = find(fields, fieldKey)
  if (!f) return {}
  return {
    min: f.minValue,
    max: f.maxValue,
    exactLength: f.exactLength,
    pattern: f.formatPattern,
    dropdownOptions: f.dropdownOptions ? f.dropdownOptions.split(',').map((s) => s.trim()) : undefined,
  }
}
