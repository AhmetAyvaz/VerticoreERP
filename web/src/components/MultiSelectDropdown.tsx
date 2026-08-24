import Select, { type StylesConfig } from 'react-select'

export interface MultiSelectOption {
  value: number
  label: string
}

/**
 * bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
 * prompt bölüm 1 - "Dropdown / Select Taşma Çözümü": rapor filtre barlarındaki `Tedarikçi
 * Grubu`/`Müşteri Grubu` gibi çoklu seçim alanları eskiden native HTML `<select multiple>`
 * idi - dar bir alanda uzun liste render edildiğinde tablo/kart katmanlarının ALTINDA
 * kesiliyor/çakışıyordu. Bu bileşen `react-select`i `menuPortalTarget={document.body}` +
 * yüksek `z-index` (9999) ile GERÇEK bir DOM Portal'a render ederek bu taşma sorununu
 * KÖKTEN çözer - menü artık normal DOM akışının/`overflow`ının DIŞINDA, sayfanın en üstünde
 * açılır. Tüm 5 rapor filtre barında (Rapor 1/2/3 Satış + Rapor 1/2 Satın Alma) AYNI bileşen
 * kullanılır - kod tekrarı yok.
 */
const portalStyles: StylesConfig<MultiSelectOption, true> = {
  menuPortal: (base) => ({ ...base, zIndex: 9999 }),
  control: (base, state) => ({
    ...base,
    minHeight: '2.5rem', // h-10
    height: 'auto',
    fontSize: '0.875rem', // text-sm
    borderColor: state.isFocused ? 'var(--color-primary)' : 'var(--color-border-strong)',
    borderRadius: '0.5rem', // rounded-lg
    boxShadow: state.isFocused ? '0 0 0 2px var(--color-primary-bg-soft)' : 'none',
    ':hover': { borderColor: 'var(--color-primary)' },
  }),
  valueContainer: (base) => ({ ...base, padding: '0.1rem 0.5rem' }),
  placeholder: (base) => ({ ...base, color: 'var(--color-text-muted)', fontSize: '0.875rem' }),
  multiValue: (base) => ({ ...base, backgroundColor: 'var(--color-primary-bg-soft)', borderRadius: '0.35rem' }),
  multiValueLabel: (base) => ({ ...base, color: 'var(--color-primary)', fontSize: '0.78rem' }),
}

export function MultiSelectDropdown({
  options,
  value,
  onChange,
  placeholder = 'Tümü',
}: {
  options: MultiSelectOption[]
  value: number[]
  onChange: (ids: number[]) => void
  placeholder?: string
}) {
  const selected = options.filter((o) => value.includes(o.value))
  return (
    <Select<MultiSelectOption, true>
      isMulti
      options={options}
      value={selected}
      onChange={(selectedOptions) => onChange((selectedOptions ?? []).map((o) => o.value))}
      placeholder={placeholder}
      noOptionsMessage={() => 'Sonuç bulunamadı'}
      menuPortalTarget={document.body}
      styles={portalStyles}
      classNamePrefix="msd"
    />
  )
}
