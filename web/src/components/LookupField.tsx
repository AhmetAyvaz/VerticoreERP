import { useCallback, useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { createPortal } from 'react-dom'

export interface LookupColumn<T> {
  header: string
  render: (item: T) => ReactNode
  /** CSS grid-template-columns hücresi, örn. '110px' veya '1fr' (varsayılan '1fr'). */
  width?: string
  align?: 'left' | 'right'
}

/**
 * bkz. PROGRESS madde 234 - "searchable multi-column lookup grid": kullanıcı gerçek bir ERP
 * kullanıcısı gibi ekranları gezip Cari/Ürün/Depo/Kasa-Banka seçim alanlarında SADECE isim
 * görüldüğünü, ayırt edici bilgi (kod/VKN/bakiye/tip) olmadığını denetletti.
 *
 * <p>`SearchableSelect.tsx`'in KANITLANMIŞ iskeletini (portal + `recomputePos` ile scroll/
 * resize'da yeniden konumlanma + dropUp mantığı, click-outside, klavye navigasyonu, "Form
 * Submit Guard") BİREBİR temel alır - tek fark `getLabel: (item)=>string` yerine `columns`
 * dizisiyle HİZALI birden fazla alan gösterir. Dış sarmalayıcı BİLİNÇLİ olarak
 * `SearchableSelect` ile AYNI `searchable-select`/`searchable-select-table-cell` sınıf
 * adını kullanır - `index.css`'teki mevcut TÜM form/tablo bağlamı genişlik/hizalama
 * kuralları (`.card-field-grid > label > .searchable-select`, `.items-table td > ...` vb.)
 * otomatik uygulanır, yeni bir sınıf/kural GEREKMEZ; yalnızca açılır MENÜ (`.lookup-grid-*`)
 * yeni, hizalı-kolon bir görünüm kullanır.
 */
export function LookupField<T>({
  options,
  getId,
  columns,
  getDisplayLabel,
  searchText,
  value,
  onChange,
  placeholder,
  required,
  tableCell,
  disabled,
}: {
  options: T[]
  getId: (item: T) => number
  columns: LookupColumn<T>[]
  /** Kapalıyken input'ta gösterilen tek satırlık metin (örn. "kod - isim"). */
  getDisplayLabel: (item: T) => string
  /** Arama metni; verilmezse `getDisplayLabel` kullanılır. */
  searchText?: (item: T) => string
  value: number | '' | undefined
  onChange: (id: number) => void
  placeholder?: string
  required?: boolean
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

  const MENU_MAX_HEIGHT = 280

  const recomputePos = useCallback(() => {
    const rect = inputRef.current?.getBoundingClientRect()
    if (!rect) return
    const spaceBelow = window.innerHeight - rect.bottom
    const menuHeight = Math.min(menuRef.current?.scrollHeight ?? MENU_MAX_HEIGHT, MENU_MAX_HEIGHT)
    const dropUp = spaceBelow < menuHeight + 8 && rect.top > spaceBelow
    // bkz. SearchableSelect.tsx AYNI mantık - menü input'un genişliğinden dar OLMASIN (hizalı
    // kolonlar dar bir input'a sıkışmasın diye minimum genişlik garanti edilir), sağa taşarsa içeri çekilir.
    const width = Math.max(rect.width, 420)
    const maxLeft = window.innerWidth - width - 8
    const left = Math.min(rect.left, Math.max(8, maxLeft))
    setMenuPos({
      top: dropUp ? rect.top - menuHeight - 2 : rect.bottom + 2,
      left,
      width,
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

  const needle = query.toLowerCase()
  // bkz. DataTable.tsx AYNI arama deseni - düz .toLowerCase() (Türkçe "I problem" için bilinçli).
  const filtered = options.filter((o) => (searchText ? searchText(o) : getDisplayLabel(o)).toLowerCase().includes(needle))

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
      // bkz. SearchableSelect.tsx "Form Submit Guard" - menü açıkken Enter DAİMA burada tüketilir.
      e.preventDefault()
      e.stopPropagation()
      if (filtered.length > 0) selectAt(highlighted)
    } else if (e.key === 'Escape') {
      setOpen(false)
      setQuery('')
    }
  }

  const gridTemplateColumns = columns.map((c) => c.width ?? '1fr').join(' ')

  const menu =
    open && menuPos
      ? createPortal(
          <div
            ref={menuRef}
            className="lookup-grid-menu"
            style={{
              position: 'fixed',
              top: menuPos.top,
              left: menuPos.left,
              width: menuPos.width,
              maxHeight: MENU_MAX_HEIGHT,
              zIndex: 9999,
            }}
          >
            <div className="lookup-grid-header" style={{ gridTemplateColumns }}>
              {columns.map((c, i) => (
                <div key={i} className="lookup-grid-cell" style={{ textAlign: c.align ?? 'left' }}>
                  {c.header}
                </div>
              ))}
            </div>
            <div className="lookup-grid-rows">
              {filtered.length === 0 && <div className="searchable-select-empty">Sonuç bulunamadı</div>}
              {filtered.map((o, i) => (
                <div
                  key={getId(o)}
                  className={`lookup-grid-row${i === highlighted ? ' lookup-grid-row-highlighted' : ''}`}
                  style={{ gridTemplateColumns }}
                  onMouseEnter={() => setHighlighted(i)}
                  onMouseDown={(e) => {
                    e.preventDefault()
                    selectAt(i)
                  }}
                >
                  {columns.map((c, ci) => (
                    <div key={ci} className="lookup-grid-cell" style={{ textAlign: c.align ?? 'left' }}>
                      {c.render(o)}
                    </div>
                  ))}
                </div>
              ))}
            </div>
          </div>,
          document.body,
        )
      : null

  return (
    <div className={`searchable-select${tableCell ? ' searchable-select-table-cell' : ''}`} ref={containerRef}>
      <input
        ref={inputRef}
        type="text"
        value={open ? query : selected ? getDisplayLabel(selected) : ''}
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
