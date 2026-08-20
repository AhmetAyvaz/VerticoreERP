import { useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import {
  flexRender,
  getCoreRowModel,
  useReactTable,
  type ColumnDef,
  type VisibilityState,
} from '@tanstack/react-table'

export interface GridColumnDef<T> {
  key: string
  header: string
  accessor: (row: T) => ReactNode
  /** bkz. PROGRESS.md madde 37 - metinsel alanlar sola, tutar/bakiye/limit turu
   * sayisal alanlar mutlak suretle saga hizali render edilir. */
  align?: 'left' | 'right'
  width?: string
  /** bkz. PROGRESS.md madde 38 - 'left' verilen kolonlar (orn. Cari Kodu,
   * Unvan) tablonun en soluna sabitlenir; siralamaya (surukle-birak) ve
   * gizlemeye (Kolonlar popover'i) KATILMAZ, daima gorunur ve daima ilk
   * sirada render edilir. Sabit kolonlarda kumulatif `left` ofseti `width`
   * degerinden hesaplanir; verilmezse 140px varsayilir. "Islemler" kolonu
   * (onEdit/onDelete) her zaman ayrica, sagda sabit (sticky right) render
   * edilir - GridColumnDef olarak tanimlanmaz. */
  sticky?: 'left'
}

interface StoredGridState {
  order: string[]
  visibility: Record<string, boolean>
}

const DEFAULT_STICKY_WIDTH_PX = 140
const ACTIONS_COLUMN_WIDTH = '90px'

/**
 * bkz. PROGRESS.md madde 37/38 - Musteri/Tedarikci listeleri icin gelismis,
 * TanStack Table (@tanstack/react-table) tabanli DataGrid: kolon
 * gorunurlugu (Kolonlar popover'i) + surukle-birak kolon siralama (native
 * HTML5 DnD - ekstra bir kutuphane eklenmedi) + localStorage'da
 * versiyonlu kalicilik (`storageKey`, orn. "grid_cust_v1" - koda yeni bir
 * kolon eklendiginde surum yukseltilip eski cache otomatik temizlenir) +
 * sol/sag sabit (sticky) kolonlar + varsayilan olarak yalnizca kritik
 * kolonlarin gorunmesi (`defaultVisibleKeys`). Ayri, kucuk kapsamli bir
 * bilesen olarak (mevcut DataTable.tsx'in YANINDA, onun YERINE degil)
 * eklendi - yalnizca Musteri/Tedarikci listelerinde kullanilir, sistem
 * genelindeki 20+ DataTable kullanimini etkilemez (regresyon riski sifir).
 */
export function AdvancedDataGrid<T extends { id?: number }>({
  data,
  columns,
  storageKey,
  onEdit,
  onDelete,
  defaultVisibleKeys,
}: {
  data: T[]
  columns: GridColumnDef<T>[]
  storageKey: string
  onEdit?: (row: T) => void
  onDelete?: (row: T) => void
  /** bkz. PROGRESS.md madde 38 - ilk acilista (kayitli localStorage durumu
   * yoksa) yalnizca bu listedeki (sabit olmayan) kolonlar gorunur baslar;
   * digerleri "Kolonlar" popover'indan acilabilir. Verilmezse (geriye donuk
   * uyum icin) tum kolonlar varsayilan gorunur baslar. */
  defaultVisibleKeys?: string[]
}) {
  const pinnedColumns = useMemo(() => columns.filter((c) => c.sticky === 'left'), [columns])
  const scrollableColumns = useMemo(() => columns.filter((c) => c.sticky !== 'left'), [columns])
  const allKeys = useMemo(() => scrollableColumns.map((c) => c.key), [scrollableColumns])

  const pinnedLeftOffsets = useMemo(() => {
    let cumulative = 0
    const offsets = new Map<string, number>()
    for (const c of pinnedColumns) {
      offsets.set(c.key, cumulative)
      const widthPx = c.width ? Number.parseInt(c.width, 10) : NaN
      cumulative += Number.isFinite(widthPx) ? widthPx : DEFAULT_STICKY_WIDTH_PX
    }
    return offsets
  }, [pinnedColumns])

  const loadStoredState = (): StoredGridState => {
    try {
      const raw = localStorage.getItem(storageKey)
      if (raw) {
        const parsed = JSON.parse(raw) as StoredGridState
        // bkz. yorum - eger kayitli siradaki kolon kumesi mevcut kolon kumesiyle
        // BIREBIR eslesmiyorsa (kod yeni bir kolon eklemis/kaldirmis), cache
        // gecersiz sayilir ve varsayilana donulur (UI'nin cokmesi engellenir).
        const sameSet = parsed.order.length === allKeys.length && allKeys.every((k) => parsed.order.includes(k))
        if (sameSet) return parsed
      }
    } catch {
      // bozuk/eski JSON - varsayilana dus
    }
    const defaultVisibility = defaultVisibleKeys
      ? Object.fromEntries(allKeys.map((k) => [k, defaultVisibleKeys.includes(k)]))
      : Object.fromEntries(allKeys.map((k) => [k, true]))
    return { order: allKeys, visibility: defaultVisibility }
  }

  const [order, setOrder] = useState<string[]>(() => loadStoredState().order)
  const [visibility, setVisibility] = useState<VisibilityState>(() => loadStoredState().visibility)
  const [columnsMenuOpen, setColumnsMenuOpen] = useState(false)
  const dragIndexRef = useRef<number | null>(null)
  const menuRef = useRef<HTMLDivElement>(null)

  // bkz. yorum - kolon kumesi degisirse (kod guncellendi) durumu yeniden hesapla.
  useEffect(() => {
    const stored = loadStoredState()
    setOrder(stored.order)
    setVisibility(stored.visibility)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [storageKey, allKeys.join(',')])

  useEffect(() => {
    localStorage.setItem(storageKey, JSON.stringify({ order, visibility }))
  }, [storageKey, order, visibility])

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setColumnsMenuOpen(false)
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const columnByKey = useMemo(() => new Map(scrollableColumns.map((c) => [c.key, c])), [scrollableColumns])

  const tableColumns = useMemo<ColumnDef<T>[]>(
    () =>
      order
        .map((key) => columnByKey.get(key))
        .filter((c): c is GridColumnDef<T> => !!c)
        .map((c) => ({
          id: c.key,
          header: c.header,
          accessorFn: (row: T) => c.accessor(row),
          cell: (info) => info.getValue() as ReactNode,
        })),
    [order, columnByKey],
  )

  const table = useReactTable({
    data,
    columns: tableColumns,
    state: { columnVisibility: visibility },
    onColumnVisibilityChange: setVisibility,
    getCoreRowModel: getCoreRowModel(),
  })

  const handleDragStart = (index: number) => {
    dragIndexRef.current = index
  }
  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault()
  }
  const handleDrop = (index: number) => {
    const from = dragIndexRef.current
    if (from === null || from === index) return
    setOrder((prev) => {
      const next = [...prev]
      const [moved] = next.splice(from, 1)
      next.splice(index, 0, moved)
      return next
    })
    dragIndexRef.current = null
  }

  const visibleHeaderGroups = table.getHeaderGroups()
  const hasActions = !!(onEdit || onDelete)

  return (
    <div>
      <div className="data-table-toolbar">
        <span className="form-hint">{data.length} kayit</span>
        <div ref={menuRef} style={{ position: 'relative' }}>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setColumnsMenuOpen((v) => !v)}>
            &#128065; Kolonlar
          </button>
          {columnsMenuOpen && (
            <div className="grid-columns-menu">
              {scrollableColumns.map((c) => (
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
      {/* bkz. PROGRESS.md madde 38 - overflow-x:auto DOGRUDAN bu elemanda; ic ice
          iki ayri "scroll container" (bu ve eskiden var olan bir alt div) sticky
          kolonlarin YANLIS scroll baglamina (disaridaki, gercekte kaymayan
          overflow:hidden container'a) sabitlenmesine yol aciyordu - kaydirinca
          sticky kolonlar da icerikle birlikte kayip gorunmez oluyordu. Tek
          scroll container'a indirgenerek sticky'nin doğru (gercekte kayan)
          baglama gore hesaplanmasi saglandi. */}
      <div className="data-table-container" style={{ overflowX: 'auto' }}>
          <table className="grid-table">
            <thead>
              {visibleHeaderGroups.map((hg) => (
                <tr key={hg.id}>
                  {pinnedColumns.map((c) => (
                    <th
                      key={c.key}
                      className={`grid-th grid-th-sticky grid-th-sticky-left${c.align === 'right' ? ' grid-th-right' : ''}`}
                      style={{ left: pinnedLeftOffsets.get(c.key), width: c.width }}
                    >
                      {c.header}
                    </th>
                  ))}
                  {hg.headers.map((header, index) => {
                    const colDef = columnByKey.get(header.column.id)
                    return (
                      <th
                        key={header.id}
                        draggable
                        onDragStart={() => handleDragStart(index)}
                        onDragOver={handleDragOver}
                        onDrop={() => handleDrop(index)}
                        className={`grid-th${colDef?.align === 'right' ? ' grid-th-right' : ''}`}
                        style={colDef?.width ? { width: colDef.width } : undefined}
                        title="Surukleyerek sirala"
                      >
                        {flexRender(header.column.columnDef.header, header.getContext())}
                      </th>
                    )
                  })}
                  {hasActions && (
                    <th className="grid-th grid-th-right grid-th-sticky grid-th-sticky-right" style={{ right: 0, width: ACTIONS_COLUMN_WIDTH }}>
                      Islemler
                    </th>
                  )}
                </tr>
              ))}
            </thead>
            <tbody>
              {table.getRowModel().rows.map((row) => (
                <tr key={row.id} className="grid-row">
                  {pinnedColumns.map((c) => (
                    <td
                      key={c.key}
                      className={`grid-td grid-td-sticky grid-td-sticky-left${c.align === 'right' ? ' grid-td-right' : ''}`}
                      style={{ left: pinnedLeftOffsets.get(c.key) } as CSSProperties}
                    >
                      {c.accessor(row.original)}
                    </td>
                  ))}
                  {row.getVisibleCells().map((cell) => {
                    const colDef = columnByKey.get(cell.column.id)
                    return (
                      <td key={cell.id} className={`grid-td${colDef?.align === 'right' ? ' grid-td-right' : ''}`}>
                        {flexRender(cell.column.columnDef.cell, cell.getContext())}
                      </td>
                    )
                  })}
                  {hasActions && (
                    <td className="grid-td grid-td-right grid-td-sticky grid-td-sticky-right" style={{ right: 0 } as CSSProperties}>
                      {onEdit && (
                        <button type="button" title="Duzenle" className="grid-action-btn" onClick={() => onEdit(row.original)}>
                          &#9998;
                        </button>
                      )}
                      {onDelete && (
                        <button type="button" title="Sil" className="grid-action-btn" onClick={() => onDelete(row.original)}>
                          &#128465;
                        </button>
                      )}
                    </td>
                  )}
                </tr>
              ))}
              {data.length === 0 && (
                <tr>
                  <td className="grid-td" colSpan={pinnedColumns.length + order.length + (hasActions ? 1 : 0)}>
                    Kayit bulunamadi.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
      </div>
    </div>
  )
}
