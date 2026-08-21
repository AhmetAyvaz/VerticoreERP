import { useEffect, useRef, useState } from 'react'

export interface ActionMenuItem {
  key: string
  label: string
  onClick: () => void
  /** Sil/Iptal Et gibi geri donusu olmayan aksiyonlar icin kirmizi vurgu. */
  danger?: boolean
  /** bkz. PROGRESS.md madde 39 - duruma gore (DRAFT/APPROVED vb.) bir aksiyonun tamamen
   * gizlenmesi gerektiginde (orn. onayli faturada Duzenle/Sil). */
  hidden?: boolean
}

/**
 * bkz. PROGRESS.md madde 39 - Fatura/Irsaliye listelerindeki "3 Kademeli Akilli Islemler
 * Menusu": (1) satirin en belirgin/olasi aksiyonu acikta bir "birincil" buton olarak
 * (orn. Taslakta [GiB'e Gonder], Acik irsaliyede [Faturalastir]), (2) "..." ile acilan bir
 * dropdown'da genel aksiyonlar (Goruntule/Yazdir/Kopyala) + duruma gore GORUNEN/GIZLENEN
 * aksiyonlar (orn. resmi faturada Duzenle/Sil KESINLIKLE gizlenir). Sistemdeki mevcut
 * "Kolonlar" popover'i (AdvancedDataGrid.tsx) ile ayni click-outside-kapat davranisi.
 */
export function ActionsMenu({
  primaryAction,
  items,
}: {
  primaryAction?: { label: string; onClick: () => void; className?: string }
  items: ActionMenuItem[]
}) {
  const [open, setOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const visibleItems = items.filter((i) => !i.hidden)

  return (
    <div style={{ display: 'flex', gap: '0.4rem', justifyContent: 'flex-end', alignItems: 'center' }}>
      {primaryAction && (
        <button type="button" className={primaryAction.className ?? 'btn btn-primary btn-sm'} onClick={primaryAction.onClick}>
          {primaryAction.label}
        </button>
      )}
      {visibleItems.length > 0 && (
        <div ref={menuRef} style={{ position: 'relative' }}>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setOpen((v) => !v)} title="Diger islemler">
            &#8230;
          </button>
          {open && (
            <div className="actions-menu">
              {visibleItems.map((item) => (
                <button
                  key={item.key}
                  type="button"
                  className={`actions-menu-item${item.danger ? ' actions-menu-item-danger' : ''}`}
                  onClick={() => {
                    setOpen(false)
                    item.onClick()
                  }}
                >
                  {item.label}
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  )
}
