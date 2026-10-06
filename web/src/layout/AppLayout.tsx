import {
  AlertTriangle,
  Store,
  BarChart3,
  BookLock,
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
  BadgePercent,
  ClipboardList,
  Coins,
  Columns2,
  CreditCard,
  FileInput,
  FileSignature,
  FileText,
  Files,
  Forklift,
  FolderCog,
  Gauge,
  Gavel,
  History,
  Hourglass,
  IdCard,
  KeyRound,
  Landmark,
  LayoutDashboard,
  Link2,
  ListChecks,
  ListOrdered,
  ListPlus,
  ListTree,
  Mail,
  MapPinned,
  MessageSquare,
  NotebookPen,
  FileScan,
  CalendarCheck,
  Package,
  PackageCheck,
  PackageSearch,
  Palmtree,
  Percent,
  PieChart,
  Monitor,
  Receipt,
  Repeat,
  Ruler,
  Scale,
  ScrollText,
  GitBranch,
  FileSpreadsheet,
  Settings,
  ShieldCheck,
  Send,
  ShoppingBag,
  Tag,
  ShoppingCart,
  SlidersHorizontal,
  TrendingUp,
  Truck,
  UserCog,
  Users,
  Wallet,
  Warehouse as WarehouseIcon,
  Wrench,
  type LucideIcon,
  CalendarClock,
  MapPin,
  Banknote,
  Timer,
  ClipboardCheck,
  Tags,
  GitCompareArrows,
  LockKeyhole,
  FileCog,
  ReceiptText,
  HandCoins,
  RefreshCw,
  Factory,
  Undo2,
  Handshake,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'
import { PageGuard } from '../hooks/usePermissions'
import { AppSelectionProvider } from './AppSelectionContext'
import { NotificationProvider } from './NotificationContext'
import { SystemSettingsProvider } from './SystemSettingsContext'
import { TopBar } from './TopBar'
import { ToastContainer } from '../components/ToastContainer'
import { ConfirmHost } from '../components/ConfirmDialog'
import { usePresence } from '../hooks/usePresence'
import { useScreenTracking } from '../hooks/useScreenTracking'
import { AnnouncementBanner } from './AnnouncementBanner'
import { KvkkInfoModal } from './KvkkInfoModal'
import { SupportBanner } from './SupportBanner'

const MODULE_LABELS: Record<string, string> = {
  SALES: 'Satış',
  PURCHASE: 'Satın Alma',
  INVENTORY: 'Stok',
  // bkz. PROGRESS madde 126. Madde 142 - "Fiyat ve Anlaşma Yönetimi" → "Fiyat ve İndirimler".
  PRICING: 'Fiyat ve İndirimler',
  FINANCE: 'Finans',
  ACCOUNTING: 'Muhasebe',
  // bkz. PROGRESS madde 128 - eski, bağımsız "e-Dönüşüm Yönetimi" (EDEFTER) ana modülü
  // KALDIRILDI; "e-Defter Listesi" artık Muhasebe > İşlemler altında (bkz. MenuService.java).
  // bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 1 - Sidebar Navigasyon Hiyerarşisi.
  HR: 'İnsan Kaynakları',
  STOREFRONT: 'E-Ticaret',
  // bkz. "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" bölüm 1 - "İK
  // modülünün hemen altında, SİSTEM modülünün hemen üstünde" AYRI bir ana modül (bkz.
  // MenuService.java'daki module="USERS" bloğu ve o dosyanın yorumu - önceki turda GEÇİCİ
  // olarak SİSTEM'e taşınmıştı, bu talimatla GERİ ayrıştırıldı).
  USERS: 'Kullanıcı Yönetimi',
  // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi), STOK'a KARDEŞ yeni ana modül.
  // Madde 142 - "Depo ve Lojistik Yönetimi" → "Depo Lojistik".
  WMS: 'Depo Lojistik',
  SYSTEM: 'Sistem',
  // bkz. kullanicinin E-Donusum master promptu bolum 1 - eski, bagimsiz "E-Dönüşüm" modulu
  // (E-Fatura Yönetimi/e-İrsaliye - Gelen/Giden 4 sayfa) TAMAMEN KALDIRILDI; tum GİB akisi
  // artik ilgili Fatura/İrsaliye Listesi ekraninin KENDİSİNDE (bkz. git gecmisi).
}

// bkz. PROGRESS.md madde 41 - GÖREV bölüm 2 (Ikon Standartlastirmasi): emoji/
// rengarenk ucuncu-taraf ikonlar kaldirildi, tek bir vektorel ikon
// kutuphanesi (lucide-react) ile monokrom (currentColor) semantik ikonlara
// gecirildi.
const ROUTE_ICONS: Record<string, LucideIcon> = {
  '/sales/returns': Undo2,
  '/purchases/returns': Undo2,
  '/inventory/reports/consignment-stock': Handshake,
  '/sales/customers': Users,
  '/sales/invoices': FileText,
  // bkz. PROGRESS madde 122 bölüm 2 - bu 5 rota `ROUTE_ICONS`'ta yoktu, `FolderCog` (klasör)
  // fallback'ine düşüyordu; anlamlı ikonlarla eşlendi.
  '/sales/offers': FileSignature,
  '/sales/orders': ShoppingCart,
  '/sales/representatives': BadgePercent,
  '/purchases/requisitions': ClipboardList,
  '/purchases/orders': ShoppingCart,
  // bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt
  // bölüm 1 - eski tekil `/sales/pos` (ShoppingCart) bu iki rotayla DEĞİŞTİRİLDİ.
  '/sales/pos/terminal': Monitor,
  '/sales/pos-operations': LayoutDashboard,
  '/sales/delivery-notes': Truck,
  '/sales/settings/customer-groups': UserCog,
  '/purchases/suppliers': PackageSearch,
  '/purchases/invoices': FileText,
  '/purchases/inbound-edocuments': FileScan,
  '/purchases/delivery-notes': Truck,
  '/purchases/settings/supplier-groups': UserCog,
  '/inventory/products': Package,
  '/inventory/warehouses': WarehouseIcon,
  '/inventory/drivers': Truck,
  '/inventory/counting/list': ListOrdered,
  '/inventory/vouchers': FileInput,
  // bkz. UI Standardizasyon turu - sidebar ikonu eksikti, FolderCog fallback'ine düşüyordu.
  '/inventory/consignment-settlement-purchase': PackageCheck,
  '/inventory/consignment-settlement': Send,
  // bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt
  // bölüm 1 - Hareket sayfaları İŞLEMLER'den RAPORLAR'a taşındı (rota "/reports/" öneki
  // aldığı için categorize() otomatik olarak REPORTS'a yerleştirir, ayrı bir özel-durum
  // KODU gerekmedi).
  '/sales/reports/movements': TrendingUp,
  '/purchases/reports/movements': TrendingDown,
  '/inventory/reports/movements': Repeat,
  '/inventory/reports/current-status': Gauge,
  '/inventory/reports/reorder-alerts': AlertTriangle,
  '/inventory/reports/expiring-lots': CalendarClock,
  '/inventory/reports/stock-valuation': Scale,
  '/inventory/reports/traceability': GitBranch,
  '/inventory/settings/categories': ListTree,
  '/inventory/settings/product-types': Boxes,
  // bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama".
  '/inventory/settings/units': Ruler,
  // bkz. PROGRESS madde 126 - Fiyat ve Anlaşma Yönetimi.
  '/pricing/price-lists': ListTree,
  '/pricing/agreements': FileSignature,
  '/pricing/rules': SlidersHorizontal,
  '/pricing/history': History,
  // bkz. PROGRESS madde 143 - Kampanya (additive katman).
  '/pricing/campaigns': Tag,
  '/finance/accounts': Landmark,
  '/finance/accounts/form': Landmark,
  '/finance/transactions/form': CreditCard,
  '/finance/transactions': Repeat,
  '/finance/check-portfolio': Banknote,
  '/finance/reports': BarChart3,
  // bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2/3.
  '/finance/reports/customer-aging': Hourglass,
  '/finance/reports/supplier-aging': Timer,
  '/finance/reports/cash-bank-balances': Wallet,
  '/finance/reports/profit-loss-statement': TrendingUp,
  // bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 1.
  '/hr/operations/employees': Users,
  '/hr/operations/leave-requests': Palmtree,
  '/hr/operations/payroll': Wallet,
  '/hr/operations/attendance': Clock,
  '/hr/operations/severance': Landmark,
  '/hr/operations/garnishments': Gavel,
  '/hr/reports/cost-analysis': PieChart,
  // bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt
  // bölüm 1 - YENİ Kurulum alt-akordiyonu.
  '/hr/setup/departments': Building2,
  '/hr/setup/titles': IdCard,
  '/hr/setup/employment-types': Briefcase,
  '/hr/setup/leave-types': Tags,
  '/hr/setup/leave-type-rules': CalendarCheck,
  '/hr/setup/payroll-parameters': SlidersHorizontal,
  '/hr/setup/payroll-item-definitions': ListPlus,
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.
  '/users': Users,
  '/roles': ShieldCheck,
  '/security-settings': KeyRound,
  '/audit-logs': History,
  '/system/email-settings': Mail,
  '/system/sms-settings': MessageSquare,
  '/system/company-profile': Building2,
  '/system/companies': Building2,
  '/accounting/chart-of-accounts': BookOpen,
  '/accounting/journal-entries': NotebookPen,
  // bkz. PROGRESS madde 128 - e-Defter Listesi (eski EDEFTER modül ikonu korunur).
  '/accounting/operations/e-defter': BookLock,
  '/accounting/operations/fx-revaluation': RefreshCw,
  '/accounting/operations/fixed-assets': Factory,
  '/accounting/operations/period-end-close': LockKeyhole,
  '/accounting/operations/note-rediscount': HandCoins,
  '/finance/meal-tickets': CreditCard,
  '/finance/meal-tickets/reconciliation': ClipboardCheck,
  '/accounting/fiscal-years': CalendarRange,
  '/accounting/reports/transactions': Repeat,
  '/accounting/reports/trial-balance': Scale,
  '/accounting/reports/sub-ledger-reconciliation': GitCompareArrows,
  '/accounting/reports/tax-declarations': FileSpreadsheet,
  '/accounting/operations/professional-receipts': ReceiptText,
  '/settings/payment-terms': CalendarRange,
  '/settings/exchange-rates': Coins,
  '/inventory/warehouse-locations': MapPin,
  '/settings/document-templates': FileText,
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
  // bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi".
  '/accounting/setup/special-taxes': BadgePercent,
  '/accounting/setup/tax-reference': FileSpreadsheet,
  '/accounting/setup/legal-rates': Scale,
  // bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu).
  '/accounting/setup/account-mappings': Link2,
  // bkz. "Hesap Eşleştirme Kuralları" Faz 3 (Bölüm C) - domain-bazlı bağlantı sayfaları.
  '/accounting/setup/tax-account-mappings': Receipt,
  '/accounting/setup/cash-bank-account-mappings': Banknote,
  // bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı".
  '/accounting/setup/product-account-mappings': Boxes,
  '/accounting/setup/account-roles': ListChecks,
  '/accounting/setup/edefter-rules': FileCog,
  // bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" (İK > Kurulum'dan taşındı).
  '/accounting/setup/payroll-account-mappings': Users,
  // bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 1 - eski "Sistem Kurulumu" (ve
  // Satış/Satın Alma/Stok/Finans/Muhasebe Kurulumu) yerine TEK, birleşik kayıt.
  '/system/control-panel': SlidersHorizontal,
  '/system/integrations': Link2,
  '/settings/numerators': ListTree,
  '/settings/workflows': GitBranch,
  // bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR EKRANININ
  // EKLENMESİ" (madde 69).
  '/reports/b2b-sales-analysis': BarChart3,
  // bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
  // prompt bölüm 1.
  '/purchases/reports/supplier-purchase-analysis': BarChart3,
  // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi). Depo Listesi/Depo Lokasyon
  // Listesi/Şoför ve Araç Listesi/Stok Sayım zaten yukarıda (STOK modülüyle PAYLAŞILAN) ikonlara
  // sahip - burada TEKRAR TANIMLANMAZ.
  '/wms/inbound': PackageCheck,
  '/wms/outbound': Send,
  '/wms/putaway': MapPinned,
  '/wms/reports/capacity': Gauge,
  '/wms/reports/location-inventory': ListTree,
}

const MODULE_ICONS: Record<string, LucideIcon> = {
  SALES: ShoppingBag,
  PURCHASE: PackageSearch,
  INVENTORY: Package,
  // bkz. PROGRESS madde 126 - "Fiyat ve Anlaşma Yönetimi" (Pricing & Contract Engine).
  PRICING: BadgePercent,
  FINANCE: Wallet,
  ACCOUNTING: Calculator,
  HR: Briefcase,
  USERS: UserCog,
  // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi).
  WMS: Forklift,
  STOREFRONT: Store,
  SYSTEM: Settings,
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
  '/storefront/storefronts',
  '/storefront/products',
  '/storefront/content',
  '/storefront/requests',
  '/finance/transfer-matching',
  '/finance/cheque-review',
  '/storefront/applications',
  '/storefront/accounts',
  '/sales/customers',
  '/sales/customers/form',
  '/inventory/products',
  '/inventory/products/form',
  '/inventory/warehouses',
  '/inventory/drivers',
  // bkz. UI/UX yeniden tasarım paketi madde 1 - canlı bulgu: ConsignmentSettlementPage.tsx
  // (madde 194'ten beri) `direction` prop'uyla her iki rotayı da gerçekten karşılıyordu, ama bu
  // iki route hiç burada olmadığından sidebar linki sessizce "/soon/..." placeholder'ına
  // düşüyordu - kullanıcı sayfayı hiç göremiyordu.
  '/inventory/consignment-settlement',
  '/inventory/consignment-settlement-purchase',
  '/inventory/reports/consignment-stock',
  '/sales/invoices/form',
  '/sales/invoices',
  '/purchases/suppliers',
  '/purchases/suppliers/form',
  '/purchases/invoices/form',
  '/purchases/invoices',
  '/purchases/inbound-edocuments',
  '/finance/accounts',
  '/finance/accounts/form',
  '/finance/transactions/form',
  '/sales/reports/movements',
  '/purchases/reports/movements',
  '/inventory/reports/movements',
  '/inventory/counting/list',
  '/finance/transactions',
  '/finance/check-portfolio',
  '/accounting/reports/transactions',
  '/inventory/reports/current-status',
  '/inventory/reports/reorder-alerts',
  '/inventory/reports/expiring-lots',
  '/inventory/reports/stock-valuation',
  '/finance/reports',
  '/finance/reports/customer-aging',
  '/finance/reports/supplier-aging',
  '/finance/reports/cash-bank-balances',
  '/finance/reports/profit-loss-statement',
  '/hr/operations/employees',
  '/hr/operations/leave-requests',
  '/hr/operations/payroll',
  '/hr/operations/attendance',
  '/hr/operations/severance',
  '/hr/operations/garnishments',
  '/hr/reports/cost-analysis',
  '/hr/setup/departments',
  '/hr/setup/titles',
  '/hr/setup/employment-types',
  '/hr/setup/leave-types',
  '/hr/setup/leave-type-rules',
  '/hr/setup/payroll-parameters',
  '/hr/setup/payroll-item-definitions',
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
  // bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) + madde 117 (Plasiyer).
  '/sales/offers',
  '/sales/orders',
  '/purchases/requisitions',
  '/purchases/requisitions/new',
  '/purchases/orders',
  '/sales/representatives',
  // İade listeleri gerçek sayfa (ReturnListPage); sidebar "Yakında" placeholder'ına düşmesin
  '/sales/returns',
  '/purchases/returns',
  '/sales/returns/form',
  '/purchases/returns/form',
  // bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 1 - eski 6 modül ayar rotası
  // (/sales/settings, /purchases/settings, /inventory/settings, /finance/settings,
  // /accounting/settings, /settings/system) App.tsx'te /system/control-panel'e
  // <Navigate replace> ediyor - ACCOUNTING/SETUP hikayesindeki AYNI ilkeyle
  // IMPLEMENTED_ROUTES'ta ARTIK GEREK YOK.
  '/system/control-panel',
  '/sales/pos/terminal',
  '/sales/pos-operations',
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
  // bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi".
  '/accounting/setup/special-taxes',
  '/accounting/setup/tax-reference',
  '/accounting/setup/legal-rates',
  // bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu).
  '/accounting/setup/account-mappings',
  // bkz. "Hesap Eşleştirme Kuralları" Faz 3 (Bölüm C) - domain-bazlı bağlantı sayfaları.
  '/accounting/setup/tax-account-mappings',
  '/accounting/setup/cash-bank-account-mappings',
  // bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Ürün/Ürün Kategorisi × 600/621/153).
  '/accounting/setup/account-roles',
  '/accounting/setup/edefter-rules',
  '/accounting/setup/product-account-mappings',
  // bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" (İK > Kurulum'dan taşındı).
  '/accounting/setup/payroll-account-mappings',
  // bkz. GÖREV bölüm 2-3.
  '/sales/settings/customer-groups',
  '/purchases/settings/supplier-groups',
  '/inventory/settings/categories',
  // bkz. PROGRESS madde 123 bölüm 3.
  '/inventory/settings/product-types',
  '/inventory/settings/units',
  // bkz. PROGRESS madde 126 - Fiyat ve Anlaşma Yönetimi (FAZ 4/6).
  '/pricing/price-lists',
  '/pricing/agreements',
  '/pricing/history',
  '/pricing/campaigns',
  // bkz. PROGRESS madde 128 - e-Defter Listesi (Muhasebe > İşlemler).
  '/accounting/operations/e-defter',
  '/accounting/operations/fx-revaluation',
  '/accounting/operations/fixed-assets',
  '/accounting/operations/period-end-close',
  '/accounting/operations/note-rediscount',
  '/accounting/reports/sub-ledger-reconciliation',
  '/accounting/reports/tax-declarations',
  '/accounting/operations/professional-receipts',
  '/settings/payment-terms',
  '/settings/exchange-rates',
  '/inventory/vouchers',
  '/inventory/warehouse-locations',
  '/settings/document-templates',
  '/finance/meal-tickets',
  '/finance/meal-tickets/reconciliation',
  '/inventory/reports/traceability',
  // bkz. GÖREV bölüm 1 (madde 45).
  '/settings/numerators',
  // bkz. kullanıcının "bu ekranı tasarlanmadığı için göremiyorum" bildirimi (madde 160 devam) -
  // WorkflowSettingsPage.tsx AYRICA ZATEN TAM ÇALIŞIR HALDE VARDI (backend + FE), yalnızca bu
  // listede eksikti (kod tabanında yeni bir "yakında" hatası, kasıtlı stub DEĞİL).
  '/settings/workflows',
  // bkz. kullanicinin E-Donusum master promptu bolum 2.
  '/system/integrations',
  // bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR EKRANININ
  // EKLENMESİ" (madde 69).
  '/reports/b2b-sales-analysis',
  '/purchases/reports/supplier-purchase-analysis',
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.
  '/users',
  '/roles',
  '/security-settings',
  '/audit-logs',
  '/system/email-settings',
  '/system/sms-settings',
  // bkz. madde 159/160 (kullanıcı direktifi) - Çoklu Şirket FAZ 1-2.
  '/system/company-profile',
  '/system/companies',
  // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi) FAZ 2/3/5'te eklenen sayfalar.
  '/wms/inbound',
  '/wms/outbound',
  '/wms/putaway',
  '/wms/reports/capacity',
  '/wms/reports/location-inventory',
])

