import { useEffect, useState } from 'react'
import { Link, Outlet, useNavigate } from 'react-router-dom'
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

// Bu Faz 1 iskeletinde gercekten uygulanmis (yonlendirilebilir) ekranlar;
// digerleri menude gorunur ama "yakinda" yer tutucusuna gider (bkz. SS15
// ek gorev 16 - buyuk kapsamli tam ekran seti ayri bir calisma).
const IMPLEMENTED_ROUTES = new Set([
  '/sales/customers',
  '/sales/customers/form',
  '/inventory/products',
  '/inventory/products/form',
  '/inventory/warehouses',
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

export function AppLayout() {
  const { username, role, logout } = useAuth()
  const navigate = useNavigate()
  const [menu, setMenu] = useState<MenuItem[]>([])

  useEffect(() => {
    apiClient.get<MenuItem[]>('/api/config/menu').then((res) => setMenu(res.data))
  }, [])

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
      <aside className="sidebar">
        <div className="sidebar-brand">SERP</div>
        <nav>
          {Object.entries(grouped).map(([module, items]) => (
            <div className="sidebar-group" key={module}>
              <div className="sidebar-group-title">{MODULE_LABELS[module] ?? module}</div>
              {items.map((item) => (
                <Link key={item.route} to={IMPLEMENTED_ROUTES.has(item.route) ? item.route : `/soon${item.route}`}>
                  {item.label}
                </Link>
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
