import { Boxes, Building2, LayoutDashboard, LogOut, Megaphone, Package, ScrollText, Shield, ShieldCheck, Users } from 'lucide-react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ConfirmHost } from '../components/ConfirmDialog'
import { NotificationProvider } from '../layout/NotificationContext'
import { ToastContainer } from '../components/ToastContainer'

const LINKS = [
  { to: '/platform', label: 'Pano', icon: LayoutDashboard, end: true },
  { to: '/platform/companies', label: 'Şirketler', icon: Building2, end: false },
  { to: '/platform/users', label: 'Platform Ekibi', icon: Users, end: false },
  { to: '/platform/staff-roles', label: 'Ekip Rolleri', icon: ShieldCheck, end: false },
  { to: '/platform/plans', label: 'Paketler', icon: Package, end: false },
  { to: '/platform/roles', label: 'Şirket Rol Şablonları', icon: ShieldCheck, end: false },
  { to: '/platform/announcements', label: 'Duyurular', icon: Megaphone, end: false },
  { to: '/platform/audit', label: 'Denetim', icon: ScrollText, end: false },
]

/**
 * Platform paneli (şirket üstü) düzeni: şirket uygulamasıyla AYNI cam/kart tasarımı, ancak kendi sade menüsü.
 * Yalnızca PLATFORM kapsamlı oturumla açılır (bkz. PlatformRoute); şirket verisi burada gösterilmez.
 */
export function PlatformLayout() {
  const { username, logout, selectCompany } = useAuth()
  const navigate = useNavigate()

  return (
    <NotificationProvider>
      <div className="app-shell">
        <div className="sidebar-rail-slot">
          <aside className="sidebar">
            <div className="sidebar-brand">
              <span className="sidebar-brand-mark">
                <Boxes size={20} strokeWidth={2.25} />
              </span>
              <span className="sidebar-brand-text">VertiCore</span>
            </div>
            <nav>
              <div className="sidebar-group">
                <div className="sidebar-group-title">
                  <span className="sidebar-group-icon">
                    <Shield size={14} />
                  </span>
                  <span>Platform</span>
                </div>
                {LINKS.map(({ to, label, icon: Icon, end }) => (
                  <NavLink key={to} to={to} end={end} className={({ isActive }) => (isActive ? 'active' : undefined)}>
                    <span className="sidebar-link-icon">
                      <Icon size={16} strokeWidth={2} />
                    </span>
                    <span className="sidebar-link-text">{label}</span>
                  </NavLink>
                ))}
              </div>
            </nav>
          </aside>
        </div>
        <div className="main-area">
          <header className="topbar">
            <div className="topbar-left">
              <strong>Platform Paneli</strong>
              <span style={{ color: 'var(--color-text-muted)', fontSize: '0.8rem' }}>şirket üstü yönetim</span>
            </div>
            <div className="topbar-right">
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={async () => {
                  // Platform oturumu kapanır; ilk şirketin uygulamasına yeni (şirket kapsamlı) oturumla geçilir.
                  try {
                    const res = await (await import('../api/client')).apiClient.get<{ companyId: number }[]>('/api/auth/companies')
                    const first = res.data.find((c) => c.companyId !== 0)
                    if (first) {
                      await selectCompany(first.companyId)
                      window.location.assign('/')
                    } else {
                      navigate('/login')
                    }
                  } catch {
                    navigate('/login')
                  }
                }}
              >
                Şirket uygulamasına geç
              </button>
              <span className="topbar-user-name">{username}</span>
              <button type="button" className="btn btn-ghost btn-sm" title="Çıkış" onClick={() => logout()}>
                <LogOut size={15} />
              </button>
            </div>
          </header>
          <main className="content">
            <Outlet />
          </main>
        </div>
      </div>
      <ToastContainer />
      <ConfirmHost />
    </NotificationProvider>
  )
}