/** Şirket Profili modüllerden bağımsız, sidebar'ın en altında tek bağlantı olarak durur. */
const PROFILE_ROUTE = '/system/company-profile'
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
  OPERATIONS: 'İşlemler',
  REPORTS: 'Raporlar',
  SETUP: 'Tanımlamalar',
  KURULUM: 'Kurulum',
}
const SUBCATEGORY_ICONS: Record<SubCategory, LucideIcon> = {
  OPERATIONS: ListChecks,
  REPORTS: BarChart3,
  SETUP: SlidersHorizontal,
  KURULUM: Wrench,
}
// bkz. GÖREV bölüm 4.A "KURULUM akordiyonunu RAPORLAR'ın ALTINA yerleştir" - sıralamanın EN
// SONUNA eklendi. Şu an yalnızca MUHASEBE modülünde (Hesap Bağlantısı rotaları) dolu olduğundan
// diğer modüllerde bu akordiyon hiç RENDER EDİLMEZ (bkz. asagida "bySub[sub].length > 0" filtresi).
const SUBCATEGORY_ORDER: SubCategory[] = ['SETUP', 'OPERATIONS', 'REPORTS', 'KURULUM']

// bkz. GÖREV bölüm 1.2 (Modul Ici Hiyerarsik Yapilandirma) - her modul
// Islemler/Raporlar/Kurulum alt kategorilerine ayrilir. Yalnizca birden
// fazla is-alani iceren islemsel moduller (SATIS/SATIN ALMA/STOK/FINANS/
// MUHASEBE) icin uygulanir; SYSTEM zaten homojen (tamami kurulum-turu)
// oldugundan bolme yapay bir bosluk yaratir, duz listelenir (bkz. "MUHASEBE
// KURULUM SEKMELERİ REFACTORING..." master prompt - eski MASTER_DATA modulu
// TAMAMEN kaldirildi, artik burada anilmasina gerek yok).
// bkz. PROGRESS madde 141 - WMS (TANIMLAMALAR: Depo Listesi/Depo Lokasyon Listesi/Şoför ve Araç
// Listesi; İŞLEMLER: Mal Kabul/Sevkiyat/Lokasyon Yerleştirme/Stok Sayım; RAPORLAR: Depo Doluluk/
// Lokasyon Stok) diğer işlemsel modüllerle AYNI 3 alt-kategoriye bölünür.
// bkz. UI/UX Yeniden Tasarım Paketi madde 9 - PRICING eklendi (Tanımlamalar/Raporlar akordiyonu;
// İşlemler'e hiçbir rota atanmadığından o grup otomatik gizlenir, bkz. SUBCATEGORY_ORDER filtresi).
const MODULES_WITH_SUBCATEGORIES = new Set(['SALES', 'PURCHASE', 'INVENTORY', 'FINANCE', 'ACCOUNTING', 'HR', 'USERS', 'WMS', 'PRICING'])

