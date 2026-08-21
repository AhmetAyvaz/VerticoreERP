import { useVirtualizer } from '@tanstack/react-virtual'
import { useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react'

export type FilterType = 'text' | 'numberRange' | 'enum'

export interface ColumnDef<T> {
  key: string
  header: string
  /** Sirlama, arama ve sutun filtresi bu deger uzerinden calisir. */
  accessor: (row: T) => string | number | null | undefined
  /** Ozel gorunum (verilmezse accessor'un metne cevrilmis hali kullanilir). */
  render?: (row: T) => ReactNode
  filterType?: FilterType
  enumOptions?: string[]
  /** Ust arama kutusuna dahil mi (varsayilan: filterType === 'text'). */
  searchable?: boolean
  /** CSS Grid track genisligi (varsayilan: '1fr'). Sabit genislik icin orn. '140px'.
   * bkz. PROGRESS.md madde 40 - sabitlenen (pinned) kolonlarda kumulatif `left`
   * ofseti bu degerden hesaplanir, bu yuzden pinlenebilir kolonlarda sabit bir
   * piksel genisligi (orn. '140px') vermek onerilir. */
  width?: string
}

interface NumberRangeFilter {
  min?: number
  max?: number
}

type FilterValue = string | NumberRangeFilter | undefined

const DEFAULT_PINNED_WIDTH_PX = 160
const MAX_PINNED_COLUMNS = 3

interface StoredTableState {
  visibility: Record<string, boolean>
  pinned: string[]
}

interface DataTableProps<T> {
  rows: T[]
  columns: ColumnDef<T>[]
  getRowId: (row: T) => string | number
  /** Verilirse satir sonunda kalem (duzenle) ikonu gorunur. */
  onEdit?: (row: T) => void
  /** Verilirse satir sonunda cop kutusu (sil) ikonu gorunur. */
  onDelete?: (row: T) => void
  /** Ekrana ozel satir aksiyonlari (orn. "Iptal Et", durum degistirme
   * butonlari) - verilirse edit/delete ikonlarinin yaninda/yerine render
   * edilir. Hicbir aksiyon (onEdit/onDelete/renderRowActions) verilmezse
   * aksiyon sutunu hic gosterilmez (salt-okunur Hareketler ekranlari icin). */
  renderRowActions?: (row: T) => ReactNode
  /** Aksiyon sutunu genisligi (varsayilan: ikonlar icin 84px, ozel aksiyon varsa 220px). */
  actionsWidth?: string
  pageSize?: number
  searchPlaceholder?: string
  /** bkz. PROGRESS.md madde 40 - verilirse kolon gorunurlugu/sabitleme durumu
   * localStorage'da bu anahtar altinda kalici tutulur (kolon kumesi degisirse
   * otomatik varsayilana doner - bkz. AdvancedDataGrid'deki ayni self-healing
   * desen). Verilmezse durum yalnizca bellekte (sayfa yenilenince sifirlanir). */
  storageKey?: string
  /** Ilk acilista (kayitli durum yoksa) sabit baslayacak kolonlar (en fazla 3). */
  defaultPinnedKeys?: string[]
  /** Ilk acilista (kayitli durum yoksa) gizli baslayacak kolonlar (verilmezse tumu gorunur baslar). */
  defaultHiddenKeys?: string[]
}

const DEFAULT_ACTIONS_COLUMN_WIDTH = '84px'
const CUSTOM_ACTIONS_COLUMN_WIDTH = '220px'

/**
 * bkz. docs/ui-patterns.md SS3/SS4 (Standart Liste Sayfasi Sablonu +
 * Tablo Mekanigi). Tum Liste ekranlari bu bileseni kullanir; arama,
 * siralama, sayfalama, sutun bazli filtre ve sanallastirma burada bir
 * kere yazilir.
 *
 * bkz. PROGRESS.md madde 40 - Dinamik Kolon Sabitleme (Pinning) + Carh
 * (Gear) ikonuyla Kolon Gorunurlugu buraya (TEK, paylasilan bilesen) eklendi
 * - boylece bu bileseni kullanan TUM liste ekranlarina (Musteri/Tedarikci
 * dahil, eskiden ayri AdvancedDataGrid.tsx kullaniyordu - bkz. madde 40
 * "tablo mimarisi birlestirme" karari) otomatik yayilir, ekran basina tekrar
 * yazilmaz. Islemler kolonu HER ZAMAN sagda sabit (sticky right); digerleri
 * kullanicinin basliktaki pin ikonuna tiklamasiyla sola sabitlenir (en fazla
 * 3 - mizanpaj emniyeti). Carh (gear) ikonu Islemler basligi icine
 * yerlestirilir (aksiyon sutunu yoksa bile gorunurluk kontrolu icin kucuk
 * bir sticky-right "araclar" sutunu render edilir).
 *
 * Onemli: header ve govde satirlari native HTML <table> DEGIL, CSS Grid
 * ile hizalanir ve TEK bir `gridTemplateColumns` degerini paylasir (bkz.
 * asagidaki `gridTemplateColumns` degiskeni). Once <table>/<tbody> ile
 * denenmisti; sanallastirma icin her satira ayri ayri `display: table`
 * verilince her satir kendi basina izole bir mini-tabloya donusuyor ve
 * sutun genisliklerini yalnizca kendi hucrelerine gore hesapliyordu -
 * bu da header'in genislikleriyle (ve satirlarin birbiriyle) hizasinin
 * bozulmasina yol aciyordu, ozellikle bir sutunun filtre kutusu acilip
 * header hucresinin icerigi/yuksekligi degisince. CSS Grid'de tum
 * satirlar (header dahil) ayni `gridTemplateColumns` string'ini
 * kullandigi icin bu sinif hatasi yapisal olarak imkansiz hale gelir.
 * (bkz. madde 39 - table-layout:fixed + overflow:visible sticky notu -
 * CSS Grid'de bu Chrome kisitlamalari GECERLI DEGIL, `position: sticky`
 * dogrudan grid item'larda sorunsuz calisir.)
 */
export function DataTable<T>({
  rows,
  columns,
  getRowId,
  onEdit,
  onDelete,
  renderRowActions,
  actionsWidth,
  pageSize = 50,
  searchPlaceholder,
  storageKey,
  defaultPinnedKeys,
  defaultHiddenKeys,
}: DataTableProps<T>) {
  const [search, setSearch] = useState('')
  const [sort, setSort] = useState<{ key: string; direction: 'asc' | 'desc' } | null>(null)
  const [filters, setFilters] = useState<Record<string, FilterValue>>({})
  const [hoveredKey, setHoveredKey] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [columnsMenuOpen, setColumnsMenuOpen] = useState(false)
  const [menuPos, setMenuPos] = useState<{ top: number; right: number } | null>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const gearBtnRef = useRef<HTMLButtonElement>(null)

  const allKeys = useMemo(() => columns.map((c) => c.key), [columns])

  const loadStoredState = (): StoredTableState => {
    const defaultState: StoredTableState = {
      visibility: Object.fromEntries(allKeys.map((k) => [k, !defaultHiddenKeys?.includes(k)])),
      pinned: (defaultPinnedKeys ?? []).filter((k) => allKeys.includes(k)).slice(0, MAX_PINNED_COLUMNS),
    }
    if (!storageKey) return defaultState
    try {
      const raw = localStorage.getItem(storageKey)
      if (raw) {
        const parsed = JSON.parse(raw) as StoredTableState
        const sameSet = Object.keys(parsed.visibility ?? {}).length === allKeys.length
          && allKeys.every((k) => Object.prototype.hasOwnProperty.call(parsed.visibility ?? {}, k))
        if (sameSet) return parsed
      }
    } catch {
      // bozuk/eski JSON - varsayilana dus
    }
    return defaultState
  }

  const [visibility, setVisibility] = useState<Record<string, boolean>>(() => loadStoredState().visibility)
  const [pinned, setPinned] = useState<string[]>(() => loadStoredState().pinned)

  useEffect(() => {
    const stored = loadStoredState()
    setVisibility(stored.visibility)
    setPinned(stored.pinned)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [storageKey, allKeys.join(',')])

  useEffect(() => {
    if (!storageKey) return
    localStorage.setItem(storageKey, JSON.stringify({ visibility, pinned }))
  }, [storageKey, visibility, pinned])

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setColumnsMenuOpen(false)
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const togglePin = (key: string) => {
    setPinned((prev) => {
      if (prev.includes(key)) return prev.filter((k) => k !== key)
      if (prev.length >= MAX_PINNED_COLUMNS) return prev
      return [...prev, key]
    })
  }

  const hasActions = !!(onEdit || onDelete || renderRowActions)
  const resolvedActionsWidth = actionsWidth ?? (renderRowActions ? CUSTOM_ACTIONS_COLUMN_WIDTH : DEFAULT_ACTIONS_COLUMN_WIDTH)
  // bkz. yorum yukarida - aksiyon yoksa bile carh (gorunurluk) icin dar bir sutun.
  const showActionsColumn = hasActions || columns.length > 0
  const actionsColumnWidth = hasActions ? resolvedActionsWidth : '44px'

  const visibleColumns = useMemo(() => columns.filter((c) => visibility[c.key] !== false), [columns, visibility])
  const pinnedColumns = useMemo(
    () => visibleColumns.filter((c) => pinned.includes(c.key)),
    [visibleColumns, pinned],
  )
  const scrollableColumns = useMemo(
    () => visibleColumns.filter((c) => !pinned.includes(c.key)),
    [visibleColumns, pinned],
  )
  const orderedColumns = useMemo(() => [...pinnedColumns, ...scrollableColumns], [pinnedColumns, scrollableColumns])

  const pinnedLeftOffsets = useMemo(() => {
    let cumulative = 0
    const offsets = new Map<string, number>()
    for (const c of pinnedColumns) {
      offsets.set(c.key, cumulative)
      const widthPx = c.width ? Number.parseInt(c.width, 10) : NaN
      cumulative += Number.isFinite(widthPx) ? widthPx : DEFAULT_PINNED_WIDTH_PX
    }
    return offsets
  }, [pinnedColumns])

  const gridTemplateColumns = useMemo(
    () =>
      [...orderedColumns.map((c) => c.width ?? '1fr'), ...(showActionsColumn ? [actionsColumnWidth] : [])].join(' '),
    [orderedColumns, showActionsColumn, actionsColumnWidth],
  )

  const isFilterActive = (value: FilterValue): boolean => {
    if (value == null) return false
    if (typeof value === 'string') return value.trim() !== ''
    return value.min != null || value.max != null
  }

  const searchableColumns = columns.filter((c) => c.searchable ?? c.filterType === 'text' ?? true)

  const filteredRows = useMemo(() => {
    return rows.filter((row) => {
      if (search.trim()) {
        const needle = search.trim().toLowerCase()
        const matches = searchableColumns.some((c) => String(c.accessor(row) ?? '').toLowerCase().includes(needle))
        if (!matches) return false
      }
      for (const col of columns) {
        const filterValue = filters[col.key]
        if (!isFilterActive(filterValue)) continue
        const cellValue = col.accessor(row)
        if (col.filterType === 'numberRange') {
          const num = typeof cellValue === 'number' ? cellValue : Number(cellValue)
          const range = filterValue as NumberRangeFilter
          if (range.min != null && !(num >= range.min)) return false
          if (range.max != null && !(num <= range.max)) return false
        } else if (col.filterType === 'enum') {
          if (String(cellValue ?? '') !== String(filterValue)) return false
        } else {
          const needle = String(filterValue ?? '').toLowerCase()
          if (!String(cellValue ?? '').toLowerCase().includes(needle)) return false
        }
      }
      return true
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rows, search, filters, columns])

  const sortedRows = useMemo(() => {
    if (!sort) return filteredRows
    const col = columns.find((c) => c.key === sort.key)
    if (!col) return filteredRows
    const copy = [...filteredRows]
    copy.sort((a, b) => {
      const av = col.accessor(a)
      const bv = col.accessor(b)
      if (av == null && bv == null) return 0
      if (av == null) return -1
      if (bv == null) return 1
      const cmp = typeof av === 'number' && typeof bv === 'number' ? av - bv : String(av).localeCompare(String(bv))
      return sort.direction === 'asc' ? cmp : -cmp
    })
    return copy
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filteredRows, sort, columns])

  const pageCount = Math.max(1, Math.ceil(sortedRows.length / pageSize))
  const safePage = Math.min(page, pageCount - 1)
  const pageRows = useMemo(
    () => sortedRows.slice(safePage * pageSize, safePage * pageSize + pageSize),
    [sortedRows, safePage, pageSize],
  )

  const scrollRef = useRef<HTMLDivElement>(null)
  const rowVirtualizer = useVirtualizer({
    count: pageRows.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: () => 40,
    overscan: 8,
  })

  const toggleSort = (key: string) => {
    setSort((prev) => {
      if (!prev || prev.key !== key) return { key, direction: 'asc' }
      if (prev.direction === 'asc') return { key, direction: 'desc' }
      return null
    })
  }

  const updateFilter = (key: string, value: FilterValue) => {
    setFilters((prev) => ({ ...prev, [key]: value }))
    setPage(0)
  }

  const shouldShowFilterInput = (key: string) => hoveredKey === key || isFilterActive(filters[key])

  const rowGridStyle: CSSProperties = { display: 'grid', gridTemplateColumns }

  const thClass = (key: string) => `data-table-th${pinned.includes(key) ? ' data-table-th-pinned' : ''}`
  const thStyle = (key: string): CSSProperties | undefined =>
    pinned.includes(key) ? { left: pinnedLeftOffsets.get(key) } : undefined
  const tdClass = (key: string) => `data-table-td${pinned.includes(key) ? ' data-table-td-pinned' : ''}`
  const tdStyle = (key: string): CSSProperties | undefined =>
    pinned.includes(key) ? { left: pinnedLeftOffsets.get(key) } : undefined

  return (
    <div className="data-table" role="table">
      <div className="data-table-toolbar">
        <input
          className="data-table-search"
          placeholder={searchPlaceholder ?? 'Ara...'}
          value={search}
          onChange={(e) => {
            setSearch(e.target.value)
            setPage(0)
          }}
        />
      </div>

      <div className="data-table-container">
      <div className="data-table-header-row" role="row" style={rowGridStyle}>
        {orderedColumns.map((col) => (
          <div
            key={col.key}
            role="columnheader"
            className={thClass(col.key)}
            style={thStyle(col.key)}
            onMouseEnter={() => setHoveredKey(col.key)}
            onMouseLeave={() => setHoveredKey((k) => (k === col.key ? null : k))}
          >
            <div className="data-table-th-row">
              <div className="data-table-th-label" onClick={() => toggleSort(col.key)}>
                {col.header}
                {sort?.key === col.key && <span>{sort.direction === 'asc' ? ' ▲' : ' ▼'}</span>}
              </div>
              <button
                type="button"
                className={`data-table-pin-btn${pinned.includes(col.key) ? ' data-table-pin-btn-active' : ''}`}
                title={
                  pinned.includes(col.key)
                    ? 'Sabitlemeyi kaldir'
                    : pinned.length >= MAX_PINNED_COLUMNS
                      ? `En fazla ${MAX_PINNED_COLUMNS} kolon sabitlenebilir`
                      : 'Sola sabitle'
                }
                disabled={!pinned.includes(col.key) && pinned.length >= MAX_PINNED_COLUMNS}
                onClick={(e) => {
                  e.stopPropagation()
                  togglePin(col.key)
                }}
              >
                &#128204;
              </button>
            </div>
            {col.filterType && shouldShowFilterInput(col.key) && (
              <div className="data-table-filter" onClick={(e) => e.stopPropagation()}>
                {col.filterType === 'text' && (
                  <input
                    placeholder="icerir..."
                    value={(filters[col.key] as string) ?? ''}
                    onChange={(e) => updateFilter(col.key, e.target.value)}
                  />
                )}
                {col.filterType === 'numberRange' && (
                  <div style={{ display: 'flex', gap: 4 }}>
                    <input
                      type="number"
                      placeholder="min"
                      style={{ width: '4rem' }}
                      value={(filters[col.key] as NumberRangeFilter)?.min ?? ''}
                      onChange={(e) =>
                        updateFilter(col.key, {
                          ...(filters[col.key] as NumberRangeFilter),
                          min: e.target.value === '' ? undefined : Number(e.target.value),
                        })
                      }
                    />
                    <input
                      type="number"
                      placeholder="max"
                      style={{ width: '4rem' }}
                      value={(filters[col.key] as NumberRangeFilter)?.max ?? ''}
                      onChange={(e) =>
                        updateFilter(col.key, {
                          ...(filters[col.key] as NumberRangeFilter),
                          max: e.target.value === '' ? undefined : Number(e.target.value),
                        })
                      }
                    />
                  </div>
                )}
                {col.filterType === 'enum' && (
                  <select value={(filters[col.key] as string) ?? ''} onChange={(e) => updateFilter(col.key, e.target.value)}>
                    <option value="">(tumu)</option>
                    {col.enumOptions?.map((opt) => (
                      <option key={opt} value={opt}>
                        {opt}
                      </option>
                    ))}
                  </select>
                )}
              </div>
            )}
          </div>
        ))}
        {showActionsColumn && (
          <div role="columnheader" className="data-table-th data-table-th-actions data-table-th-pinned-right">
            <div ref={menuRef} style={{ position: 'relative', display: 'flex', justifyContent: 'flex-end' }}>
              <button
                ref={gearBtnRef}
                type="button"
                className="data-table-gear-btn"
                title="Kolonlar"
                onClick={() => {
                  const rect = gearBtnRef.current?.getBoundingClientRect()
                  if (rect) setMenuPos({ top: rect.bottom + 4, right: window.innerWidth - rect.right })
                  setColumnsMenuOpen((v) => !v)
                }}
              >
                &#9881;
              </button>
              {columnsMenuOpen && menuPos && (
                // bkz. yorum - position:fixed (ekran koordinatlarindan hesaplanan) kullanilir;
                // .data-table-container'in overflow-x:auto'su CSS geregi overflow-y'yi de
                // 'visible' disi (auto) yapip popover'i asagidan kirpiyordu (bkz. PROGRESS.md
                // madde 40) - fixed konumlandirma bu kirpmadan bagimsizdir.
                <div className="grid-columns-menu" style={{ position: 'fixed', top: menuPos.top, right: menuPos.right }}>
                  {columns.map((c) => (
                    <label key={c.key} className="grid-columns-menu-item">
                      <input
                        type="checkbox"
                        checked={visibility[c.key] !== false}
                        onChange={(e) => setVisibility((v) => ({ ...v, [c.key]: e.target.checked }))}
                      />
                      {c.header}
                    </label>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}
      </div>

      <div className="data-table-scroll" ref={scrollRef} style={{ height: Math.min(Math.max(pageRows.length, 1), 12) * 40 + 8 }}>
        <div style={{ height: rowVirtualizer.getTotalSize(), position: 'relative' }}>
          {rowVirtualizer.getVirtualItems().map((virtualRow) => {
            const row = pageRows[virtualRow.index]
            return (
              <div
                key={getRowId(row)}
                role="row"
                className="data-table-row"
                style={{
                  ...rowGridStyle,
                  position: 'absolute',
                  top: 0,
                  left: 0,
                  width: '100%',
                  height: virtualRow.size,
                  transform: `translateY(${virtualRow.start}px)`,
                }}
              >
                {orderedColumns.map((col) => (
                  <div key={col.key} role="cell" className={tdClass(col.key)} style={tdStyle(col.key)}>
                    {col.render ? col.render(row) : String(col.accessor(row) ?? '-')}
                  </div>
                ))}
                {showActionsColumn && (
                  <div role="cell" className="data-table-td data-table-actions data-table-td-pinned-right">
                    {renderRowActions?.(row)}
                    {onEdit && (
                      <button type="button" title="Duzenle" onClick={() => onEdit(row)}>
                        &#9998;
                      </button>
                    )}
                    {onDelete && (
                      <button type="button" title="Sil" onClick={() => onDelete(row)}>
                        &#128465;
                      </button>
                    )}
                  </div>
                )}
              </div>
            )
          })}
        </div>
      </div>
      </div>

      <div className="data-table-pagination">
        <button type="button" disabled={safePage === 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
          &laquo; Onceki
        </button>
        <span>
          Sayfa {safePage + 1} / {pageCount} ({sortedRows.length} kayit)
        </span>
        <button type="button" disabled={safePage >= pageCount - 1} onClick={() => setPage((p) => Math.min(pageCount - 1, p + 1))}>
          Sonraki &raquo;
        </button>
      </div>
    </div>
  )
}

/**
 * bkz. docs/ui-patterns.md SS2 (Parametrik Silme Kurali). DELETE uc
 * noktasi 409 + {blocked:true} donerse (BLOCK politikasi) kullaniciya
 * bilgi verir; 409 + {needsConfirmation:true} donerse (WARN_AND_ALLOW)
 * onay ister ve onaylanirsa ?force=true ile tekrar dener.
 */
export async function deleteWithConfirm(deleteFn: (force: boolean) => Promise<void>): Promise<boolean> {
  try {
    await deleteFn(false)
    return true
  } catch (err: any) {
    const data = err?.response?.data
    if (err?.response?.status === 409 && data?.needsConfirmation) {
      const confirmed = window.confirm(data.message ?? 'Bu kayitla iliskili hareketler var. Yine de silmek istiyor musunuz?')
      if (!confirmed) return false
      try {
        await deleteFn(true)
        return true
      } catch (err2: any) {
        window.alert(err2?.response?.data?.message ?? 'Silme islemi basarisiz.')
        return false
      }
    }
    window.alert(data?.message ?? 'Silme islemi basarisiz.')
    return false
  }
}
