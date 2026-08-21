import { useEffect, useState } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'
import { useAuth } from '../auth/AuthContext'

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

// bkz. PROGRESS.md madde 40 - dar (icon-only) sidebar modunda her menu
// kaleminin bir simgesi olmasi gerekir; ayri bir ikon kutuphanesi
// eklemek yerine (bundle agirligi/yeni bagimlilik) mevcut unicode/emoji
// ikon yaklasimi (bkz. DataTable.tsx pin/carh ikonlari) surdurulur.
const ROUTE_ICONS: Record<string, string> = {
  '/sales/customers': '\u{1F465}',
  '/sales/invoices': '\u{1F9FE}',
  '/sales/pos': '\u{1F6D2}',
  '/sales/transactions': '\u{1F501}',
  '/sales/reports': '\u{1F4CA}',
  '/sales/delivery-notes': '\u{1F4E6}',
  '/sales/vehicles/form': '\u{1F69A}',
  '/sales/vehicle-loading/form': '\u{1F4E5}',
  '/sales/van-sales': '\u{1F525}',
  '/sales/vehicle-reconciliation': '\u{1F9EE}',
  '/sales/returns/form': '\u{21A9}\u{FE0F}',
  '/sales/settings': '\u{2699}\u{FE0F}',
  '/purchases/suppliers': '\u{1F3ED}',
  '/purchases/invoices': '\u{1F9FE}',
  '/purchases/transactions': '\u{1F501}',
  '/purchases/reports': '\u{1F4CA}',
  '/purchases/delivery-notes': '\u{1F4E6}',
  '/purchases/returns/form': '\u{21A9}\u{FE0F}',
  '/purchases/settings': '\u{2699}\u{FE0F}',
  '/inventory/products': '\u{1F4E6}',
  '/inventory/warehouses': '\u{1F3E2}',
  '/inventory/stock-opening': '\u{1F4C4}',
  '/inventory/transactions': '\u{1F501}',
  '/inventory/reports': '\u{1F4CA}',
  '/inventory/settings': '\u{2699}\u{FE0F}',
  '/finance/accounts/form': '\u{1F3E6}',
  '/finance/transactions/form': '\u{1F4B3}',
  '/finance/transactions': '\u{1F501}',
  '/finance/reports': '\u{1F4CA}',
  '/finance/checks/form': '\u{1F4DD}',
  '/finance/checks': '\u{1F501}',
  '/finance/settings': '\u{2699}\u{FE0F}',
  '/accounting/chart-of-accounts': '\u{1F4DA}',
  '/accounting/journal-entries/form': '\u{1F4DD}',
  '/accounting/posting-rules': '\u{1F517}',
  '/accounting/transactions': '\u{1F501}',
  '/accounting/reports': '\u{1F4CA}',
  '/accounting/settings': '\u{2699}\u{FE0F}',
  '/settings/system': '\u{1F6E0}\u{FE0F}',
  '/settings/preset-wizard': '\u{1F9D9}',
  '/settings/crm-parameters': '\u{1F464}',
  '/settings/finance-parameters': '\u{1F4B0}',
  '/settings/invoicing-parameters': '\u{1F9FE}',
}

const MODULE_ICONS: Record<string, string> = {
  SALES: '\u{1F6CD}\u{FE0F}',
  PURCHASE: '\u{1F4E5}',
  INVENTORY: '\u{1F4E6}',
  FINANCE: '\u{1F4B0}',
  ACCOUNTING: '\u{1F4CA}',
  SYSTEM: '\u{2699}\u{FE0F}',
  MASTER_DATA: '\u{1F5C2}\u{FE0F}',
}

// Bu Faz 1 iskeletinde gercekten uygulanmis (yonlendirilebilir) ekranlar;
// digerleri menude gorunur ama "yakinda" yer tutucusuna gider (bkz. SS15
// ek gorev 16 - buyuk kapsamli tam ekran seti ayri bir calisma).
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
  '/sales/vehicles/form',
  '/sales/vehicle-loading/form',
  '/sales/van-sales',
  '/sales/vehicle-reconciliation',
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
  const { username, role, logout } = useAuth()
  const navigate = useNavigate()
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

  const onLogout = () => {
    logout()
    navigate('/login')
  }

  return (
    <div className="app-shell">
      <aside className={`sidebar${collapsed ? ' sidebar-collapsed' : ''}`}>
        <div className="sidebar-brand">
          <span className="sidebar-brand-text">{collapsed ? 'S' : 'SERP'}</span>
          <button
            type="button"
            className="sidebar-collapse-btn"
            title={collapsed ? 'Genislet' : 'Daralt'}
            onClick={() => setCollapsed((v) => !v)}
          >
            {collapsed ? '\u{00BB}' : '\u{00AB}'}
          </button>
        </div>
        <nav>
          {Object.entries(grouped).map(([module, items]) => (
            <div className="sidebar-group" key={module}>
              <div className="sidebar-group-title" title={MODULE_LABELS[module] ?? module}>
                {collapsed ? <span className="sidebar-group-icon">{MODULE_ICONS[module] ?? '\u{2022}'}</span> : (MODULE_LABELS[module] ?? module)}
              </div>
              {items.map((item) => (
                <NavLink
                  key={item.route}
                  to={IMPLEMENTED_ROUTES.has(item.route) ? item.route : `/soon${item.route}`}
                  className={({ isActive }) => (isActive ? 'active' : undefined)}
                  title={collapsed ? item.label : undefined}
                >
                  <span className="sidebar-link-icon">{ROUTE_ICONS[item.route] ?? '\u{2022}'}</span>
                  {!collapsed && <span className="sidebar-link-text">{item.label}</span>}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
      </aside>
      <div className="main-area">
        <header className="topbar">
          <span>
            {username} ({role})
          </span>
          <button onClick={onLogout}>Cikis</button>
        </header>
        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
