import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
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
}

interface StoredGridState {
  order: string[]
  visibility: Record<string, boolean>
}

/**
 * bkz. PROGRESS.md madde 37 - Musteri/Tedarikci listeleri icin gelismis,
 * TanStack Table (@tanstack/react-table) tabanli DataGrid: kolon
 * gorunurlugu (Kolonlar popover'i) + surukle-birak kolon siralama (native
 * HTML5 DnD - ekstra bir kutuphane eklenmedi) + localStorage'da
 * versiyonlu kalicilik (`storageKey`, orn. "grid_cust_v1" - koda yeni bir
 * kolon eklendiginde surum yukseltilip eski cache otomatik temizlenir).
 * Ayri, kucuk kapsamli bir bilesen olarak (mevcut DataTable.tsx'in YANINDA,
 * onun YERINE degil) eklendi - yalnizca Musteri/Tedarikci listelerinde
 * kullanilir, sistem genelindeki 20+ DataTable kullanimini etkilemez
 * (regresyon riski sifir).
 */
export function AdvancedDataGrid<T extends { id?: number }>({
  data,
  columns,
  storageKey,
  onEdit,
  onDelete,
}: {
  data: T[]
  columns: GridColumnDef<T>[]
  storageKey: string
  onEdit?: (row: T) => void
  onDelete?: (row: T) => void
}) {
  const allKeys = useMemo(() => columns.map((c) => c.key), [columns])

  const loadStoredState = (): StoredGridState => {
    try {
      const raw = localStorage.getItem(storageKey)
      if (raw) {
        const parsed = JSON.parse(raw) as StoredGridState
        // bkz. yorum - eger kayitli siradaki kolon kumesi mevcut kolon kumesiyle
        // BIREBIR eslesmiyorsa (kod yeni bir kolon eklemis/kaldirmis), cache
        // gecersiz sayilir ve varsayilana donulur (UI'nin cokmesi engellenir).
        const sameSet = parsed.order.length === allKeys.length && allKeys.every((k) => parsed.order.includes(k));
        if (sameSet) return parsed
      }
    } catch {
      // bozuk/eski JSON - varsayilana dus
    }
    return { order: allKeys, visibility: Object.fromEntries(allKeys.map((k) => [k, true])) }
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

  const columnByKey = useMemo(() => new Map(columns.map((c) => [c.key, c])), [columns])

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
      <div className="data-table-container">
        <div style={{ overflowX: 'auto' }}>
          <table className="grid-table">
            <thead>
              {visibleHeaderGroups.map((hg) => (
                <tr key={hg.id}>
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
                  {(onEdit || onDelete) && <th className="grid-th grid-th-right">Islemler</th>}
                </tr>
              ))}
            </thead>
            <tbody>
              {table.getRowModel().rows.map((row) => (
                <tr key={row.id} className="grid-row">
                  {row.getVisibleCells().map((cell) => {
                    const colDef = columnByKey.get(cell.column.id)
                    return (
                      <td key={cell.id} className={`grid-td${colDef?.align === 'right' ? ' grid-td-right' : ''}`}>
                        {flexRender(cell.column.columnDef.cell, cell.getContext())}
                      </td>
                    )
                  })}
                  {(onEdit || onDelete) && (
                    <td className="grid-td grid-td-right">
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
                  <td className="grid-td" colSpan={order.length + 1}>
                    Kayit bulunamadi.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
