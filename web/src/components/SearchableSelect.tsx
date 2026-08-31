import { useCallback, useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent } from 'react'
import { createPortal } from 'react-dom'

/**
 * Jenerik, tek-değerli Autocomplete/Searchable Select - Kategori seçimi (CategorySelect.tsx),
 * Fatura/İrsaliye ürün seçim satırları ve Yevmiye Fişi hesap kodu hücresi bu bileşeni paylaşır.
 *
 * bkz. PROGRESS madde 115 alan 4.A/4.B - "dropdown aşağı kayıyor" hatası: menü artık HER
 * modda `document.body`'ye portal ile render edilir (hiçbir ata `overflow`/`transform`/`filter`
 * kırpmasına takılmaz) ve konumu (a) açılışta `requestAnimationFrame` ile, (b) açıkken
 * `scroll` (capture) + `resize` olaylarında YENİDEN hesaplanır (odaklanınca input viewport'a
 * kayarken bayat `getBoundingClientRect` sorunu çözüldü); alt kenara sığmıyorsa yukarı açılır.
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
  /** Tablo hücresi (satır yüksekliğine hapsolan) içinde kullanılıyorsa true - yalnızca menü
   * genişliğini input'a eşitlemek için; konumlandırma artık her iki modda AYNIdır. */
  tableCell?: boolean
  disabled?: boolean
}) {
  const selected = options.find((o) => getId(o) === value)
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [highlighted, setHighlighted] = useState(0)
  const [menuPos, setMenuPos] = useState<{ top: number; left: number; width: number; dropUp: boolean } | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)

  const MENU_MAX_HEIGHT = 240

  const recomputePos = useCallback(() => {
    const rect = inputRef.current?.getBoundingClientRect()
    if (!rect) return
    const spaceBelow = window.innerHeight - rect.bottom
    const menuHeight = Math.min(menuRef.current?.scrollHeight ?? MENU_MAX_HEIGHT, MENU_MAX_HEIGHT)
    const dropUp = spaceBelow < menuHeight + 8 && rect.top > spaceBelow
    setMenuPos({
      top: dropUp ? rect.top - menuHeight - 2 : rect.bottom + 2,
      left: rect.left,
      width: rect.width,
      dropUp,
    })
  }, [])

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      const target = e.target as Node
      if (
        containerRef.current && !containerRef.current.contains(target) &&
        menuRef.current && !menuRef.current.contains(target)
      ) {
        setOpen(false)
        setQuery('')
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  // bkz. sınıf yorumu - açıkken scroll/resize'da yeniden konumla.
  useEffect(() => {
    if (!open) return
    const handler = () => recomputePos()
    window.addEventListener('scroll', handler, true)
    window.addEventListener('resize', handler)
    return () => {
      window.removeEventListener('scroll', handler, true)
      window.removeEventListener('resize', handler)
    }
  }, [open, recomputePos])

  useLayoutEffect(() => {
    if (open) {
      requestAnimationFrame(recomputePos)
    }
  }, [open, query, recomputePos])

  const openMenu = () => {
    setOpen(true)
    setQuery('')
    setHighlighted(0)
  }

  // bkz. DataTable.tsx AYNI arama deseni - düz .toLowerCase() (Türkçe "I problem" için bilinçli).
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
      // bkz. Form Submit Guard - menü açıkken Enter DAİMA burada tüketilir.
      e.preventDefault()
      e.stopPropagation()
      if (filtered.length > 0) selectAt(highlighted)
    } else if (e.key === 'Escape') {
      setOpen(false)
      setQuery('')
    }
  }

  const menu =
    open && menuPos
      ? createPortal(
          <div
            ref={menuRef}
            className={`searchable-select-menu${tableCell ? ' searchable-select-menu-cell' : ''}`}
            style={{
              position: 'fixed',
              top: menuPos.top,
              left: menuPos.left,
              width: menuPos.width,
              maxHeight: MENU_MAX_HEIGHT,
              zIndex: 9999,
            }}
          >
            {filtered.length === 0 && <div className="searchable-select-empty">Sonuç bulunamadı</div>}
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
          </div>,
          document.body,
        )
      : null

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
