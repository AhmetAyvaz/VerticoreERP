import { useEffect, useRef, useState, type ReactNode, type RefObject } from 'react'
import { createPortal } from 'react-dom'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 5/7/8 -
 * "Portal Bazlı Dropdown Rendering". Tablo aksiyonlarındaki Dropdown/Popover ve Toplu İşlem
 * menüleri (bkz. tetikleyici butonun bulunduğu ".card"/PageHeader gibi kapsayıcıların
 * `overflow`/sticky sınırlarına takılmaması için) DOM'da doğrudan `document.body` üzerine
 * `createPortal` ile monte edilir - ata zincirinden (ve olası `overflow:hidden`/sticky
 * kapsayıcılardan) TAMAMEN bağımsız, `position:fixed` + yüksek `z-index` ile tetikleyici
 * butonun (`anchorRef`) HEMEN ALTINA konumlandırılır (bkz. ToastContainer.tsx'teki AYNI
 * `createPortal(..., document.body)` ilkesi - bu projede zaten bir kez gerçek bir hataya karşı
 * kanıtlanmış desen).
 *
 * <p>bkz. GÖREV bölüm 8 "Portal Pozisyon Takibi (Scroll Management)" - bir Floating UI/Popper
 * bağımlılığı EKLEMEK yerine (projede zaten böyle bir kütüphane YOK, bkz. package.json),
 * GÖREV'in kendi sunduğu ikinci, daha basit seçenek uygulanır: sayfa/tablo scroll edilirse
 * (veya pencere yeniden boyutlandırılırsa) menü konumunu takip ETMEK yerine OTOMATİK KAPANIR
 * - basit, sağlam, ekstra bağımlılık gerektirmeyen bir çözüm.
 */
export function PortalMenu({
  open,
  anchorRef,
  onClose,
  align = 'right',
  minWidth,
  className,
  children,
}: {
  open: boolean
  anchorRef: RefObject<HTMLElement | null>
  onClose: () => void
  align?: 'left' | 'right'
  minWidth?: number
  className?: string
  children: ReactNode
}) {
  const menuRef = useRef<HTMLDivElement>(null)
  const [pos, setPos] = useState<{ top: number; left?: number; right?: number } | null>(null)

  useEffect(() => {
    if (!open) {
      setPos(null)
      return
    }
    const rect = anchorRef.current?.getBoundingClientRect()
    if (!rect) return
    setPos(
      align === 'right'
        ? { top: rect.bottom + 4, right: window.innerWidth - rect.right }
        : { top: rect.bottom + 4, left: rect.left },
    )
    const close = () => onClose()
    window.addEventListener('scroll', close, true)
    window.addEventListener('resize', close)
    return () => {
      window.removeEventListener('scroll', close, true)
      window.removeEventListener('resize', close)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, align])

  useEffect(() => {
    if (!open) return
    const onClickOutside = (e: MouseEvent) => {
      const target = e.target as Node
      if (menuRef.current?.contains(target)) return
      if (anchorRef.current?.contains(target)) return
      onClose()
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [open, onClose, anchorRef])

  if (!open || !pos) return null

  return createPortal(
    <div
      ref={menuRef}
      className={`portal-menu${className ? ` ${className}` : ''}`}
      style={{ position: 'fixed', top: pos.top, left: pos.left, right: pos.right, minWidth }}
    >
      {children}
    </div>,
    document.body,
  )
}
