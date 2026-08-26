import {
  AlertTriangle,
  BarChart3,
  BookOpen,
  BookText,
  Boxes,
  Briefcase,
  Building2,
  Calculator,
  CalendarRange,
  TrendingDown,
  ChevronLeft,
  ChevronRight,
  Clock,
  ClipboardList,
  Coins,
  Columns2,
  CreditCard,
  FileInput,
  FileSignature,
  FileText,
  Files,
  FolderCog,
  Gauge,
  History,
  Hourglass,
  IdCard,
  Inbox,
  Landmark,
  Link2,
  ListChecks,
  ListOrdered,
  ListTree,
  NotebookPen,
  Package,
  PackageSearch,
  Palmtree,
  Percent,
  PieChart,
  Monitor,
  Receipt,
  Repeat,
  Scale,
  ScrollText,
  Send,
  Settings,
  ShoppingBag,
  SlidersHorizontal,
  TrendingUp,
  Truck,
  UserCog,
  Users,
  Wallet,
  Wand2,
  Warehouse as WarehouseIcon,
  Wrench,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'
import { AppSelectionProvider } from './AppSelectionContext'
import { NotificationProvider } from './NotificationContext'
import { SystemSettingsProvider } from './SystemSettingsContext'
import { TopBar } from './TopBar'
import { ToastContainer } from '../components/ToastContainer'

const MODULE_LABELS: Record<string, string> = {
  SALES: 'Satis',
  PURCHASE: 'Satin Alma',
  INVENTORY: 'Stok',
  FINANCE: 'Finans',
  ACCOUNTING: 'Muhasebe',
  // bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 1 - Sidebar Navigasyon Hiyerarşisi.
  HR: 'Insan Kaynaklari',
  SYSTEM: 'Sistem',
  // bkz. GÖREV bölüm 7 (madde 46) - E-Dönüşüm / E-Fatura Yönetimi (yeni, bagimsiz bir modul -
  // Giden/Gelen e-Fatura listeleri Satis/Satin Alma'nin ALT kategorisi degil, kendi basina bir
  // bolum olarak istendi). bkz. "ERP Frontend UI/UX İyileştirmeleri" master prompt (bölüm 2) -
  // modul basligi "E-Dönüşüm" olarak sadelestirildi (eskiden "E-Donusum Modulu"), alt-baslik
  // "Fatura Yönetimi" (eskiden "E-Fatura Yönetimi") artik AÇILIR/KAPANIR bir akordiyon grubu
  // (bkz. MODULE_STATIC_SUBGROUP_LABEL ve asagidaki render - useSubcategories dalindaki AYNI
  // toggleGroup/isOpen mekanizmasini kullanir).
  EFATURA: 'E-Dönüşüm',
}

// bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
// prompt bölüm 14 - "E-Dönüşüm > {e-Fatura, e-İrsaliye}" iki AYRI akordiyon grubu (eskiden
// EFATURA modülünün TEK bir "Fatura Yönetimi" statik alt-grubu vardı - bkz. bu satırların eski
// hali için git geçmişi; artık rota ÖN EKİNE göre (route prefix) BİRDEN FAZLA statik alt-grup
// türetilir, her biri İşlemler/Raporlar/Kurulum ile AYNI aç/kapa (toggleGroup+
// manuallyOpenGroups) akordiyon davranışını kullanır).
const EFATURA_STATIC_SUBGROUPS: { prefix: string; key: string; label: string; icon: LucideIcon }[] = [
  { prefix: '/efatura/', key: 'EFATURA_INVOICE', label: 'e-Fatura', icon: FileText },
  { prefix: '/edespatch/', key: 'EFATURA_DESPATCH', label: 'e-İrsaliye', icon: Truck },
]

// bkz. PROGRESS.md madde 41 - GÖREV bölüm 2 (Ikon Standartlastirmasi): emoji/
// rengarenk ucuncu-taraf ikonlar kaldirildi, tek bir vektorel ikon
// kutuphanesi (lucide-react) ile monokrom (currentColor) semantik ikonlara
// gecirildi.
const ROUTE_ICONS: Record<string, LucideIcon> = {
  '/sales/customers': Users,
  '/sales/invoices': FileText,
  // bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt
  // bölüm 1 - eski tekil `/sales/pos` (ShoppingCart) bu iki rotayla DEĞİŞTİRİLDİ.
  '/sales/pos/terminal': Monitor,
  '/sales/pos/receipts': Receipt,
  '/sales/delivery-notes': Truck,
  '/sales/settings/customer-groups': UserCog,
  '/purchases/suppliers': PackageSearch,
  '/purchases/invoices': FileText,
  '/purchases/delivery-notes': Truck,
  '/purchases/settings/supplier-groups': UserCog,
  '/inventory/products': Package,
  '/inventory/warehouses': WarehouseIcon,
  '/inventory/drivers': Truck,
  '/inventory/stock-opening': FileInput,
  '/inventory/counting/list': ListOrdered,
  // bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt
  // bölüm 1 - Hareket sayfaları İŞLEMLER'den RAPORLAR'a taşındı (rota "/reports/" öneki
  // aldığı için categorize() otomatik olarak REPORTS'a yerleştirir, ayrı bir özel-durum
  // KODU gerekmedi).
  '/sales/reports/movements': TrendingUp,
  '/purchases/reports/movements': TrendingDown,
  '/inventory/reports/movements': Repeat,
  '/inventory/reports/current-status': Gauge,
  '/inventory/reports/reorder-alerts': AlertTriangle,
  '/inventory/reports/audit-trail': History,
  '/inventory/settings/categories': ListTree,
  '/finance/accounts': Landmark,
  '/finance/accounts/form': Landmark,
  '/finance/transactions/form': CreditCard,
  '/finance/transactions': Repeat,
  '/finance/reports': BarChart3,
  // bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2/3.
  '/finance/reports/customer-aging': Hourglass,
  '/finance/reports/supplier-aging': Hourglass,
  '/finance/reports/cash-bank-balances': Wallet,
  '/finance/reports/profit-loss-statement': TrendingUp,
  // bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 1.
  '/hr/operations/employees': Users,
  '/hr/operations/leave-requests': Palmtree,
  '/hr/operations/payroll': Wallet,
  '/hr/reports/cost-analysis': PieChart,
  // bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt
  // bölüm 1 - YENİ Kurulum alt-akordiyonu.
  '/hr/setup/departments': Building2,
  '/hr/setup/titles': IdCard,
  '/hr/setup/employment-types': Clock,
  '/hr/setup/leave-types': Palmtree,
  '/finance/checks/form': FileSignature,
  '/finance/checks': Repeat,
  '/accounting/chart-of-accounts': BookOpen,
  '/accounting/journal-entries': NotebookPen,
  '/accounting/fiscal-years': CalendarRange,
  '/accounting/posting-rules': Link2,
  '/accounting/reports/transactions': Repeat,
  '/accounting/reports/trial-balance': Scale,
  '/accounting/reports/balance-sheet': Columns2,
  '/accounting/reports/income-statement': TrendingUp,
  '/accounting/reports/ledger': BookText,
  '/accounting/reports/journal-book': ScrollText,
  // bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN KALDIRILMASI"
  // master prompt bölüm 1 - eski "/settings/finance-parameters"/"/settings/invoicing-parameters"
  // (Sistem Tanımlamaları, MASTER_DATA modülü) YERİNE 6 bağımsız Muhasebe > Kurulum sayfası.
  '/accounting/setup/tax-offices': Landmark,
  '/accounting/setup/currencies': Coins,
  '/accounting/setup/vat-rates': Percent,
  '/accounting/setup/invoice-scenarios': ClipboardList,
  '/accounting/setup/invoice-types': Files,
  '/accounting/setup/payment-types': CreditCard,
  // bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 1 - eski "Sistem Kurulumu" (ve
  // Satış/Satın Alma/Stok/Finans/Muhasebe Kurulumu) yerine TEK, birleşik kayıt.
  '/system/control-panel': SlidersHorizontal,
  '/settings/preset-wizard': Wand2,
  '/settings/numerators': ListTree,
  '/efatura/outbox': Send,
  '/efatura/inbox': Inbox,
  '/edespatch/outbox': Send,
  '/edespatch/inbox': Inbox,
  // bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR EKRANININ
  // EKLENMESİ" (madde 69).
  '/reports/b2b-sales-analysis': BarChart3,
  '/reports/pos-sales-analysis': Receipt,
  // bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
  // prompt bölüm 1.
  '/purchases/reports/supplier-purchase-analysis': BarChart3,
}

const MODULE_ICONS: Record<string, LucideIcon> = {
  SALES: ShoppingBag,
  PURCHASE: PackageSearch,
  INVENTORY: Package,
  FINANCE: Wallet,
  ACCOUNTING: Calculator,
  HR: Briefcase,
  SYSTEM: Settings,
  EFATURA: Send,
}

// Bu Faz 1 iskeletinde gercekten uygulanmis (yonlendirilebilir) ekranlar;
// digerleri menude gorunur ama "yakinda" yer tutucusuna gider (bkz. SS15
// ek gorev 16 - buyuk kapsamli tam ekran seti ayri bir calisma).
// bkz. PROGRESS.md madde 41 - Arac/Rota Tanimlama, Arac Stok Yukleme, Sicak/
// Hizli Satis (POS - van sales) ve Gun Sonu Arac Mutabakati route'lari
// (sayfalari dahil) TAMAMEN kaldirildi (kullaniciyla teyit edildi). Bu ayri
// bir ekrandir - "Hizli Satis (POS)" arac altyapisina bagimli degildir,
// menude kalmaya devam eder (bkz. PROGRESS.md madde 42) - kendisi daha sonra
// "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master
// promptuyla /sales/pos/terminal + /sales/pos/receipts'e GENİŞLETİLDİ (bkz.
// PROGRESS.md madde 91, eski tekil PosPage.tsx KALDIRILDI). Iade Olusturma
// route'lari (sales/returns/form,
// purchases/returns/form) KALDI - Fatura Listesi'ndeki Akilli Islemler
// menusu hala bunlara yonlendiriyor, yalnizca sidebar menu kaydi kaldirildi
// (bkz. MenuService.java).
const IMPLEMENTED_ROUTES = new Set([
  '/sales/customers',
  '/sales/customers/form',
  '/inventory/products',
  '/inventory/products/form',
  '/inventory/warehouses',
  '/inventory/drivers',
  '/inventory/stock-opening',
  '/sales/invoices/form',
  '/sales/invoices',
  '/purchases/suppliers',
  '/purchases/suppliers/form',
  '/purchases/invoices/form',
  '/purchases/invoices',
  '/finance/accounts',
  '/finance/accounts/form',
  '/finance/transactions/form',
  '/finance/checks/form',
  '/finance/checks',
  '/sales/reports/movements',
  '/purchases/reports/movements',
  '/inventory/reports/movements',
  '/inventory/counting/list',
  '/finance/transactions',
  '/accounting/reports/transactions',
  '/inventory/reports/current-status',
  '/inventory/reports/reorder-alerts',
  '/inventory/reports/audit-trail',
  '/finance/reports',
  '/finance/reports/customer-aging',
  '/finance/reports/supplier-aging',
  '/finance/reports/cash-bank-balances',
  '/finance/reports/profit-loss-statement',
  '/hr/operations/employees',
  '/hr/operations/leave-requests',
  '/hr/operations/payroll',
  '/hr/reports/cost-analysis',
  '/hr/setup/departments',
  '/hr/setup/titles',
  '/hr/setup/employment-types',
  '/hr/setup/leave-types',
  '/accounting/reports/trial-balance',
  '/accounting/reports/balance-sheet',
  '/accounting/reports/income-statement',
  '/accounting/reports/ledger',
  '/accounting/reports/journal-book',
  '/accounting/chart-of-accounts',
  '/accounting/journal-entries',
  '/accounting/fiscal-years',
  '/sales/delivery-notes/form',
  '/sales/delivery-notes',
  '/purchases/delivery-notes/form',
  '/purchases/delivery-notes',
  '/sales/returns/form',
  '/purchases/returns/form',
  // bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 1 - eski 6 modül ayar rotası
  // (/sales/settings, /purchases/settings, /inventory/settings, /finance/settings,
  // /accounting/settings, /settings/system) App.tsx'te /system/control-panel'e
  // <Navigate replace> ediyor - ACCOUNTING/SETUP hikayesindeki AYNI ilkeyle
  // IMPLEMENTED_ROUTES'ta ARTIK GEREK YOK.
  '/system/control-panel',
  '/sales/pos/terminal',
  '/sales/pos/receipts',
  '/settings/preset-wizard',
  '/accounting/posting-rules',
  // bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN KALDIRILMASI"
  // master prompt bölüm 1 - eski "/settings/finance-parameters"/"/settings/invoicing-parameters"
  // YERİNE 6 bağımsız Muhasebe > Kurulum sayfası (eski rotalar App.tsx'te <Navigate replace>
  // ile buraya yönlendiriyor, IMPLEMENTED_ROUTES'ta İKİSİNE de artık gerek YOK).
  '/accounting/setup/tax-offices',
  '/accounting/setup/currencies',
  '/accounting/setup/vat-rates',
  '/accounting/setup/invoice-scenarios',
  '/accounting/setup/invoice-types',
  '/accounting/setup/payment-types',
  // bkz. GÖREV bölüm 2-3.
  '/sales/settings/customer-groups',
  '/purchases/settings/supplier-groups',
  '/inventory/settings/categories',
  // bkz. GÖREV bölüm 1 (madde 45).
  '/settings/numerators',
  // bkz. GÖREV bölüm 7 (madde 46).
  '/efatura/outbox',
  '/efatura/inbox',
  '/edespatch/outbox',
  '/edespatch/inbox',
  // bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR EKRANININ
  // EKLENMESİ" (madde 69).
  '/reports/b2b-sales-analysis',
  '/reports/pos-sales-analysis',
  '/purchases/reports/supplier-purchase-analysis',
])

const SIDEBAR_COLLAPSED_KEY = 'sidebar_collapsed'
const SIDEBAR_OPEN_GROUPS_KEY = 'sidebar_open_subgroups'

// bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu bölüm 4.A -
// YENİ, dördüncü bir alt kategori: "KURULUM" - mevcut "SETUP" (etiketi "Tanımlamalar")
// BİLİNÇLİ olarak yeniden ADLANDIRILMADI/BİRLEŞTİRİLMEDİ, çünkü GÖREV'in kendisi "KURULUM"u
// "TANIMLAMALAR"tan AYRI, RAPORLAR'ın ALTINA yerleşen YENİ bir akordiyon olarak tarif
// ediyor - iki kavram (Tanımlamalar=genel parametre/master-data sayfaları, Kurulum=entegrasyon/
// otomasyon kuralları) KASITLI olarak ayrı tutuldu.
type SubCategory = 'OPERATIONS' | 'REPORTS' | 'SETUP' | 'KURULUM'

// bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt bölüm 1 -
// "KURULUM" -> "TANIMLAMALAR" olarak yeniden adlandırıldı, sıralama TANIMLAMALAR -> İŞLEMLER ->
// RAPORLAR standardına geçti (eskiden İşlemler -> Raporlar -> Kurulum idi). Yukarıdaki YENİ
// "KURULUM" alt kategorisi bu eski isimlendirmeyle KARIŞMASIN diye BİLİNÇLİ olarak farklı bir
// anahtar (`KURULUM`, `SETUP` DEĞİL) kullanır.
const SUBCATEGORY_LABELS: Record<SubCategory, string> = {
  OPERATIONS: 'Islemler',
  REPORTS: 'Raporlar',
  SETUP: 'Tanimlamalar',
  KURULUM: 'Kurulum',
}
const SUBCATEGORY_ICONS: Record<SubCategory, LucideIcon> = {
  OPERATIONS: ListChecks,
  REPORTS: BarChart3,
  SETUP: SlidersHorizontal,
  KURULUM: Wrench,
}
// bkz. GÖREV bölüm 4.A "KURULUM akordiyonunu RAPORLAR'ın ALTINA yerleştir" - sıralamanın EN
// SONUNA eklendi. Şu an yalnızca MUHASEBE modülünde (posting-rules rotası) dolu olduğundan
// diğer modüllerde bu akordiyon hiç RENDER EDİLMEZ (bkz. asagida "bySub[sub].length > 0" filtresi).
const SUBCATEGORY_ORDER: SubCategory[] = ['SETUP', 'OPERATIONS', 'REPORTS', 'KURULUM']

// bkz. GÖREV bölüm 1.2 (Modul Ici Hiyerarsik Yapilandirma) - her modul
// Islemler/Raporlar/Kurulum alt kategorilerine ayrilir. Yalnizca birden
// fazla is-alani iceren islemsel moduller (SATIS/SATIN ALMA/STOK/FINANS/
// MUHASEBE) icin uygulanir; SYSTEM zaten homojen (tamami kurulum-turu)
// oldugundan bolme yapay bir bosluk yaratir, duz listelenir (bkz. "MUHASEBE
// KURULUM SEKMELERİ REFACTORING..." master prompt - eski MASTER_DATA modulu
// TAMAMEN kaldirildi, artik burada anilmasina gerek yok).
const MODULES_WITH_SUBCATEGORIES = new Set(['SALES', 'PURCHASE', 'INVENTORY', 'FINANCE', 'ACCOUNTING', 'HR'])

function categorize(route: string): SubCategory {
  // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu bölüm
  // 4.A - "Otomatik Yevmiye Entegrasyon Kuralları" (posting-rules) artık MUHASEBE ->
  // TANIMLAMALAR (SETUP) DEĞİL, YENİ, ayrı MUHASEBE -> KURULUM akordiyonuna gider - bu kontrol
  // aşağıdaki genel `/reports`/SETUP kontrollerinden ÖNCE gelir (posting-rules rotası hiçbiriyle
  // eşleşmiyor zaten, ama açıklık için en üstte).
  if (route.includes('posting-rules')) return 'KURULUM'
  if (route.includes('/reports')) return 'REPORTS'
  // bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING..." master prompt bölüm 1 - yeni Muhasebe
  // Kurulum alt sayfaları "/settings" DEĞİL "/setup" öneki kullanır ("/accounting/setup/..."),
  // bu yüzden "/setup" da (diğerleriyle AYNI otomatik yerleştirme mekanizmasıyla) SETUP'a eklendi.
  if (
    route.includes('/settings') ||
    route.includes('/setup') ||
    route.includes('chart-of-accounts')
  ) {
    return 'SETUP'
  }
  return 'OPERATIONS'
}

export function AppLayout() {
  const [menu, setMenu] = useState<MenuItem[]>([])
  // bkz. kullanıcının "Sidebar (Yan Menü) Mimarisi" spesifikasyonu - "varsayılan olarak
  // sadece ikonların göründüğü, üzerine gelindiğinde VEYA menü ikonuna tıklandığında yana
  // doğru genişleyen (flyout) dinamik bir yapı". Eskiden hiç localStorage kaydı yokken
  // varsayılan AÇIK (genişletilmiş) idi - artık varsayılan DAR RAY (icon-only), kullanıcı
  // daha önce BİLİNÇLİ olarak genişletip sabitlemişse (localStorage'da '0' varsa) o tercih
  // korunur.
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    const stored = localStorage.getItem(SIDEBAR_COLLAPSED_KEY)
    return stored === null ? true : stored === '1'
  })
  // bkz. yukarıdaki yorum - "flyout" davranışının GEÇİCİ (kalıcı olmayan, localStorage'a
  // YAZILMAYAN) yarısı: dar raya (collapsed) fare ile gelindiğinde tam genişlikte İÇERİK
  // (etiketler/alt menüler) gösterilir, fare çekilince geri dar raya döner. `collapsed`
  // (kalıcı, "sabitlenmiş" tercih) ile KARIŞTIRILMASIN - ikisi birlikte `effectiveExpanded`i
  // belirler (bkz. asagida).
  const [hoverExpanded, setHoverExpanded] = useState(false)
  const effectiveExpanded = !collapsed || hoverExpanded
  const [manuallyOpenGroups, setManuallyOpenGroups] = useState<Set<string>>(() => {
    try {
      const raw = localStorage.getItem(SIDEBAR_OPEN_GROUPS_KEY)
      return raw ? new Set(JSON.parse(raw)) : new Set()
    } catch {
      return new Set()
    }
  })
  const location = useLocation()

  useEffect(() => {
    apiClient.get<MenuItem[]>('/api/config/menu').then((res) => setMenu(res.data))
  }, [])

  useEffect(() => {
    localStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? '1' : '0')
  }, [collapsed])

  useEffect(() => {
    localStorage.setItem(SIDEBAR_OPEN_GROUPS_KEY, JSON.stringify([...manuallyOpenGroups]))
  }, [manuallyOpenGroups])

  const toggleGroup = (key: string) => {
    setManuallyOpenGroups((prev) => {
      const next = new Set(prev)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })
  }

  const grouped = menu
    .filter((item) => item.enabled)
    .reduce<Record<string, MenuItem[]>>((acc, item) => {
      ;(acc[item.module] ??= []).push(item)
      return acc
    }, {})

  const menuTitleByRoute = Object.fromEntries(menu.map((item) => [item.route, item.label]))

  return (
    <NotificationProvider>
    <SystemSettingsProvider>
    <AppSelectionProvider>
      <div className="app-shell">
        {/* bkz. yukarıdaki `hoverExpanded` yorumu - bu "ray" (rail-slot) her zaman
         * `collapsed`e göre SABİT genişlik ayırır (68px/248px), böylece flex layout'taki
         * `.main-area` hover sırasında ASLA kaymaz. `<aside>`in kendisi (bkz. `.sidebar-flyout`)
         * fare üzerine geldiğinde bu rayın SINIRLARINI aşıp içeriğin ÜZERİNE (absolute
         * pozisyonla, layout'u etkilemeden) yayılır - klasik "flyout" davranışı. */}
        <div
          className={`sidebar-rail-slot${collapsed ? ' sidebar-rail-slot-collapsed' : ''}`}
          onMouseEnter={() => setHoverExpanded(true)}
          onMouseLeave={() => setHoverExpanded(false)}
        >
        <aside className={`sidebar${!effectiveExpanded ? ' sidebar-collapsed' : ''}${collapsed && hoverExpanded ? ' sidebar-flyout' : ''}`}>
          {/* bkz. GÖREV bölüm 3 - Logo/Isim Davranisi Standardi: dar modda marka
           * ikonu (Boxes) AYNI boyutta kalir, yazi yumusak fade ile kaybolur -
           * harfin cerceveye alinip yapay bir ikona donusturulmesi YOK. */}
          <div className="sidebar-brand">
            <span className="sidebar-brand-mark">
              <Boxes size={20} strokeWidth={2.25} />
            </span>
            <span className={`sidebar-brand-text${!effectiveExpanded ? ' sidebar-brand-text-hidden' : ''}`}>VertiCore</span>
          </div>
          <nav>
            {Object.entries(grouped).map(([module, items]) => {
              const ModuleIcon = MODULE_ICONS[module] ?? FolderCog
              const useSubcategories = MODULES_WITH_SUBCATEGORIES.has(module) && effectiveExpanded

              const renderLink = (item: MenuItem) => {
                const Icon = ROUTE_ICONS[item.route] ?? FolderCog
                return (
                  <NavLink
                    key={item.route}
                    to={IMPLEMENTED_ROUTES.has(item.route) ? item.route : `/soon${item.route}`}
                    className={({ isActive }) => (isActive ? 'active' : undefined)}
                    title={!effectiveExpanded ? item.label : undefined}
                  >
                    <span className="sidebar-link-icon">
                      <Icon size={16} strokeWidth={2} />
                    </span>
                    {effectiveExpanded && <span className="sidebar-link-text">{item.label}</span>}
                  </NavLink>
                )
              }

              return (
                <div className="sidebar-group" key={module}>
                  <div className="sidebar-group-title" title={MODULE_LABELS[module] ?? module}>
                    {!effectiveExpanded ? (
                      <span className="sidebar-group-icon">
                        <ModuleIcon size={13} strokeWidth={2.25} />
                      </span>
                    ) : (
                      MODULE_LABELS[module] ?? module
                    )}
                  </div>
                  {module === 'EFATURA' && effectiveExpanded ? (
                    EFATURA_STATIC_SUBGROUPS.map((subgroup) => {
                      const subItems = items.filter((item) => item.route.startsWith(subgroup.prefix))
                      if (subItems.length === 0) return null
                      const groupKey = `${module}::${subgroup.key}`
                      const hasActiveRoute = subItems.some((item) => location.pathname === item.route || location.pathname === `/soon${item.route}`)
                      const isOpen = manuallyOpenGroups.has(groupKey) || hasActiveRoute
                      const StaticIcon = subgroup.icon
                      return (
                        <div className="sidebar-subgroup" key={groupKey}>
                          <button
                            type="button"
                            className={`sidebar-subgroup-title${isOpen ? ' sidebar-subgroup-title-open' : ''}`}
                            onClick={() => toggleGroup(groupKey)}
                          >
                            <StaticIcon size={13} strokeWidth={2} className="sidebar-subgroup-icon" />
                            <span>{subgroup.label}</span>
                            <ChevronRight size={13} strokeWidth={2} className="sidebar-subgroup-chevron" />
                          </button>
                          {isOpen && <div className="sidebar-subgroup-items">{subItems.map(renderLink)}</div>}
                        </div>
                      )
                    })
                  ) : useSubcategories
                    ? (() => {
                        const bySub: Record<SubCategory, MenuItem[]> = { OPERATIONS: [], REPORTS: [], SETUP: [], KURULUM: [] }
                        for (const item of items) bySub[categorize(item.route)].push(item)
                        return SUBCATEGORY_ORDER.filter((sub) => bySub[sub].length > 0).map((sub) => {
                          const groupKey = `${module}::${sub}`
                          const hasActiveRoute = bySub[sub].some(
                            (item) => location.pathname === item.route || location.pathname === `/soon${item.route}`,
                          )
                          const isOpen = manuallyOpenGroups.has(groupKey) || hasActiveRoute
                          const SubIcon = SUBCATEGORY_ICONS[sub]
                          return (
                            <div className="sidebar-subgroup" key={groupKey}>
                              <button
                                type="button"
                                className={`sidebar-subgroup-title${isOpen ? ' sidebar-subgroup-title-open' : ''}`}
                                onClick={() => toggleGroup(groupKey)}
                              >
                                <SubIcon size={13} strokeWidth={2} className="sidebar-subgroup-icon" />
                                <span>{SUBCATEGORY_LABELS[sub]}</span>
                                <ChevronRight size={13} strokeWidth={2} className="sidebar-subgroup-chevron" />
                              </button>
                              {isOpen && <div className="sidebar-subgroup-items">{bySub[sub].map(renderLink)}</div>}
                            </div>
                          )
                        })
                      })()
                    : items.map(renderLink)}
                </div>
              )
            })}
          </nav>
          {/* bkz. referans görsel ("ChatGPT Image Aug 26 2026") - sidebar'in en
           * altinda ayri, kalici bir "Menüyü Daralt/Genişlet" pill butonu.
           * Daraltma daha once SADECE TopBar'daki hamburger ikonuyla
           * yapilabiliyordu (bkz. onToggleSidebar) - ayni state'i (collapsed/
           * setCollapsed) burada da tetikleyen ikinci bir giris noktasi. İkon/
           * etiket HER ZAMAN `collapsed` (kalici tercih) uzerinden okunur,
           * `hoverExpanded` (gecici flyout) DEGIL - tiklamanin GERCEKTE ne
           * yapacagini (sabitleyerek genislet/daralt) dogru yansitmasi icin. */}
          <button type="button" className="sidebar-collapse-btn" onClick={() => setCollapsed((v) => !v)}>
            {collapsed ? <ChevronRight size={14} strokeWidth={2.25} /> : <ChevronLeft size={14} strokeWidth={2.25} />}
            {effectiveExpanded && <span>{collapsed ? 'Menüyü Sabitle' : 'Menüyü Daralt'}</span>}
          </button>
        </aside>
        </div>
        <div className="main-area">
          <TopBar menuTitleByRoute={menuTitleByRoute} onToggleSidebar={() => setCollapsed((v) => !v)} />
          <main className="content">
            <Outlet />
          </main>
        </div>
      </div>
      <ToastContainer />
    </AppSelectionProvider>
    </SystemSettingsProvider>
    </NotificationProvider>
  )
}
