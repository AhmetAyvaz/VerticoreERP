import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'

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
 * aksiyonlar (orn. resmi faturada Duzenle/Sil KESINLIKLE gizlenir).
 *
 * bkz. GÖREV bölüm 5 (UI/UX Hataları) - iki gercek hata duzeltildi: (1) tetikleyici
 * "..." butonu `.btn-secondary` (beyaz/soluk) kullandigi icin tablo arka planiyla
 * neredeyse ayni renkte gorunup "seffaf" izlenimi veriyordu - ozel, belirgin bir
 * `.actions-menu-trigger` sinifina gecirildi. (2) acilan menu `position:absolute`
 * ile satirin/tablonun `overflow` sinirlarina hapsoluyordu. **Ilk deneme**
 * (`getBoundingClientRect` + `position:fixed`, DataTable.tsx'teki kolon-gorunurlugu
 * popover'iyla AYNI teknik) gercek Chrome testinde YANLIS pozisyonda cikti - kok neden:
 * DataTable govdesi `@tanstack/react-virtual` ile SANALLASTIRILMIS, her satir
 * `transform: translateY(...)` ile konumlanir; CSS spesifikasyonu geregi bir ata
 * `transform` tasiyorsa `position:fixed` torunlar icin ARTIK VIEWPORT'A DEGIL o
 * ataya gore konumlanir - bu yuzden hesaplanan koordinatlar viewport-relative
 * olsa da render YANLIS yerde cikiyordu. Kesin cozum: `createPortal` ile menu
 * gercekten `document.body`nin altina, sanallastirilmis/transform'lu satir
 * agacinin TAMAMEN DISINA tasinir - artik hicbir ata transformundan etkilenmez.
 */
export function ActionsMenu({
  primaryAction,
  items,
}: {
  primaryAction?: { label: string; onClick: () => void; className?: string }
  items: ActionMenuItem[]
}) {
  const [open, setOpen] = useState(false)
  const [menuPos, setMenuPos] = useState<{ top: number; right: number } | null>(null)
  const wrapperRef = useRef<HTMLDivElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      const target = e.target as Node
      if (wrapperRef.current?.contains(target)) return
      if (menuRef.current?.contains(target)) return
      setOpen(false)
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const visibleItems = items.filter((i) => !i.hidden)

  const toggleOpen = () => {
    if (!open) {
      const rect = triggerRef.current?.getBoundingClientRect()
      if (rect) setMenuPos({ top: rect.bottom + 4, right: window.innerWidth - rect.right })
    }
    setOpen((v) => !v)
  }

  return (
    <div style={{ display: 'flex', gap: '0.4rem', justifyContent: 'flex-end', alignItems: 'center' }}>
      {primaryAction && (
        <button type="button" className={primaryAction.className ?? 'btn btn-primary btn-sm'} onClick={primaryAction.onClick}>
          {primaryAction.label}
        </button>
      )}
      {visibleItems.length > 0 && (
        <div ref={wrapperRef} style={{ position: 'relative' }}>
          <button ref={triggerRef} type="button" className="actions-menu-trigger" onClick={toggleOpen} title="Diger islemler">
            &#8230;
          </button>
          {open &&
            menuPos &&
            createPortal(
              // bkz. yorum yukarida - `document.body`ye portal: DataTable'in sanallastirilmis
              // (transform'lu) satir agacinin TAMAMEN disinda, gercekten viewport-relative konumlanir.
              <div ref={menuRef} className="actions-menu" style={{ position: 'fixed', top: menuPos.top, right: menuPos.right }}>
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
              </div>,
              document.body,
            )}
        </div>
      )}
    </div>
  )
}
