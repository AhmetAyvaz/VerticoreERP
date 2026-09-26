import { confirmDialog, alertDialog } from './ConfirmDialog'
import { displayCellText } from '../utils/date'
import { useVirtualizer } from '@tanstack/react-virtual'
import { CalendarRange, Eye, Pencil, Search, SlidersHorizontal, Trash2 } from 'lucide-react'
import {
  Children,
  cloneElement,
  isValidElement,
  useEffect,
  useMemo,
  useRef,
  useState,
  type CSSProperties,
  type ReactElement,
  type ReactNode,
} from 'react'
import { usePageAction, usePermissions, useTitleActionFilter } from '../hooks/usePermissions'

/**
 * madde 242 adım 4 - satır düğmelerini (renderRowActions) ekranın buton izinlerine göre süzer: `title` metni bir
 * işleme (Onayla, İptal Et, GİB'e Gönder, Sil, Tahsilat Ekle...) karşılık gelen ve kullanıcının izni olmayan
 * `<button>`lar çizilmez. Her ekranın kendi durum-makinesi düğmelerine tek tek dokunmadan buton-seviyesi yetki.
 */
function filterActionButtons(node: ReactNode, can: (title: string) => boolean): ReactNode {
  return Children.map(node, (child) => {
    if (!isValidElement(child)) return child
    const el = child as ReactElement<{ title?: unknown; children?: ReactNode }>
    if (el.type === 'button' && typeof el.props.title === 'string' && !can(el.props.title)) return null
    if (el.props.children === undefined || typeof el.props.children === 'function' || el.type === 'button') return el
    return cloneElement(el, undefined, filterActionButtons(el.props.children, can))
  })
}
import { PortalMenu } from './PortalMenu'
import { DateField } from './DateField'

export type FilterType = 'text' | 'numberRange' | 'enum' | 'dateRange'

export interface ColumnDef<T> {
  key: string
  header: string
  /** bkz. PROGRESS madde 131 (test.md GAP-14) - kirpilan baslik icin hover tooltip'i;
   * verilmezse tam baslik metni gosterilir. */
  headerTooltip?: string
  /** Sirlama, arama ve sutun filtresi bu deger uzerinden calisir. */
  accessor: (row: T) => string | number | null | undefined
  /** Ozel gorunum (verilmezse accessor'un metne cevrilmis hali kullanilir). */
  render?: (row: T) => ReactNode
  filterType?: FilterType
  enumOptions?: string[]
  /** enumOptions kodlarının ekranda görünen Türkçe karşılığı (verilmezse kodun kendisi gösterilir). */
  enumLabels?: Record<string, string>
  /** Ust arama kutusuna dahil mi (varsayilan: filterType === 'text'). */
  searchable?: boolean
  /** CSS Grid track genisligi (varsayilan: '1fr'). Sabit genislik icin orn. '140px'.
   * bkz. PROGRESS.md madde 40 - sabitlenen (pinned) kolonlarda kumulatif `left`
   * ofseti bu degerden hesaplanir, bu yuzden pinlenebilir kolonlarda sabit bir
   * piksel genisligi (orn. '140px') vermek onerilir. Kullanici surukleyerek
   * boyutlandirirsa/auto-fit yaparsa bu deger localStorage'daki `columnWidths`
   * ile GECERSIZ KILINIR (bkz. madde 42). */
  width?: string
}

interface NumberRangeFilter {
  min?: number
  max?: number
}

/** bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 1 "Tarih Aralığı Seçici" -
 * `accessor`'ın döndürdüğü ISO tarih/tarih-saat string'inin ilk 10 karakteri ('YYYY-MM-DD')
 * karşılaştırılır (leksikografik karşılaştırma ISO formatta kronolojik karşılaştırmayla AYNI
 * sonucu verir - ekstra parse gerekmez). */
interface DateRangeFilter {
  from?: string
  to?: string
}

type FilterValue = string | NumberRangeFilter | DateRangeFilter | undefined

const DEFAULT_PINNED_WIDTH_PX = 160
const MAX_PINNED_COLUMNS = 3
const CHECKBOX_COLUMN_WIDTH_PX = 40
const MIN_COLUMN_WIDTH_PX = 50
const MAX_COLUMN_WIDTH_PX = 560

interface StoredTableState {
  visibility: Record<string, boolean>
  pinned: string[]
  /** bkz. GÖREV bölüm 5.4 - surukle-birak kolon sirasi (tum kolon key'leri, goruntuleme sirasiyla). */
  order: string[]
  /** bkz. GÖREV bölüm 5.3 - kullanicinin elle boyutlandirdigi/auto-fit yaptigi kolon genislikleri (px). */
  widths: Record<string, number>
  /** bkz. PROGRESS madde 119 bölüm 3 - "hiçbir kolon varsayılan raptiyeli gelmez": eskiden
   * `defaultPinnedKeys` ile otomatik sabitlenen kolonlari (localStorage'a yazilmis) TEK
   * SEFER temizlemek icin isaret; kullanicinin KENDI elle sabitledikleri bundan sonra korunur. */
  pinsResetV119?: boolean
}

