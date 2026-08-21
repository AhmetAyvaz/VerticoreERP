import { useEffect, useRef, useState } from 'react'

/**
 * bkz. GÖREV bölüm 3.B.2 - "Kullanıcı arama kutusuna 'İstiridye' yazdığında
 * sistem arka planda ID path'i çözerek tam yolu listeleyecek ve tek tıkla
 * seçtirecektir." Jenerik, tek-değerli bir Autocomplete/Searchable Select -
 * hem `ProductForm`daki Kategori seçiminde (bkz. CategorySelect.tsx, ince
 * bir sarmalayıcı) hem Fatura/İrsaliye ürün seçim satırlarında (bkz.
 * SalesInvoiceFormPage/PurchaseInvoiceFormPage/DeliveryNoteFormPage) aynı
 * bileşen kullanılır. Native `<select>`in yerini yalnızca bu 4 noktada
 * alır - diğer tüm `<select>` kullanımlarına dokunulmadı.
 */
export function SearchableSelect<T>({
  options,
  getId,
  getLabel,
  value,
  onChange,
  placeholder,
  required,
}: {
  options: T[]
  getId: (item: T) => number
  getLabel: (item: T) => string
  value: number | '' | undefined
  onChange: (id: number) => void
  placeholder?: string
  required?: boolean
}) {
  const selected = options.find((o) => getId(o) === value)
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false)
        setQuery('')
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  // bkz. DataTable.tsx'teki AYNI arama deseni - duz .toLowerCase() (varsayilan yerel ayar)
  // kullanilir. `.toLocaleLowerCase('tr')` BILINCLI OLARAK KULLANILMADI: Turkce yerel
  // ayarinda BUYUK 'I' kucuk 'i' DEGIL noktasiz 'ı'ya donusur (bkz. "Turkish I problem") -
  // bu, ASCII 'I' ile yazilmis bir kategori adinin ('Istiridye' gibi) sade 'i' ile aranince
  // ESLESMEMESINE yol acan gercek bir hataydi (Playwright/gercek Chrome ile bulundu).
  const filtered = options.filter((o) => getLabel(o).toLowerCase().includes(query.toLowerCase()))

  return (
    <div className="searchable-select" ref={containerRef}>
      <input
        type="text"
        value={open ? query : (selected ? getLabel(selected) : '')}
        placeholder={placeholder ?? 'Ara...'}
        required={required && !selected}
        onFocus={() => {
          setOpen(true)
          setQuery('')
        }}
        onChange={(e) => setQuery(e.target.value)}
      />
      {open && (
        <div className="searchable-select-menu">
          {filtered.length === 0 && <div className="searchable-select-empty">Sonuc bulunamadi</div>}
          {filtered.map((o) => (
            <div
              key={getId(o)}
              className="searchable-select-option"
              onMouseDown={(e) => {
                e.preventDefault()
                onChange(getId(o))
                setOpen(false)
                setQuery('')
              }}
            >
              {getLabel(o)}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
