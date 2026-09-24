import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { createPortal } from 'react-dom'
import type { ChartOfAccount } from '../api/types'

interface TokenOption {
  code: string
  label: string
}

/**
 * bkz. "YEV MİYE OTOMASYONU" MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)" master promptu
 * bölüm 3.C/3.E - "Hesap Seçici: Arama yapılabilir Autocomplete Dropdown... Tek Düzen Hesap
 * Kodu ile Sistem Değişkenleri İKİ AYRI kategori başlığında (OptGroup) gösterilmelidir."
 * `SearchableSelect.tsx` (bkz. o bileşenin kendi yorumu) BİLİNÇLİ olarak YENİDEN
 * KULLANILMADI - o bileşen SAYISAL `id` bazlı tek-liste bir seçicidir (OptGroup/string-value
 * desteği yok, buraya uyarlamak onu 4 mevcut kullanım yerinde riske atardı); bunun yerine
 * AYNI "fixed-position menü + klavye navigasyonu" tekniğini paylaşan, string-değerli ve
 * gruplu YENİ, özel bir bileşen yazıldı.
 *
 * <p>bkz. ActionsMenu.tsx'teki AYNI, GERÇEKTEN yaşanmış hata (o bileşenin kendi yorumu) -
 * `position:fixed` bir eleman, `backdrop-filter`/`transform` taşıyan bir ATA içindeyse artık
 * VIEWPORT'A DEĞİL o ataya göre konumlanır (CSS spesifikasyonu geregi - bu ata "yeni bir
 * containing block" olur). Bu bileşen Rule Builder Modal'ında (`.modal-panel`, madde 95'ten
 * beri `backdrop-filter` taşıyor) kullanıldığından, ilk sürümde (`getBoundingClientRect` + düz
 * `position:fixed`, sarmalayıcı `<div>`in İÇİNDE) menü Chrome'da YANLIŞ konumda (modal'ın
 * kendi koordinat sistemine göre kayık) çıktı - `ActionsMenu.tsx`nin ZATEN çözdüğü AYNI kök
 * nedendi. Kesin çözüm AYNI: `createPortal` ile menü gerçekten `document.body`nin altına,
 * `.modal-panel`in backdrop-filter'ından TAMAMEN DIŞARI taşınır.
 */
export function AccountOrTokenPicker({
  accounts,
  tokens,
  value,
  onChange,
  placeholder,
  disabled,
}: {
  accounts: ChartOfAccount[]
  tokens: TokenOption[]
  value: string
  onChange: (code: string) => void
  placeholder?: string
  disabled?: boolean
}) {
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [menuPos, setMenuPos] = useState<{ top: number; left: number; width: number } | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      const target = e.target as Node
      if (containerRef.current?.contains(target)) return
      if (menuRef.current?.contains(target)) return
      setOpen(false)
      setQuery('')
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const openMenu = () => {
    setOpen(true)
    setQuery('')
    const rect = inputRef.current?.getBoundingClientRect()
    if (rect) {
      // bkz. sınıf yorumu - `createPortal` ile artık gerçekten viewport-relative konumlanıyor,
      // bu yüzden `window.innerWidth`e göre kırpma ARTIK GERÇEKTEN doğru sonuç verir (portal
      // öncesi, `.modal-panel`in backdrop-filter'ı yüzünden bu hesaplama YANLIŞ bir referans
      // çerçevesine göre yapılıyordu).
      const width = Math.max(rect.width, 320)
      const maxLeft = window.innerWidth - width - 8
      const left = Math.min(rect.left, Math.max(8, maxLeft))
      setMenuPos({ top: rect.bottom + 2, left, width })
    }
  }

  const needle = query.toLowerCase()
  const filteredAccounts = accounts.filter(
    (a) => a.accountCode.toLowerCase().includes(needle) || a.accountName.toLowerCase().includes(needle),
  )
  const filteredTokens = tokens.filter((t) => t.code.toLowerCase().includes(needle) || t.label.toLowerCase().includes(needle))

  const selectedAccount = accounts.find((a) => a.accountCode === value)
  const selectedToken = tokens.find((t) => t.code === value)
  const displayValue = selectedAccount ? `${selectedAccount.accountCode} - ${selectedAccount.accountName}` : selectedToken ? selectedToken.label : value

  const select = (code: string) => {
    onChange(code)
    setOpen(false)
    setQuery('')
  }

  const onKeyDown = (e: KeyboardEvent<HTMLInputElement>) => {
    if (!open) return
    if (e.key === 'Escape') {
      setOpen(false)
      setQuery('')
    } else if (e.key === 'Enter') {
      // bkz. SearchableSelect.tsx'teki AYNI "Form Submit Guard" - bu input bir <form>
      // içindeyken Enter'a basmak formu ERKENDEN submit ETMESİN.
      e.preventDefault()
      if (filteredAccounts[0]) select(filteredAccounts[0].accountCode)
      else if (filteredTokens[0]) select(filteredTokens[0].code)
    }
  }

  return (
    <div className="searchable-select" ref={containerRef}>
      <input
        ref={inputRef}
        type="text"
        value={open ? query : displayValue}
        placeholder={placeholder ?? 'Hesap ara veya sistem değişkeni seçin...'}
        disabled={disabled}
        onFocus={disabled ? undefined : openMenu}
        onChange={(e) => setQuery(e.target.value)}
        onKeyDown={onKeyDown}
      />
      {open &&
        menuPos &&
        createPortal(
          <div ref={menuRef} className="account-picker-menu" style={{ position: 'fixed', top: menuPos.top, left: menuPos.left, width: menuPos.width }}>
            {filteredAccounts.length === 0 && filteredTokens.length === 0 && <div className="searchable-select-empty">Sonuç bulunamadı</div>}
            {filteredAccounts.length > 0 && (
              <>
                <div className="account-picker-optgroup">Tek Düzen Hesap Kodu</div>
                {filteredAccounts.slice(0, 60).map((a) => (
                  <div key={a.accountCode} className="searchable-select-option" onMouseDown={(e) => { e.preventDefault(); select(a.accountCode) }}>
                    <strong>{a.accountCode}</strong> - {a.accountName}
                  </div>
                ))}
              </>
            )}
            {filteredTokens.length > 0 && (
              <>
                <div className="account-picker-optgroup">Otomatik Belirlenen Hesaplar</div>
                {filteredTokens.map((t) => (
                  <div key={t.code} className="searchable-select-option" onMouseDown={(e) => { e.preventDefault(); select(t.code) }}>
                    {t.label}
                  </div>
                ))}
              </>
            )}
          </div>,
          document.body,
        )}
    </div>
  )
}
