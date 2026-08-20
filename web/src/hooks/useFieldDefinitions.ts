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
