import { useVirtualizer } from '@tanstack/react-virtual'
import { useMemo, useRef, useState, type ReactNode } from 'react'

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
}

interface NumberRangeFilter {
  min?: number
  max?: number
}

type FilterValue = string | NumberRangeFilter | undefined

interface DataTableProps<T> {
  rows: T[]
  columns: ColumnDef<T>[]
  getRowId: (row: T) => string | number
  onEdit: (row: T) => void
  onDelete: (row: T) => void
  pageSize?: number
  searchPlaceholder?: string
}

/**
 * bkz. docs/ui-patterns.md SS3/SS4 (Standart Liste Sayfasi Sablonu +
 * Tablo Mekanigi). Tum Liste ekranlari bu bileseni kullanir; arama,
 * siralama, sayfalama, sutun bazli filtre ve sanallastirma burada bir
 * kere yazilir.
 */
export function DataTable<T>({ rows, columns, getRowId, onEdit, onDelete, pageSize = 50, searchPlaceholder }: DataTableProps<T>) {
  const [search, setSearch] = useState('')
  const [sort, setSort] = useState<{ key: string; direction: 'asc' | 'desc' } | null>(null)
  const [filters, setFilters] = useState<Record<string, FilterValue>>({})
  const [hoveredKey, setHoveredKey] = useState<string | null>(null)
  const [page, setPage] = useState(0)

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

  return (
    <div className="data-table">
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
      <div className="data-table-scroll" ref={scrollRef} style={{ height: Math.min(pageRows.length, 12) * 40 + 40, overflow: 'auto' }}>
        <table className="data-table-table">
          <thead>
            <tr>
              {columns.map((col) => (
                <th
                  key={col.key}
                  onMouseEnter={() => setHoveredKey(col.key)}
                  onMouseLeave={() => setHoveredKey((k) => (k === col.key ? null : k))}
                >
                  <div className="data-table-th-label" onClick={() => toggleSort(col.key)}>
                    {col.header}
                    {sort?.key === col.key && <span>{sort.direction === 'asc' ? ' ▲' : ' ▼'}</span>}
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
                </th>
              ))}
              <th></th>
            </tr>
          </thead>
          <tbody style={{ height: rowVirtualizer.getTotalSize(), position: 'relative', display: 'block' }}>
            {rowVirtualizer.getVirtualItems().map((virtualRow) => {
              const row = pageRows[virtualRow.index]
              return (
                <tr
                  key={getRowId(row)}
                  style={{
                    position: 'absolute',
                    top: 0,
                    left: 0,
                    width: '100%',
                    height: virtualRow.size,
                    transform: `translateY(${virtualRow.start}px)`,
                    display: 'table',
                    tableLayout: 'fixed',
                  }}
                >
                  {columns.map((col) => (
                    <td key={col.key}>{col.render ? col.render(row) : String(col.accessor(row) ?? '-')}</td>
                  ))}
                  <td className="data-table-actions">
                    <button type="button" title="Duzenle" onClick={() => onEdit(row)}>
                      &#9998;
                    </button>
                    <button type="button" title="Sil" onClick={() => onDelete(row)}>
                      &#128465;
                    </button>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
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