interface DataTableProps<T> {
  rows: T[]
  columns: ColumnDef<T>[]
  getRowId: (row: T) => string | number
  /** Verilirse satir sonunda kalem (duzenle) ikonu gorunur. */
  onEdit?: (row: T) => void
  /** Verilirse satir sonunda cop kutusu (sil) ikonu gorunur. */
  onDelete?: (row: T) => void
  /** bkz. PROGRESS madde 115 (Full RBAC) - verilirse Düzenle ikonu yalnızca kullanıcı bu
   * izin anahtarına sahipse render edilir (`hasPermission`). Verilmezse eski davranış. */
  editPermission?: string
  /** bkz. editPermission - Sil ikonu için. */
  deletePermission?: string
  /** Ekrana ozel satir aksiyonlari (orn. "Iptal Et", durum degistirme
   * butonlari) - verilirse edit/delete ikonlarinin yaninda/yerine render
   * edilir. Hicbir aksiyon (onEdit/onDelete/renderRowActions) verilmezse
   * aksiyon sutunu hic gosterilmez (salt-okunur Hareketler ekranlari icin). */
  renderRowActions?: (row: T) => ReactNode
  /** Aksiyon sutunu genisligi (varsayilan: ikonlar icin 110px, ozel aksiyon varsa 220px). */
  actionsWidth?: string
  pageSize?: number
  searchPlaceholder?: string
  /** bkz. PROGRESS madde 144/8 - arama kutusu ile enum/tarih filtreleri ARASINA, filtre
   * çubuğunun başına render edilen ekrana özel kontrol (örn. Lokasyon Stok Raporu'nun depo
   * seçici). Verilmezse hiçbir şey render edilmez (geriye uyumlu). */
  toolbarLeading?: ReactNode
  /** bkz. PROGRESS.md madde 40 - verilirse kolon gorunurlugu/sabitleme durumu
   * localStorage'da bu anahtar altinda kalici tutulur (kolon kumesi degisirse
   * otomatik varsayilana doner - bkz. AdvancedDataGrid'deki ayni self-healing
   * desen). Verilmezse durum yalnizca bellekte (sayfa yenilenince sifirlanir). */
  storageKey?: string
  /** Ilk acilista (kayitli durum yoksa) gizli baslayacak kolonlar (verilmezse tumu gorunur baslar). */
  defaultHiddenKeys?: string[]
  /** bkz. GÖREV bölüm 5.5 - verilirse en solda checkbox kolonu render edilir;
   * secili satir ID'leri sayfalama/filtreleme boyunca korunur. */
  selectable?: boolean
  /** Bir satirin secilebilir olup olmadigini belirler (varsayilan: hepsi secilebilir - orn.
   * yalnizca OPEN irsaliyeler secilebilir gibi kisitlar icin kullanilir). */
  isRowSelectable?: (row: T) => boolean
  /** Secim degistiginde (satir/tumu toggle) cagrilir - secili ID kumesini tasir. */
  onSelectionChange?: (selectedIds: Set<string | number>) => void
  /** bkz. PROGRESS madde 131 (test.md GAP-12) - hic kayit yokken gosterilecek anlamli mesaj
   * (varsayilan: "Kayit bulunamadi."). Filtre nedeniyle bosalmissa ayri bir mesaj gosterilir. */
  emptyMessage?: string
  /** bkz. GAP-12 - bos-durumda gosterilecek CTA (orn. "+ Yeni ... Ekle" butonu). */
  emptyAction?: ReactNode
}

const DEFAULT_ACTIONS_COLUMN_WIDTH = '110px'
const CUSTOM_ACTIONS_COLUMN_WIDTH = '220px'

let measureCanvasCtx: CanvasRenderingContext2D | null = null
/** bkz. GÖREV bölüm 5.3 - cift tiklamayla auto-fit icin performansli genislik
 * olcumu: gercek DOM node'lari layout'a sokmak yerine tek bir <canvas>
 * baglaminin `measureText`'i kullanilir (donma riski olmadan yuzlerce
 * hucreyi anlik olcebilir). */
function measureTextWidth(text: string, font: string): number {
  if (!measureCanvasCtx) {
    const canvas = document.createElement('canvas')
    measureCanvasCtx = canvas.getContext('2d')
  }
  if (!measureCanvasCtx) return text.length * 7
  measureCanvasCtx.font = font
  return measureCanvasCtx.measureText(text).width
}

/**
 * bkz. docs/ui-patterns.md SS3/SS4 (Standart Liste Sayfasi Sablonu +
 * Tablo Mekanigi). Tum Liste ekranlari bu bileseni kullanir; arama,
 * siralama, sayfalama, sutun bazli filtre ve sanallastirma burada bir
 * kere yazilir.
 *
 * bkz. PROGRESS.md madde 42 - GÖREV bölüm 5 (Tablo/Grid UX Refactoring):
 * en solda opsiyonel checkbox kolonu (sayfalama-korumali coklu secim),
 * kolon ayracindan surukleyerek boyutlandirma + cift-tikla auto-fit
 * (canvas text measurement ile performansli), surukle-birak kolon
 * sirasi (localStorage kalici) eklendi. Islemler kolonuna gorunur
 * "İşlemler" metni + compact genislik verildi (bkz. madde 42).
 *
 * bkz. PROGRESS.md madde 40 - Dinamik Kolon Sabitleme (Pinning) + Carh
 * (Gear) ikonuyla Kolon Gorunurlugu buraya (TEK, paylasilan bilesen) eklendi
 * - boylece bu bileseni kullanan TUM liste ekranlarina otomatik yayilir,
 * ekran basina tekrar yazilmaz. Islemler kolonu HER ZAMAN sagda sabit
 * (sticky right); digerleri kullanicinin basliktaki pin ikonuna
 * tiklamasiyla sola sabitlenir (en fazla 3 - mizanpaj emniyeti).
 *
 * Onemli: header ve govde satirlari native HTML <table> DEGIL, CSS Grid
 * ile hizalanir ve TEK bir `gridTemplateColumns` degerini paylasir (bkz.
 * asagidaki `gridTemplateColumns` degiskeni) - CSS Grid'de `position:
 * sticky` dogrudan grid item'larda sorunsuz calisir (bkz. madde 39).
 */
