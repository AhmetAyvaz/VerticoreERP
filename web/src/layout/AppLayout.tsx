import {
  BarChart3,
  Banknote,
  BookOpen,
  Boxes,
  Calculator,
  CreditCard,
  FileInput,
  FileSignature,
  FileText,
  FolderCog,
  Landmark,
  Link2,
  NotebookPen,
  Package,
  PackageSearch,
  Repeat,
  Settings,
  ShoppingBag,
  ShoppingCart,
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
import { NavLink, Outlet } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'
import { AppSelectionProvider } from './AppSelectionContext'
import { TopBar } from './TopBar'

const MODULE_LABELS: Record<string, string> = {
  SALES: 'Satis',
  PURCHASE: 'Satin Alma',
  INVENTORY: 'Stok',
  FINANCE: 'Finans',
  ACCOUNTING: 'Muhasebe',
  SYSTEM: 'Sistem',
  // bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari" (Master Data) modulu.
  MASTER_DATA: 'Sistem Tanimlamalari',
}

// bkz. PROGRESS.md madde 41 - GÖREV bölüm 2 (Ikon Standartlastirmasi): emoji/
// rengarenk ucuncu-taraf ikonlar kaldirildi, tek bir vektorel ikon
// kutuphanesi (lucide-react) ile monokrom (currentColor) semantik ikonlara
// gecirildi.
const ROUTE_ICONS: Record<string, LucideIcon> = {
  '/sales/customers': Users,
  '/sales/invoices': FileText,
  '/sales/pos': ShoppingCart,
  '/sales/transactions': Repeat,
  '/sales/reports': BarChart3,
  '/sales/delivery-notes': Truck,
  '/sales/settings': Settings,
  '/purchases/suppliers': PackageSearch,
  '/purchases/invoices': FileText,
  '/purchases/transactions': Repeat,
  '/purchases/reports': BarChart3,
  '/purchases/delivery-notes': Truck,
  '/purchases/settings': Settings,
  '/inventory/products': Package,
  '/inventory/warehouses': WarehouseIcon,
  '/inventory/stock-opening': FileInput,
  '/inventory/transactions': Repeat,
  '/inventory/reports': BarChart3,
  '/inventory/settings': Settings,
  '/finance/accounts/form': Landmark,
  '/finance/transactions/form': CreditCard,
  '/finance/transactions': Repeat,
  '/finance/reports': BarChart3,
  '/finance/checks/form': FileSignature,
  '/finance/checks': Repeat,
  '/finance/settings': Settings,
  '/accounting/chart-of-accounts': BookOpen,
  '/accounting/journal-entries/form': NotebookPen,
  '/accounting/posting-rules': Link2,
  '/accounting/transactions': Repeat,
  '/accounting/reports': BarChart3,
  '/accounting/settings': Settings,
  '/settings/system': Wrench,
  '/settings/preset-wizard': Wand2,
  '/settings/crm-parameters': UserCog,
  '/settings/finance-parameters': Banknote,
  '/settings/invoicing-parameters': FileText,
}

const MODULE_ICONS: Record<string, LucideIcon> = {
  SALES: ShoppingBag,
  PURCHASE: PackageSearch,
  INVENTORY: Package,
  FINANCE: Wallet,
  ACCOUNTING: Calculator,
  SYSTEM: Settings,
  MASTER_DATA: FolderCog,
}

// Bu Faz 1 iskeletinde gercekten uygulanmis (yonlendirilebilir) ekranlar;
// digerleri menude gorunur ama "yakinda" yer tutucusuna gider (bkz. SS15
// ek gorev 16 - buyuk kapsamli tam ekran seti ayri bir calisma).
// bkz. PROGRESS.md madde 41 - Arac/Rota Tanimlama, Arac Stok Yukleme, Sicak/
// Hizli Satis (POS) ve Gun Sonu Arac Mutabakati route'lari (sayfalari dahil)
// TAMAMEN kaldirildi (kullaniciyla teyit edildi). Iade Olusturma route'lari
// (sales/returns/form, purchases/returns/form) KALDI - Fatura Listesi'ndeki
// Akilli Islemler menusu hala bunlara yonlendiriyor, yalnizca sidebar
// menu kaydi kaldirildi (bkz. MenuService.java).
const IMPLEMENTED_ROUTES = new Set([
  '/sales/customers',
  '/sales/customers/form',
  '/inventory/products',
  '/inventory/products/form',
  '/inventory/warehouses',
  '/inventory/stock-opening',
  '/sales/invoices/form',
  '/sales/invoices',
  '/purchases/suppliers',
  '/purchases/suppliers/form',
  '/purchases/invoices/form',
  '/purchases/invoices',
  '/finance/accounts/form',
  '/finance/transactions/form',
  '/finance/checks/form',
  '/finance/checks',
  '/sales/transactions',
  '/purchases/transactions',
  '/inventory/transactions',
  '/finance/transactions',
  '/accounting/transactions',
  '/sales/reports',
  '/purchases/reports',
  '/inventory/reports',
  '/finance/reports',
  '/accounting/reports',
  '/accounting/chart-of-accounts',
  '/accounting/journal-entries/form',
  '/sales/delivery-notes/form',
  '/sales/delivery-notes',
  '/purchases/delivery-notes/form',
  '/purchases/delivery-notes',
  '/sales/returns/form',
  '/purchases/returns/form',
  '/sales/settings',
  '/purchases/settings',
  '/inventory/settings',
  '/finance/settings',
  '/accounting/settings',
  '/settings/system',
  '/sales/pos',
  '/settings/preset-wizard',
  '/accounting/posting-rules',
  '/settings/crm-parameters',
  '/settings/finance-parameters',
  '/settings/invoicing-parameters',
])

const SIDEBAR_COLLAPSED_KEY = 'sidebar_collapsed'

export function AppLayout() {
  const [menu, setMenu] = useState<MenuItem[]>([])
  const [collapsed, setCollapsed] = useState<boolean>(() => localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1')

  useEffect(() => {
    apiClient.get<MenuItem[]>('/api/config/menu').then((res) => setMenu(res.data))
  }, [])

  useEffect(() => {
    localStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? '1' : '0')
  }, [collapsed])

  const grouped = menu
    .filter((item) => item.enabled)
    .reduce<Record<string, MenuItem[]>>((acc, item) => {
      ;(acc[item.module] ??= []).push(item)
      return acc
    }, {})

  const menuTitleByRoute = Object.fromEntries(menu.map((item) => [item.route, item.label]))

  return (
    <AppSelectionProvider>
      <div className="app-shell">
        <aside className={`sidebar${collapsed ? ' sidebar-collapsed' : ''}`}>
          {/* bkz. GÖREV bölüm 3 - Logo/Isim Davranisi Standardi: dar modda marka
           * ikonu (Boxes) AYNI boyutta kalir, yazi yumusak fade ile kaybolur -
           * harfin cerceveye alinip yapay bir ikona donusturulmesi YOK. */}
          <div className="sidebar-brand">
            <span className="sidebar-brand-mark">
              <Boxes size={20} strokeWidth={2.25} />
            </span>
            <span className={`sidebar-brand-text${collapsed ? ' sidebar-brand-text-hidden' : ''}`}>SERP</span>
          </div>
          <nav>
            {Object.entries(grouped).map(([module, items]) => {
              const ModuleIcon = MODULE_ICONS[module] ?? FolderCog
              return (
                <div className="sidebar-group" key={module}>
                  <div className="sidebar-group-title" title={MODULE_LABELS[module] ?? module}>
                    {collapsed ? (
                      <span className="sidebar-group-icon">
                        <ModuleIcon size={13} strokeWidth={2.25} />
                      </span>
                    ) : (
                      MODULE_LABELS[module] ?? module
                    )}
                  </div>
                  {items.map((item) => {
                    const Icon = ROUTE_ICONS[item.route] ?? FolderCog
                    return (
                      <NavLink
                        key={item.route}
                        to={IMPLEMENTED_ROUTES.has(item.route) ? item.route : `/soon${item.route}`}
                        className={({ isActive }) => (isActive ? 'active' : undefined)}
                        title={collapsed ? item.label : undefined}
                      >
                        <span className="sidebar-link-icon">
                          <Icon size={16} strokeWidth={2} />
                        </span>
                        {!collapsed && <span className="sidebar-link-text">{item.label}</span>}
                      </NavLink>
                    )
                  })}
                </div>
              )
            })}
          </nav>
        </aside>
        <div className="main-area">
          <TopBar menuTitleByRoute={menuTitleByRoute} onToggleSidebar={() => setCollapsed((v) => !v)} />
          <main className="content">
            <Outlet />
          </main>
        </div>
      </div>
    </AppSelectionProvider>
  )
}
