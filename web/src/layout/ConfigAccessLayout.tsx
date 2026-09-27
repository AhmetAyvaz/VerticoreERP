import { ShieldAlert } from 'lucide-react'
import { NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'

const LINKS = [
  { to: '/config/control-panel', label: 'Kontrol Paneli' },
  { to: '/config/workflows', label: 'İş Akışı' },
  { to: '/config/numerators', label: 'Numaratör' },
  { to: '/config/document-templates', label: 'Belge Şablonları' },
  { to: '/config/integrations', label: 'Entegrasyonlar' },
  { to: '/config/email-settings', label: 'E-Mail (SMTP)' },
  { to: '/config/sms-settings', label: 'SMS' },
]

/**
 * Yapılandırma erişimi: destek oturumundan FARKLI - platform personeli şirketin normal uygulamasına
 * (AppLayout, sidebar, tüm ekranlar) hiç girmez; yalnızca bu dar sayfa kümesini görür. Değişiklik yapıldığında
 * şirkete otomatik bildirim gider (bkz. SupportAuditInterceptor#recordConfigChange).
 */
export function ConfigAccessLayout() {
  const { endConfig } = useAuth()
  return (
    <div className="app-shell" style={{ gridTemplateColumns: '220px 1fr' }}>
      <aside className="sidebar" style={{ width: 220 }}>
        <div className="sidebar-brand">
          <span className="sidebar-brand-text">Yapılandırma Erişimi</span>
        </div>
        <nav>
          {LINKS.map((l) => (
            <NavLink key={l.to} to={l.to} className={({ isActive }) => (isActive ? 'active' : undefined)}>
              <span className="sidebar-link-text">{l.label}</span>
            </NavLink>
          ))}
        </nav>
      </aside>
      <div className="main-area">
        <div className="support-banner" role="alert">
          <ShieldAlert size={16} />
          <span>
            <strong>Yapılandırma erişimi</strong> — şirketin normal ortamına girmediniz, yalnızca Sistem ayarlarını düzenliyorsunuz. Değişiklikler şirkete bildirilir ve denetim izine kaydedilir.
          </span>
          <button type="button" onClick={() => endConfig().then(() => window.location.assign('/platform'))}>
            Erişimi Bitir
          </button>
        </div>
        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