export function DataTable<T>({
  rows,
  columns,
  getRowId,
  onEdit,
  onDelete,
  editPermission,
  deletePermission,
  renderRowActions,
  actionsWidth,
  pageSize: initialPageSize = 50,
  searchPlaceholder,
  toolbarLeading,
  storageKey,
  defaultHiddenKeys,
  selectable,
  isRowSelectable,
  onSelectionChange,
  emptyMessage,
  emptyAction,
}: DataTableProps<T>) {
  const [search, setSearch] = useState('')
  const [sort, setSort] = useState<{ key: string; direction: 'asc' | 'desc' } | null>(null)
  const [filters, setFilters] = useState<Record<string, FilterValue>>({})
  const [page, setPage] = useState(0)
  // bkz. "TABLO SAYFALAMA VE SAYFA BAŞINA KAYIT DROPDOWN'I" master promptu bölüm 2 -
  // `pageSize` eskiden SADECE bir prop'tu (sayfa yazarı sabit belirliyordu), kullanıcının
  // sayfalama alanindan degistirebilmesi icin dahili, mutable bir state'e cevrildi
  // (baslangic degeri hala `pageSize` prop'undan/varsayilan 50'den gelir).
  const [pageSize, setPageSize] = useState(initialPageSize)
  const [columnsMenuOpen, setColumnsMenuOpen] = useState(false)
  // bkz. kullanıcının paylaştığı referans tasarım görseli - "Gelişmiş Filtreleme Barı":
  // dateRange/enum türündeki sütun filtreleri arama kutusunun YANINDA HER ZAMAN GÖRÜNÜR
  // kontroller olarak da eklendi (GÖREV'in kendi "Fatura Tipi ⌄"/"Durum ⌄"/"📅 Tarih Aralığı"
  // örnekleriyle BİREBİR), diğer türler (text/numberRange) "⚙ Diğer Filtreler" popover'ına
  // taşındı. ÖNEMLİ - bir sonraki geri bildirimde kullanıcı kolon başlığının altındaki
  // hover'da açılan filtre alanlarının da KALMASINI istedi ("onlar kalmaya devam etsin,
  // mouse'la gelince daha soft acilabilir") - o yuzden asagidaki `hoveredKey`/eski
  // sutun-altı filtre bloğu (bkz. `data-table-th-row`'un hemen altı) GERİ EKLENDİ, iki
  // mekanizma (toolbar + hover) artık aynı `filters` state'ini paylaşarak BİRLİKTE calisiyor.
  const [hoveredKey, setHoveredKey] = useState<string | null>(null)
  const [moreFiltersOpen, setMoreFiltersOpen] = useState(false)
  const [openDateFilterKey, setOpenDateFilterKey] = useState<string | null>(null)
  const moreFiltersRef = useRef<HTMLDivElement>(null)
  const dateFilterRefs = useRef<Record<string, HTMLDivElement | null>>({})
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const gearBtnRef = useRef<HTMLButtonElement>(null)
  const onSelectionChangeRef = useRef(onSelectionChange)
  onSelectionChangeRef.current = onSelectionChange

  const allKeys = useMemo(() => columns.map((c) => c.key), [columns])

  const loadStoredState = (): StoredTableState => {
    // bkz. PROGRESS madde 119 bölüm 3 - hicbir kolon VARSAYILAN olarak raptiyeli (pinned)
    // baslamaz; sabitleme tamamen kullaniciya birakilir.
    const defaultState: StoredTableState = {
      visibility: Object.fromEntries(allKeys.map((k) => [k, !defaultHiddenKeys?.includes(k)])),
      pinned: [],
      order: allKeys,
      widths: {},
      pinsResetV119: true,
    }
    if (!storageKey) return defaultState
    try {
      const raw = localStorage.getItem(storageKey)
      if (raw) {
        const parsed = JSON.parse(raw) as Partial<StoredTableState>
        const sameSet = Object.keys(parsed.visibility ?? {}).length === allKeys.length
          && allKeys.every((k) => Object.prototype.hasOwnProperty.call(parsed.visibility ?? {}, k))
        if (sameSet) {
          const parsedOrder = parsed.order?.filter((k) => allKeys.includes(k)) ?? []
          const missingFromOrder = allKeys.filter((k) => !parsedOrder.includes(k))
          return {
            visibility: parsed.visibility!,
            // Eski sürümlerde `defaultPinnedKeys` ile otomatik sabitlenen kolonlar bir kez
            // temizlenir; kullanicinin sonradan KENDI sabitledikleri korunur.
            pinned: parsed.pinsResetV119 ? parsed.pinned ?? [] : [],
            order: [...parsedOrder, ...missingFromOrder],
            widths: parsed.widths ?? {},
            pinsResetV119: true,
          }
        }
      }
    } catch {
      // bozuk/eski JSON - varsayilana dus
    }
    return defaultState
  }

  const [visibility, setVisibility] = useState<Record<string, boolean>>(() => loadStoredState().visibility)
  const [pinned, setPinned] = useState<string[]>(() => loadStoredState().pinned)
  const [columnOrder, setColumnOrder] = useState<string[]>(() => loadStoredState().order)
  const [columnWidths, setColumnWidths] = useState<Record<string, number>>(() => loadStoredState().widths)
  const dragColumnKeyRef = useRef<string | null>(null)
  const resizingRef = useRef<{ key: string; startX: number; startWidth: number } | null>(null)
  const thRefs = useRef<Record<string, HTMLDivElement | null>>({})

  useEffect(() => {
    const stored = loadStoredState()
    setVisibility(stored.visibility)
    setPinned(stored.pinned)
    setColumnOrder(stored.order)
    setColumnWidths(stored.widths)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [storageKey, allKeys.join(',')])

  useEffect(() => {
    if (!storageKey) return
    localStorage.setItem(storageKey, JSON.stringify({ visibility, pinned, order: columnOrder, widths: columnWidths, pinsResetV119: true }))
  }, [storageKey, visibility, pinned, columnOrder, columnWidths])

  useEffect(() => {
    // bkz. PortalMenu.tsx - Görünüm Ayarları (Çark) menüsü artık kendi disina-tiklama
    // kapanmasini KENDISI yönetir (portal ile body'e tasindigi icin buradaki eski
    // `menuRef`-tabanli kontrol GEÇERSİZDİ - artık gerekli değil).
    const onClickOutside = (e: MouseEvent) => {
      if (moreFiltersRef.current && !moreFiltersRef.current.contains(e.target as Node)) {
        setMoreFiltersOpen(false)
      }
      if (openDateFilterKey && !dateFilterRefs.current[openDateFilterKey]?.contains(e.target as Node)) {
        setOpenDateFilterKey(null)
      }
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [openDateFilterKey])

  // bkz. GÖREV bölüm 5.3 - surukle-tut boyutlandirma: mouseup/mousemove
  // document seviyesinde dinlenir (fare hizli hareket edip handle'dan
  // cikabilir).
  useEffect(() => {
    const onMouseMove = (e: MouseEvent) => {
      const r = resizingRef.current
      if (!r) return
      const delta = e.clientX - r.startX
      const newWidth = Math.min(MAX_COLUMN_WIDTH_PX, Math.max(MIN_COLUMN_WIDTH_PX, Math.round(r.startWidth + delta)))
      setColumnWidths((prev) => ({ ...prev, [r.key]: newWidth }))
    }
    const onMouseUp = () => {
      resizingRef.current = null
    }
    document.addEventListener('mousemove', onMouseMove)
    document.addEventListener('mouseup', onMouseUp)
    return () => {
      document.removeEventListener('mousemove', onMouseMove)
      document.removeEventListener('mouseup', onMouseUp)
    }
  }, [])

  const startResize = (key: string, e: React.MouseEvent) => {
    e.preventDefault()
    e.stopPropagation()
    const rect = thRefs.current[key]?.getBoundingClientRect()
    resizingRef.current = { key, startX: e.clientX, startWidth: rect?.width ?? 140 }
  }

  /** bkz. GÖREV bölüm 5.3 - cift-tiklama auto-fit VE asagidaki mount-time otomatik genislik
   * efekti tarafindan PAYLASILAN olcum: bir kolonun mevcut sayfadaki en genis basligi/hucresini
   * canvas ile olcup, kenar bosluguyla birlikte nihai piksel genisligi dondurur. */
  const measureAutoWidth = (col: ColumnDef<T>, rowsToMeasure: T[]): number => {
    const headerFont = '700 12px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif'
    const cellFont = '13px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif'
    let maxWidth = measureTextWidth(col.header, headerFont)
    for (const row of rowsToMeasure) {
      const text = String(col.accessor(row) ?? '-')
      const w = measureTextWidth(text, cellFont)
      if (w > maxWidth) maxWidth = w
    }
    return Math.min(MAX_COLUMN_WIDTH_PX, Math.max(MIN_COLUMN_WIDTH_PX, Math.ceil(maxWidth) + 44))
  }

  const autoFitColumn = (col: ColumnDef<T>) => {
    setColumnWidths((prev) => ({ ...prev, [col.key]: measureAutoWidth(col, pageRows) }))
  }

  const togglePin = (key: string) => {
    setPinned((prev) => {
      if (prev.includes(key)) return prev.filter((k) => k !== key)
      if (prev.length >= MAX_PINNED_COLUMNS) return prev
      return [...prev, key]
    })
  }

  // bkz. PROGRESS madde 115 (Full RBAC) - editPermission/deletePermission verilmişse ilgili ikon yalnızca yetki
  // varsa gösterilir. Verilmemişse (madde 242 adım 4) içinde bulunulan ekranın UPDATE/DELETE buton izni kullanılır
  // (PageGuard bağlamı). Düzenleme izni olmayan kullanıcıda satırı açmanın tek yolu kaybolmasın diye Düzenle yerine
  // "Görüntüle" gösterilir - kaydetme zaten API'de engellenir.
  const { hasPermission } = usePermissions()
  const pageCanUpdate = usePageAction('UPDATE')
  const pageCanDelete = usePageAction('DELETE')
  const mayEdit = editPermission ? hasPermission(editPermission) : pageCanUpdate
  const canEdit = !!onEdit && mayEdit
  const canView = !!onEdit && !mayEdit
  const canDelete = !!onDelete && (deletePermission ? hasPermission(deletePermission) : pageCanDelete)
  const hasActions = !!(canEdit || canView || canDelete || renderRowActions)
  const canByTitle = useTitleActionFilter()
  const resolvedActionsWidth = actionsWidth ?? (renderRowActions ? CUSTOM_ACTIONS_COLUMN_WIDTH : DEFAULT_ACTIONS_COLUMN_WIDTH)
  // bkz. yorum yukarida - aksiyon yoksa bile carh (gorunurluk) icin dar bir sutun.
  const showActionsColumn = hasActions || columns.length > 0
  const actionsColumnWidth = hasActions ? resolvedActionsWidth : '60px'

  const orderedAllColumns = useMemo(() => {
    const byKey = new Map(columns.map((c) => [c.key, c]))
    return columnOrder.map((k) => byKey.get(k)).filter((c): c is ColumnDef<T> => !!c)
  }, [columns, columnOrder])

  const visibleColumns = useMemo(() => orderedAllColumns.filter((c) => visibility[c.key] !== false), [orderedAllColumns, visibility])
  const pinnedColumns = useMemo(
    () => visibleColumns.filter((c) => pinned.includes(c.key)),
    [visibleColumns, pinned],
  )
  const scrollableColumns = useMemo(
    () => visibleColumns.filter((c) => !pinned.includes(c.key)),
    [visibleColumns, pinned],
  )
  const orderedColumns = useMemo(() => [...pinnedColumns, ...scrollableColumns], [pinnedColumns, scrollableColumns])

  // bkz. kullanıcı geri bildirimi ("tablolarda kolon isimlerinin görünebilmesi için
  // tabloların genişliğini profesyonel bir şekilde ayarla") - `width` belirtmeyen sütunlar
  // eskiden duz `1fr` alıyordu, yani sutun basligi UZUNLUGUNDAN bagimsiz hepsi ayni payi
  // paylasiyordu; kisa basliklar (orn. "Tarih") uzun basliklarla (orn. "Odeme Statusu")
  // AYNI genislikte kalinca ikincisi kirpilabiliyordu. `minmax(...)` tabani, sutun
  // basliginin YAKLASIK genisligini (karakter basina ~7.2px + dolgu) HER ZAMAN garanti
  // eder - bu TEK degisiklik `width` belirtmeyen TUM sayfalardaki tablolara otomatik
  // yayilir (bkz. DataTable'in paylasilan bilesen ilkesi).
  // bkz. PROGRESS madde 119 bölüm 2 - kolon BAŞLIKLARI asla kesilmez: her track'in alt
  // sınırı, başlık metninin yaklaşık genişliği (karakter başına ~7.2px + ikon/dolgu payı)
  // kadar garanti edilir - `width` verilmiş kolonlarda bile.
  const headerFloorPx = (col: ColumnDef<T>): number => Math.max(72, Math.round(col.header.length * 7.2) + 52)
  /** bkz. PROGRESS madde 119 bölüm 0 (KRİTİK) - `col.width` DÜZ piksel ("160px") OLABİLİR ya da
   * ZATEN bir CSS grid track fonksiyonu ("minmax(160px, 1.3fr)", "clamp(...)" vb.) olabilir.
   * İlk sürüm ikincisini de körlemesine `minmax(...)` içine sarıyordu → `minmax(153px,
   * minmax(160px,1.3fr))` GEÇERSİZ CSS → tüm `grid-template-columns` reddediliyor → grid
   * çöküp hücreler DİKEYDE alt alta yığılıyordu. Artık yalnızca DÜZ piksel değerlere taban
   * uygulanır; karmaşık track'ler olduğu gibi bırakılır. */
  const PLAIN_PX = /^\s*\d+(\.\d+)?px\s*$/
  // Dinamik genişlik: her (sabitlenmemiş) kolon `minmax(taban px, ağırlık fr)` alır - tablo
  // ekran genişliğini HER ZAMAN doldurur (sabit px'ler solda toplanıp sağda boşluk bırakmaz),
  // kolon çoğalınca taban altına SIKIŞMAZ ve tablo yatay kaydırılır. Ağırlık = istenen px
  // (kaydedilmiş/`width`), genişlik verilmemiş metin kolonları 240. Sabitlenmiş (pinned)
  // kolonlar sticky `left` ofsetleri px'e dayandığından sabit px kalır.
  const FLEX_DEFAULT_WEIGHT = 240
  const widthFor = (col: ColumnDef<T>): string => {
    const floor = headerFloorPx(col)
    const pinned = pinnedColumns.some((p) => p.key === col.key)
    const stored = columnWidths[col.key]
    if (stored != null) {
      const px = Math.max(stored, floor)
      return pinned ? `${px}px` : `minmax(${px}px, ${px}fr)`
    }
    if (col.width) {
      if (PLAIN_PX.test(col.width)) {
        const px = Math.max(Number.parseInt(col.width, 10), floor)
        return pinned ? `${px}px` : `minmax(${px}px, ${px}fr)`
      }
      return col.width
    }
    return `minmax(${Math.max(96, floor)}px, ${FLEX_DEFAULT_WEIGHT}fr)`
  }
  /** `col.width` içindeki ilk `<n>px` değerini (track minimumu) çıkarır; yoksa header tabanı. */
  const trackMinFromWidth = (col: ColumnDef<T>): number => {
    const floor = headerFloorPx(col)
    if (!col.width) return Math.max(96, floor)
    const m = col.width.match(/(\d+(?:\.\d+)?)px/)
    return Math.max(floor, m ? Math.round(Number.parseFloat(m[1])) : floor)
  }

  const pinnedLeftOffsets = useMemo(() => {
    let cumulative = selectable ? CHECKBOX_COLUMN_WIDTH_PX : 0
    const offsets = new Map<string, number>()
    for (const c of pinnedColumns) {
      offsets.set(c.key, cumulative)
      const widthPx = columnWidths[c.key] ?? (c.width ? Number.parseInt(c.width, 10) : NaN)
      cumulative += Number.isFinite(widthPx) ? widthPx : DEFAULT_PINNED_WIDTH_PX
    }
    return offsets
  }, [pinnedColumns, columnWidths, selectable])

  const gridTemplateColumns = useMemo(
    () =>
      [
        ...(selectable ? [`${CHECKBOX_COLUMN_WIDTH_PX}px`] : []),
        ...orderedColumns.map((c) => widthFor(c)),
        ...(showActionsColumn ? [actionsColumnWidth] : []),
      ].join(' '),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [orderedColumns, showActionsColumn, actionsColumnWidth, columnWidths, selectable],
  )

  // bkz. PROGRESS madde 119 bölüm 4 - header ve gövde satırları AYNI CSS Grid şablonunu
  // paylaşır; tek scrollport'ta (bkz. .data-table-container) yatay kayarken hizalarının
  // birebir kalması için ikisine de AYNI `min-width` (tüm track minimumlarının toplamı)
  // verilir. Viewport bundan genişse `1fr` track'ler boşluğu paylaşır; darsa tablo taşar
  // ve `.data-table-container` yatay kaydırılır - her iki durumda header == gövde genişliği.
  const tableMinWidth = useMemo(() => {
    const trackMinPx = (c: ColumnDef<T>): number =>
      columnWidths[c.key] != null ? Math.max(columnWidths[c.key], headerFloorPx(c)) : trackMinFromWidth(c)
    let total = selectable ? CHECKBOX_COLUMN_WIDTH_PX : 0
    for (const c of orderedColumns) total += trackMinPx(c)
    if (showActionsColumn) total += Number.parseInt(actionsColumnWidth, 10) || 60
    return total
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [orderedColumns, showActionsColumn, actionsColumnWidth, columnWidths, selectable])

  const isFilterActive = (value: FilterValue): boolean => {
    if (value == null) return false
    if (typeof value === 'string') return value.trim() !== ''
    const range = value as NumberRangeFilter & DateRangeFilter
    return range.min != null || range.max != null || range.from != null || range.to != null
  }

  const searchableColumns = columns.filter((c) => c.searchable ?? c.filterType === 'text' ?? true)

  // bkz. yukarıdaki state yorumu - tür-bazlı ayrım: dateRange/enum HER ZAMAN görünür araç
  // çubuğuna, text/numberRange "Diğer Filtreler" popover'ına gider.
  const toolbarFilterColumns = columns.filter((c) => c.filterType === 'enum' || c.filterType === 'dateRange')
  const moreFilterColumns = columns.filter((c) => c.filterType === 'text' || c.filterType === 'numberRange')
  const activeMoreFilterCount = moreFilterColumns.filter((c) => isFilterActive(filters[c.key])).length
  // bkz. yukarıdaki `hoveredKey` yorumu - kolon başlığının altındaki filtre alanı hover'da
  // VEYA o kolonda zaten aktif bir filtre varken (fare çekilse bile kaybolmasın) görünür.
  const shouldShowFilterInput = (key: string) => hoveredKey === key || isFilterActive(filters[key])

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
        } else if (col.filterType === 'dateRange') {
          const dateStr = String(cellValue ?? '').slice(0, 10)
          const range = filterValue as DateRangeFilter
          if (range.from && !(dateStr >= range.from)) return false
          if (range.to && !(dateStr <= range.to)) return false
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

  // bkz. kullanıcı talebi (2. tur) - "hücreler alta geçmesin, o zaman kolon genişlesin": `width`
  // BELİRTİLMEMİŞ kolonlar eskiden düz `1fr` alıp mevcut alanı bölüşüyordu, bu da uzun serbest
  // metinli kolonların (ör. ETTN UUID'si) gereğinden dar kalıp satır içi kırılmasına yol
  // açıyordu. Böyle kolonlar için, sayfa ilk yüklendiğinde (veya kolon kümesi değiştiğinde),
  // kullanıcı manuel bir genişlik ayarlamadıysa, çift-tıkla-sığdır İLE AYNI ölçüm otomatik
  // uygulanır - kolon artık mevcut sayfadaki gerçek içeriğe göre baştan doğru genişlikte açılır.
  // `col.width` VERİLMİŞ kolonlara DOKUNULMAZ (sayfa yazarının bilinçli tercihi korunur).
  useEffect(() => {
    if (pageRows.length === 0) return
    setColumnWidths((prev) => {
      let changed = false
      const next = { ...prev }
      for (const col of columns) {
        if (col.width) continue
        if (next[col.key] != null) continue
        next[col.key] = measureAutoWidth(col, pageRows)
        changed = true
      }
      return changed ? next : prev
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pageRows, columns])

  // bkz. PROGRESS madde 119 bölüm 4 - sanallaştırıcının kaydırma elemanı artık TEK
  // scrollport olan `.data-table-container` (eskiden ayrı `.data-table-scroll`). Sticky
  // header bu scrollport'un AKIŞINDA (spacer'dan önce) durduğundan, sanallaştırıcıya
  // satırların başladığı ofset (`scrollMargin` = header yüksekliği) bildirilir.
  const containerRef = useRef<HTMLDivElement>(null)
  const headerRowRef = useRef<HTMLDivElement>(null)
  const [headerHeight, setHeaderHeight] = useState(0)
  useEffect(() => {
    const el = headerRowRef.current
    if (!el || typeof ResizeObserver === 'undefined') return
    const update = () => setHeaderHeight(el.offsetHeight)
    update()
    const ro = new ResizeObserver(update)
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  const rowVirtualizer = useVirtualizer({
    count: pageRows.length,
    getScrollElement: () => containerRef.current,
    estimateSize: () => 40,
    overscan: 8,
    scrollMargin: headerHeight,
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

  const rowGridStyle: CSSProperties = { display: 'grid', gridTemplateColumns, minWidth: tableMinWidth }

  const thClass = (key: string) => `data-table-th${pinned.includes(key) ? ' data-table-th-pinned' : ''}`
  const thStyle = (key: string): CSSProperties | undefined =>
    pinned.includes(key) ? { left: pinnedLeftOffsets.get(key) } : undefined
  const tdClass = (key: string) => `data-table-td${pinned.includes(key) ? ' data-table-td-pinned' : ''}`
  const tdStyle = (key: string): CSSProperties | undefined =>
    pinned.includes(key) ? { left: pinnedLeftOffsets.get(key) } : undefined

  // bkz. GÖREV bölüm 5.5 (Coklu Secim Checkbox Entegrasyonu) - secim
  // sayfalama BOYUNCA (ID bazli) korunur; header checkbox yalnizca MEVCUT
  // sayfadaki secilebilir satirlari kontrol eder.
  const selectablePageRows = useMemo(
    () => pageRows.filter((r) => !isRowSelectable || isRowSelectable(r)),
    [pageRows, isRowSelectable],
  )
  const allPageSelected = selectablePageRows.length > 0 && selectablePageRows.every((r) => selectedIds.has(getRowId(r)))
  const somePageSelected = selectablePageRows.some((r) => selectedIds.has(getRowId(r)))
  const headerCheckboxRef = useRef<HTMLInputElement>(null)
  useEffect(() => {
    if (headerCheckboxRef.current) headerCheckboxRef.current.indeterminate = !allPageSelected && somePageSelected
  }, [allPageSelected, somePageSelected])

  const toggleSelectAllPage = () => {
    setSelectedIds((prev) => {
      const next = new Set(prev)
      if (allPageSelected) {
        for (const r of selectablePageRows) next.delete(getRowId(r))
      } else {
        for (const r of selectablePageRows) next.add(getRowId(r))
      }
      onSelectionChangeRef.current?.(next)
      return next
    })
  }

  const toggleRowSelected = (row: T) => {
    const id = getRowId(row)
    setSelectedIds((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      onSelectionChangeRef.current?.(next)
      return next
    })
  }

  return (
    <div className="data-table" role="table">
      <div className="data-table-toolbar">
        <div className="data-table-search-wrap">
          <Search size={15} className="data-table-search-icon" aria-hidden="true" />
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
        <div className="data-table-filter-bar">
          {toolbarLeading}
          {toolbarFilterColumns.map((col) => {
            if (col.filterType === 'enum') {
              const active = isFilterActive(filters[col.key])
              return (
                <select
                  key={col.key}
                  className={`data-table-filter-select${active ? ' data-table-filter-active' : ''}`}
                  value={(filters[col.key] as string) ?? ''}
                  onChange={(e) => updateFilter(col.key, e.target.value === '' ? undefined : e.target.value)}
                >
                  <option value="">{col.header}</option>
                  {col.enumOptions?.map((opt) => (
                    <option key={opt} value={opt}>
                      {col.enumLabels?.[opt] ?? opt}
                    </option>
                  ))}
                </select>
              )
            }
            const range = (filters[col.key] as DateRangeFilter) ?? {}
            const active = isFilterActive(filters[col.key])
            const isOpen = openDateFilterKey === col.key
            return (
              <div
                key={col.key}
                className="data-table-date-filter"
                ref={(el) => {
                  dateFilterRefs.current[col.key] = el
                }}
              >
                <button
                  type="button"
                  className={`data-table-filter-chip${active ? ' data-table-filter-active' : ''}`}
                  onClick={() => setOpenDateFilterKey((k) => (k === col.key ? null : col.key))}
                >
                  <CalendarRange size={14} />
                  {active ? `${range.from ?? '…'} – ${range.to ?? '…'}` : col.header}
                </button>
                {isOpen && (
                  <div className="data-table-date-filter-popover">
                    <label>
                      Başlangıç
                      <DateField value={range.from ?? ''} onChange={(e) => updateFilter(col.key, { ...range, from: e.target.value || undefined })} />
                    </label>
                    <label>
                      Bitiş
                      <DateField value={range.to ?? ''} onChange={(e) => updateFilter(col.key, { ...range, to: e.target.value || undefined })} />
                    </label>
                    {active && (
                      <button type="button" className="data-table-filter-clear" onClick={() => updateFilter(col.key, undefined)}>
                        Temizle
                      </button>
                    )}
                  </div>
                )}
              </div>
            )
          })}
          {moreFilterColumns.length > 0 && (
            <div className="data-table-more-filters" ref={moreFiltersRef}>
              <button
                type="button"
                className={`data-table-filter-chip${activeMoreFilterCount > 0 ? ' data-table-filter-active' : ''}`}
                onClick={() => setMoreFiltersOpen((v) => !v)}
              >
                <SlidersHorizontal size={14} />
                Diğer Filtreler
                {activeMoreFilterCount > 0 && <span className="data-table-filter-count">{activeMoreFilterCount}</span>}
              </button>
              {moreFiltersOpen && (
                <div className="data-table-more-filters-popover">
                  {moreFilterColumns.map((col) => (
                    <div key={col.key} className="data-table-more-filters-row">
                      <span className="data-table-more-filters-label">{col.header}</span>
                      {col.filterType === 'numberRange' ? (
                        <div style={{ display: 'flex', gap: 6 }}>
                          <input
                            type="number"
                            placeholder="min"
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
                            value={(filters[col.key] as NumberRangeFilter)?.max ?? ''}
                            onChange={(e) =>
                              updateFilter(col.key, {
                                ...(filters[col.key] as NumberRangeFilter),
                                max: e.target.value === '' ? undefined : Number(e.target.value),
                              })
                            }
                          />
                        </div>
                      ) : (
                        <input
                          placeholder="içerir..."
                          value={(filters[col.key] as string) ?? ''}
                          onChange={(e) => updateFilter(col.key, e.target.value)}
                        />
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>
        {selectable && selectedIds.size > 0 && <span className="data-table-selected-count">{selectedIds.size} kayit secildi</span>}
      </div>

      <div className="data-table-container" ref={containerRef}>
      <div className="data-table-header-row" role="row" style={rowGridStyle} ref={headerRowRef}>
        {selectable && (
          <div role="columnheader" className="data-table-th data-table-th-checkbox">
            <input ref={headerCheckboxRef} type="checkbox" checked={allPageSelected} onChange={toggleSelectAllPage} />
          </div>
        )}
        {orderedColumns.map((col) => (
          <div
            key={col.key}
            ref={(el) => {
              thRefs.current[col.key] = el
            }}
            role="columnheader"
            className={thClass(col.key)}
            style={thStyle(col.key)}
            onMouseEnter={() => setHoveredKey(col.key)}
            onMouseLeave={() => setHoveredKey((k) => (k === col.key ? null : k))}
            draggable
            onDragStart={() => {
              dragColumnKeyRef.current = col.key
            }}
            onDragOver={(e) => e.preventDefault()}
            onDrop={() => {
              const dragKey = dragColumnKeyRef.current
              dragColumnKeyRef.current = null
              if (!dragKey || dragKey === col.key) return
              setColumnOrder((prev) => {
                const next = [...prev]
                const fromIdx = next.indexOf(dragKey)
                const toIdx = next.indexOf(col.key)
                if (fromIdx === -1 || toIdx === -1) return prev
                next.splice(fromIdx, 1)
                next.splice(toIdx, 0, dragKey)
                return next
              })
            }}
          >
            <div className="data-table-th-row">
              <div
                className="data-table-th-label"
                onClick={() => toggleSort(col.key)}
                title={col.headerTooltip ?? col.header}
              >
                {col.header}
                {sort?.key === col.key && <span>{sort.direction === 'asc' ? ' ▲' : ' ▼'}</span>}
              </div>
              <button
                type="button"
                className={`data-table-pin-btn${pinned.includes(col.key) ? ' data-table-pin-btn-active' : ''}`}
                title={
                  pinned.includes(col.key)
                    ? 'Sabitlemeyi kaldır'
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
            {/* bkz. yukarıdaki `hoveredKey` yorumu - GERİ EKLENEN kolon-başlığı-altı filtre
             * alanı. Her zaman DOM'da mount edilir (koşullu render yerine `data-table-filter-open`
             * sınıfı toggle edilir) - bu, CSS transition'ın (max-height/opacity) çalışabilmesi
             * için gerekli; eski sürümde koşullu mount/unmount ANİ açılıp kapanıyordu. */}
            {col.filterType && (
              <div
                className={`data-table-filter${shouldShowFilterInput(col.key) ? ' data-table-filter-open' : ''}`}
                onClick={(e) => e.stopPropagation()}
              >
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
                {col.filterType === 'dateRange' && (
                  <div style={{ display: 'flex', gap: 4 }}>
                    <DateField style={{ width: '7.5rem' }}
                      value={(filters[col.key] as DateRangeFilter)?.from ?? ''}
                      onChange={(e) =>
                        updateFilter(col.key, {
                          ...(filters[col.key] as DateRangeFilter),
                          from: e.target.value === '' ? undefined : e.target.value,
                        })
                      } />
                    <DateField style={{ width: '7.5rem' }}
                      value={(filters[col.key] as DateRangeFilter)?.to ?? ''}
                      onChange={(e) =>
                        updateFilter(col.key, {
                          ...(filters[col.key] as DateRangeFilter),
                          to: e.target.value === '' ? undefined : e.target.value,
                        })
                      } />
                  </div>
                )}
                {col.filterType === 'enum' && (
                  <select value={(filters[col.key] as string) ?? ''} onChange={(e) => updateFilter(col.key, e.target.value)}>
                    <option value="">(tümü)</option>
                    {col.enumOptions?.map((opt) => (
                      <option key={opt} value={opt}>
                        {col.enumLabels?.[opt] ?? opt}
                      </option>
                    ))}
                  </select>
                )}
              </div>
            )}
            {/* bkz. GÖREV bölüm 5.3 - surukleyerek boyutlandirma ayraci; cift
             * tiklama icerige gore otomatik sigdirir (canvas text measurement). */}
            <div
              className="data-table-resize-handle"
              onMouseDown={(e) => startResize(col.key, e)}
              onDoubleClick={(e) => {
                e.stopPropagation()
                autoFitColumn(col)
              }}
              title="Sürükleyerek boyutlandır, çift tıklayarak sığdır"
            />
          </div>
        ))}
        {showActionsColumn && (
          <div role="columnheader" className="data-table-th data-table-th-actions data-table-th-pinned-right">
            <span className="data-table-actions-label">İşlemler</span>
            <div style={{ position: 'relative', display: 'flex', justifyContent: 'flex-end' }}>
              <button
                ref={gearBtnRef}
                type="button"
                className="data-table-gear-btn"
                title="Kolonlar"
                onClick={() => setColumnsMenuOpen((v) => !v)}
              >
                &#9881;
              </button>
              {/* bkz. PortalMenu.tsx sınıf yorumu - `document.body`ye taşınan, ata zincirinin
               * overflow/sticky sınırlarından tamamen bağımsız açılır menü (bkz. GÖREV bölüm 7). */}
              <PortalMenu open={columnsMenuOpen} anchorRef={gearBtnRef} onClose={() => setColumnsMenuOpen(false)}>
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
              </PortalMenu>
            </div>
          </div>
        )}
      </div>

      {/* bkz. PROGRESS madde 119 bölüm 4 - kaydırma artık `.data-table-container`da (tek
          scrollport); bu sarmalayıcı yalnızca sanallaştırıcının yükseklik-tutucusunu
          barındırır. `minWidth` header ile birebir hizayı garanti eder. */}
      <div className="data-table-scroll">
        <div style={{ height: rowVirtualizer.getTotalSize(), position: 'relative', minWidth: tableMinWidth }}>
          {rowVirtualizer.getVirtualItems().map((virtualRow) => {
            const row = pageRows[virtualRow.index]
            const rowId = getRowId(row)
            const rowSelectable = !isRowSelectable || isRowSelectable(row)
            return (
              <div
                key={rowId}
                ref={rowVirtualizer.measureElement}
                data-index={virtualRow.index}
                role="row"
                className="data-table-row"
                style={{
                  ...rowGridStyle,
                  position: 'absolute',
                  top: 0,
                  left: 0,
                  width: '100%',
                  // bkz. kullanıcı talebi - metin artık kesilmeyip kırıldığından satır
                  // yüksekliği içeriğe göre DİNAMİK: `measureElement` (yukarıda) gerçek
                  // render edilmiş yüksekliği ölçüp virtualizer'a bildirir; `estimateSize`
                  // (40px) yalnızca ilk/ölçülmemiş tahmindir - min-height ile alt sınır korunur.
                  minHeight: virtualRow.size,
                  // bkz. madde 119 bölüm 4 - `virtualRow.start` scrollMargin'i (header
                  // yüksekliği) İÇERİR; satırlar zaten header'dan SONRA başlayan spacer'ın
                  // içinde konumlandığından bu ofset düşülür.
                  transform: `translateY(${virtualRow.start - rowVirtualizer.options.scrollMargin}px)`,
                }}
              >
                {selectable && (
                  <div role="cell" className="data-table-td data-table-td-checkbox">
                    {rowSelectable && (
                      <input type="checkbox" checked={selectedIds.has(rowId)} onChange={() => toggleRowSelected(row)} />
                    )}
                  </div>
                )}
                {orderedColumns.map((col) => {
                  // bkz. PROGRESS madde 119 bölüm 2 - "Akıllı Metin Taşma": hücre içeriği kolon
                  // genişliğinden uzunsa `...` ile kesilir (CSS) ve ÜZERİNE GELİNCE tam metin
                  // tooltip'te görünür. Kısa içerikte tooltip verilmez (gereksiz görsel gürültü).
                  const cellText = String(col.accessor(row) ?? '')
                  return (
                    <div
                      key={col.key}
                      role="cell"
                      className={tdClass(col.key)}
                      style={tdStyle(col.key)}
                      title={cellText.length > 12 ? cellText : undefined}
                    >
                      {col.render ? col.render(row) : displayCellText(cellText) || '-'}
                    </div>
                  )
                })}
                {showActionsColumn && (
                  <div role="cell" className="data-table-td data-table-actions data-table-td-pinned-right">
                    {renderRowActions ? filterActionButtons(renderRowActions(row), canByTitle) : null}
                    {canEdit && (
                      <button type="button" title="Düzenle" onClick={() => onEdit!(row)}>
                        <Pencil size={16} />
                      </button>
                    )}
                    {canView && (
                      <button type="button" title="Görüntüle" onClick={() => onEdit!(row)}>
                        <Eye size={16} />
                      </button>
                    )}
                    {canDelete && (
                      <button type="button" title="Sil" onClick={() => onDelete!(row)}>
                        <Trash2 size={16} />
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

      {/* bkz. PROGRESS madde 131 (test.md GAP-12) - anlamlı boş-durum: hiç kayıt yoksa mesaj + CTA;
          filtre/arama nedeniyle boşaldıysa ayrı bir ipucu. */}
      {sortedRows.length === 0 && (
        <div className="data-table-empty-state" style={{ padding: '2.5rem 1rem', textAlign: 'center', color: 'var(--color-text-secondary, #6b7280)' }}>
          {rows.length > 0 ? (
            <p style={{ margin: 0 }}>Filtre/arama kriterlerine uyan kayıt yok. Filtreleri temizleyip tekrar deneyin.</p>
          ) : (
            <>
              <p style={{ margin: '0 0 0.75rem' }}>{emptyMessage ?? 'Henüz kayıt bulunmuyor.'}</p>
              {emptyAction}
            </>
          )}
        </div>
      )}

      <div className="data-table-pagination">
        <button type="button" className="data-table-page-btn" disabled={safePage === 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
          &laquo; Önceki
        </button>
        {/* bkz. "GLOBAL LİSTE EKRANLARI UI/UX STANDARTLAŞTIRMASI" master prompt bölüm 1.D
         * "Aktif kayıt durumu" - eski "Sayfa X / Y (Z kayıt)" ifadesi GÖREV'in istediği
         * "1 - 13 / 13 kayıt" (görünen aralık) formatına çevrildi. */}
        <span className="data-table-page-info">
          {sortedRows.length === 0 ? 0 : safePage * pageSize + 1} - {Math.min((safePage + 1) * pageSize, sortedRows.length)} / {sortedRows.length} kayit
        </span>
        <div className="data-table-pagination-right">
          {/* bkz. "TABLO SAYFALAMA VE SAYFA BAŞINA KAYIT DROPDOWN'I" master promptu bölüm 2 -
           * "Sol: Önceki, Orta: 1-20/120 kayıt, Sağ: [Sayfa Boyutu ∨][Sonraki]". Secim
           * degisince hem `pageSize` state'i hem de mevcut sayfa 0'a resetlenir (aksi halde
           * kullanici buyuk bir sayfa boyutuna gecince o an bulundugu sayfa indexi artik
           * GECERSIZ/bos bir araliga isaret edebilirdi). */}
          <label className="data-table-page-size">
            <span>Sayfa Boyutu:</span>
            <select
              value={pageSize}
              onChange={(e) => {
                setPageSize(Number(e.target.value))
                setPage(0)
              }}
            >
              <option value={20}>20</option>
              <option value={50}>50</option>
              <option value={100}>100</option>
              <option value={500}>500</option>
            </select>
          </label>
          <button
            type="button"
            className="data-table-page-btn data-table-page-btn-primary"
            disabled={safePage >= pageCount - 1}
            onClick={() => setPage((p) => Math.min(pageCount - 1, p + 1))}
          >
            Sonraki &raquo;
          </button>
        </div>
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
      const confirmed = await confirmDialog(data.message ?? 'Bu kayıtla ilişkili hareketler var. Yine de silmek istiyor musunuz?')
      if (!confirmed) return false
      try {
        await deleteFn(true)
        return true
      } catch (err2: any) {
        void alertDialog(err2?.response?.data?.message ?? 'Silme işlemi başarısız.')
        return false
      }
    }
    void alertDialog(data?.message ?? 'Silme işlemi başarısız.')
    return false
  }
}

/**
 * bkz. PROGRESS madde 162 FAZ 8 - `deleteWithConfirm` ile BİREBİR AYNI 409+{needsConfirmation}
 * onay-ve-tekrar-dene mekanizması, silme dışındaki (örn. mükerrer belge no ile fatura OLUŞTURMA)
 * WARN_AND_ALLOW-tarzı eylemler için - isim çağrı yerinde yanıltıcı olmasın diye takma ad olarak
 * eklendi, mevcut silme çağrı yerleri (WarehouseListPage vb.) DEĞİŞMEDEN çalışmaya devam eder.
 */
export const mutateWithConfirm = deleteWithConfirm