// bkz. PROGRESS madde 141 - `module` parametresi EKLENDİ (varsayılan undefined, TÜM mevcut çağrı
// davranışını AYNEN korur). Yalnızca WMS modülü için, STOK modülünde zaten OPERATIONS'a düşen
// PAYLAŞILAN rotaları (`/inventory/warehouses`, `/inventory/drivers`) WMS'in kendi akordiyonunda
// TANIMLAMALAR'a yerleştirmek için kullanılır - STOK modülündeki mevcut gruplamayı DEĞİŞTİRMEZ
// (bu satırlar yalnızca module==='WMS' iken devreye girer).
function categorize(route: string, module?: string): SubCategory {
  if (module === 'WMS') {
    if (route === '/inventory/warehouses' || route === '/inventory/warehouse-locations' || route === '/inventory/drivers') {
      return 'SETUP'
    }
  }
  // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu bölüm
  // 4.A + PROGRESS madde 241 FAZ 5 - Hesap Bağlantısı sayfaları MUHASEBE -> TANIMLAMALAR (SETUP)
  // DEĞİL, ayrı MUHASEBE -> KURULUM akordiyonuna gider (eski "Yevmiye Otomasyonu"/posting-rules
  // sayfası madde 241 ile SİLİNDİ - dinamik motor artık Hesap Bağlantısı ekranlarının kendisini
  // kullanıyor, ayrı bir kural tanımlama ekranına gerek kalmadı).
  // "Muhasebe Hesap Tanımları" (account-roles) diğer Hesap Bağlantısı sayfalarıyla (account-mappings)
  // AYNI akordiyona (KURULUM) gider - rota adı "-mappings" değil "-roles" olduğundan yukarıdaki
  // desene uymuyordu, ayrı bir özel-durum gerekti.
  if (route.includes('account-mappings') || route.includes('account-roles') || route.includes('edefter-rules')) return 'KURULUM'
  // bkz. "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" bölüm 1 - Kullanıcı
  // Yönetimi modülünün TANIMLAMALAR/RAPORLAR akordiyonlarına giren 2 sayfasının rotaları genel
  // "/settings"/"/reports" desenine UYMUYOR ("/security-settings", "/audit-logs") - bu yüzden
  // (account-mappings ile AYNI ilkeyle) açık özel-durum kontrolleri gerekti. Kullanıcı Listesi
  // (/users) ve Rol ve İzin Yönetimi (/roles) ise zaten varsayılan İŞLEMLER (OPERATIONS)'a düşer.
  if (route === '/security-settings') return 'SETUP'
  if (route === '/audit-logs') return 'REPORTS'
  // bkz. PROGRESS madde 117 - Plasiyer Listesi master-data'dır (SATIŞ > TANIMLAMALAR);
  // rotası "/sales/representatives" genel "/settings" desenine uymadığından açık özel-durum.
  if (route === '/sales/representatives') return 'SETUP'
  // bkz. PROGRESS madde 138 - "Depo Lokasyon Listesi" bir tanım sayfasıdır (STOK > TANIMLAMALAR);
  // rotası "/inventory/warehouse-locations" genel "/settings" desenine uymadığından açık özel-durum.
  if (route === '/inventory/warehouse-locations') return 'SETUP'
  // bkz. PROGRESS madde 139 - "Mali Yıl" İŞLEMLER'den TANIMLAMALAR'a taşındı; rotası
  // "/accounting/fiscal-years" genel "/settings"/"/setup" desenine uymadığından açık özel-durum
  // (rota bilinçli olarak DEĞİŞTİRİLMEDİ - mevcut linkler/yer imleri bozulmasın).
  if (route === '/accounting/fiscal-years') return 'SETUP'
  // bkz. UI/UX Yeniden Tasarım Paketi madde 9 - Fiyat ve İndirimler modülü Tanımlamalar/Raporlar
  // akordiyonu; rotalar "/settings"/"/reports" desenine uymadığından açık özel-durum gerekti.
  if (route === '/pricing/price-lists' || route === '/pricing/agreements' || route === '/pricing/campaigns') return 'SETUP'
  if (route === '/pricing/history') return 'REPORTS'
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

/** İçerik alanının EKRAN-seviyesi yetki sarmalayıcısı (menü ve API ile aynı izin - bkz. PageGuard). */
function ModuleGuardedOutlet() {
  return (
    <PageGuard>
      <Outlet />
    </PageGuard>
  )
}

export function AppLayout() {
  usePresence(true)
  useScreenTracking(true)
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
    .filter((item) => item.enabled && item.route !== PROFILE_ROUTE)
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
                  {useSubcategories
                    ? (() => {
                        const bySub: Record<SubCategory, MenuItem[]> = { OPERATIONS: [], REPORTS: [], SETUP: [], KURULUM: [] }
                        for (const item of items) bySub[categorize(item.route, module)].push(item)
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
            {menu.some((i) => i.enabled && i.route === PROFILE_ROUTE) && (
              <div className="sidebar-group">
                <NavLink to={PROFILE_ROUTE} className={({ isActive }) => (isActive ? 'active' : undefined)} title={!effectiveExpanded ? 'Şirket Profili' : undefined}>
                  <span className="sidebar-link-icon"><Building2 size={16} strokeWidth={2} /></span>
                  {effectiveExpanded && <span className="sidebar-link-text">Şirket Profili</span>}
                </NavLink>
              </div>
            )}
          </nav>
          {/* bkz. referans görsel ("ChatGPT Image Aug 26 2026") - sidebar'in en
           * altinda ayri, kalici bir "Menüyü Daralt/Genişlet" pill butonu.
           * Daraltma daha once SADECE TopBar'daki hamburger ikonuyla
           * yapilabiliyordu (bkz. onToggleSidebar) - ayni state'i (collapsed/
           * setCollapsed) burada da tetikleyen ikinci bir giris noktasi. İkon/
           * etiket HER ZAMAN `collapsed` (kalici tercih) uzerinden okunur,
           * `hoverExpanded` (gecici flyout) DEGIL - tiklamanin GERCEKTE ne
           * yapacagini (sabitleyerek genislet/daralt) dogru yansitmasi icin. */}
          <KvkkInfoModal showLabel={effectiveExpanded} />
          <button type="button" className="sidebar-collapse-btn" onClick={() => setCollapsed((v) => !v)}>
            {collapsed ? <ChevronRight size={14} strokeWidth={2.25} /> : <ChevronLeft size={14} strokeWidth={2.25} />}
            {effectiveExpanded && <span>{collapsed ? 'Menüyü Sabitle' : 'Menüyü Daralt'}</span>}
          </button>
        </aside>
        </div>
        <div className="main-area">
          <SupportBanner />
          <AnnouncementBanner />
          <TopBar menuTitleByRoute={menuTitleByRoute} onToggleSidebar={() => setCollapsed((v) => !v)} />
          <main className="content">
            <ModuleGuardedOutlet />
          </main>
        </div>
      </div>
      <ToastContainer />
      <ConfirmHost />
    </AppSelectionProvider>
    </SystemSettingsProvider>
    </NotificationProvider>
  )
}
