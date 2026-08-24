import { useEffect, useRef, useState, type KeyboardEvent } from 'react'

/**
 * bkz. GÖREV bölüm 3.B.2 - "Kullanıcı arama kutusuna 'İstiridye' yazdığında
 * sistem arka planda ID path'i çözerek tam yolu listeleyecek ve tek tıkla
 * seçtirecektir." Jenerik, tek-değerli bir Autocomplete/Searchable Select -
 * hem `ProductForm`daki Kategori seçiminde (bkz. CategorySelect.tsx, ince
 * bir sarmalayıcı) hem Fatura/İrsaliye ürün seçim satırlarında (bkz.
 * SalesInvoiceFormPage/PurchaseInvoiceFormPage/DeliveryNoteFormPage) aynı
 * bileşen kullanılır. Native `<select>`in yerini yalnızca bu 4 noktada
 * alır - diğer tüm `<select>` kullanımlarına dokunulmadı.
 *
 * bkz. GÖREV bölüm 2 (UI/UX Hataları) - `tableCell` açıkken menü artık
 * `.searchable-select`in içine `position:absolute` ile DEĞİL, `position:fixed`
 * (ekran koordinatlarından, `getBoundingClientRect` ile hesaplanan) olarak
 * render edilir - DataTable'ın kendi kolon-gorunurlugu popover'i (bkz.
 * DataTable.tsx `grid-columns-menu`) ile AYNI teknik: `.items-table` gibi bir
 * tablo satırının/hücresinin `overflow` sınırından bağımsız olarak üst
 * katmanda (`z-index:9999`) açılır, altı kesilmez. Klavye ile Yukarı/Aşağı/
 * Enter/Escape desteği de bu görevle eklendi - ÖZELLİKLE Enter tuşu menü
 * açıkken `preventDefault()` ile yakalanır ki bir `<form>` içindeki bu
 * input'ta Enter'a basmak (satır seçmek amacıyla) formu ERKENDEN submit
 * ETMESİN (bkz. GÖREV "Form Submit Guard").
 */
export function SearchableSelect<T>({
  options,
  getId,
  getLabel,
  value,
  onChange,
  placeholder,
  required,
  tableCell,
  disabled,
}: {
  options: T[]
  getId: (item: T) => number
  getLabel: (item: T) => string
  value: number | '' | undefined
  onChange: (id: number) => void
  placeholder?: string
  required?: boolean
  /** bkz. GÖREV bölüm 2 - tablo hücresi (satır yüksekliğine hapsolan) içinde kullanılıyorsa true. */
  tableCell?: boolean
  /** bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
   * Salt Okunur (TASLAK olmayan belge) formlarında bu seçim de disabled olmalıdır. */
  disabled?: boolean
}) {
  const selected = options.find((o) => getId(o) === value)
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [highlighted, setHighlighted] = useState(0)
  const [menuPos, setMenuPos] = useState<{ top: number; left: number; width: number } | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)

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

  // bkz. yorum - DataTable.tsx'teki gerçek çark-popover kırpması düzeltmesiyle (bkz.
  // PROGRESS.md madde 40) AYNI teknik: fixed konumlandırma, `overflow`lu bir
  // kapsayıcının kırpmasından bağımsızdır.
  const openMenu = () => {
    setOpen(true)
    setQuery('')
    setHighlighted(0)
    if (tableCell) {
      const rect = inputRef.current?.getBoundingClientRect()
      if (rect) setMenuPos({ top: rect.bottom + 2, left: rect.left, width: rect.width })
    }
  }

  // bkz. DataTable.tsx'teki AYNI arama deseni - duz .toLowerCase() (varsayilan yerel ayar)
  // kullanilir. `.toLocaleLowerCase('tr')` BILINCLI OLARAK KULLANILMADI: Turkce yerel
  // ayarinda BUYUK 'I' kucuk 'i' DEGIL noktasiz 'ı'ya donusur (bkz. "Turkish I problem") -
  // bu, ASCII 'I' ile yazilmis bir kategori adinin ('Istiridye' gibi) sade 'i' ile aranince
  // ESLESMEMESINE yol acan gercek bir hataydi (Playwright/gercek Chrome ile bulundu).
  const filtered = options.filter((o) => getLabel(o).toLowerCase().includes(query.toLowerCase()))

  const selectAt = (index: number) => {
    const opt = filtered[index]
    if (!opt) return
    onChange(getId(opt))
    setOpen(false)
    setQuery('')
  }

  const onKeyDown = (e: KeyboardEvent<HTMLInputElement>) => {
    if (!open) return
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      setHighlighted((h) => Math.min(h + 1, Math.max(filtered.length - 1, 0)))
    } else if (e.key === 'ArrowUp') {
      e.preventDefault()
      setHighlighted((h) => Math.max(h - 1, 0))
    } else if (e.key === 'Enter') {
      // bkz. GÖREV bölüm 2 (Form Submit Guard) - menü acikken Enter DAIMA burada
      // tuketilir; formun kendi submit'i asla bu tusla erkenden tetiklenmez.
      e.preventDefault()
      e.stopPropagation()
      if (filtered.length > 0) selectAt(highlighted)
    } else if (e.key === 'Escape') {
      setOpen(false)
      setQuery('')
    }
  }

  const menu = open && (
    <div
      className="searchable-select-menu"
      style={tableCell && menuPos ? { position: 'fixed', top: menuPos.top, left: menuPos.left, width: menuPos.width } : undefined}
    >
      {filtered.length === 0 && <div className="searchable-select-empty">Sonuc bulunamadi</div>}
      {filtered.map((o, i) => (
        <div
          key={getId(o)}
          className={`searchable-select-option${i === highlighted ? ' searchable-select-option-highlighted' : ''}`}
          onMouseEnter={() => setHighlighted(i)}
          onMouseDown={(e) => {
            e.preventDefault()
            selectAt(i)
          }}
        >
          {getLabel(o)}
        </div>
      ))}
    </div>
  )

  return (
    <div className={`searchable-select${tableCell ? ' searchable-select-table-cell' : ''}`} ref={containerRef}>
      <input
        ref={inputRef}
        type="text"
        value={open ? query : selected ? getLabel(selected) : ''}
        placeholder={placeholder ?? 'Ara...'}
        required={required && !selected}
        disabled={disabled}
        onFocus={disabled ? undefined : openMenu}
        onChange={(e) => {
          setQuery(e.target.value)
          setHighlighted(0)
        }}
        onKeyDown={onKeyDown}
      />
      {menu}
    </div>
  )
}
