import { Bell, Building2, CheckCircle2, ChevronDown, FileText, Info, LogOut, Plus, Search, Smartphone, Trash2, Truck, UserCircle2, Users, XCircle, AlertTriangle } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { CompanyOption, UserSessionInfo } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { GlobalSearchModal } from './GlobalSearchModal'
import { useNotification, type NotificationType } from './NotificationContext'
import { useStorefrontAttention } from '../hooks/useStorefrontAttention'
import { ProfileModal } from './ProfileModal'

const TITLE_OVERRIDES: Record<string, string> = {
  '/sales/customers/form': 'Yeni Müşteri',
  '/inventory/products/form': 'Yeni Ürün',
  '/purchases/suppliers/form': 'Yeni Tedarikçi',
  '/sales/invoices/form': 'Fatura Formu',
  '/purchases/invoices/form': 'Satın Alma Fatura Formu',
  '/sales/delivery-notes/form': 'İrsaliye Oluşturma (Satış)',
  '/purchases/delivery-notes/form': 'İrsaliye Oluşturma (Satın Alma)',
  '/sales/returns/form': 'İade Oluşturma (Satış)',
  '/purchases/returns/form': 'İade Oluşturma (Satın Alma)',
  '/finance/accounts/form': 'Kasa/Banka Kart Tanımlama',
  '/finance/transactions/form': 'Tahsilat/Ödeme Girişi',
  '/sales/customers/new': 'Yeni Müşteri',
  '/purchases/suppliers/new': 'Yeni Tedarikçi',
  '/inventory/products/new': 'Yeni Ürün',
  '/inventory/warehouses/new': 'Yeni Depo',
  '/inventory/vouchers/new': 'Yeni Stok Fişi',
  '/finance/meal-tickets/providers/new': 'Yeni Yemek Çeki Firması',
  '/hr/operations/employees/create': 'Yeni Personel',
  '/accounting/journal-entries/create': 'Yeni Yevmiye Fişi',
  '/accounting/operations/professional-receipts/new': 'Yeni Makbuz',
  '/purchases/requisitions/new': 'Yeni Satınalma Talebi',
  '/sales/representatives/new': 'Yeni Plasiyer',
}

// bkz. GÖREV bölüm 1-2 (madde 44) - `/sales/customers/:id/edit` gibi ID
// iceren dinamik rotalar TITLE_OVERRIDES'in duz esitlik eslesmesine
// uymaz; bu 3 Duzenle rotasi icin ayri bir desen-bazli fallback.
const EDIT_ROUTE_TITLES: { pattern: RegExp; title: string }[] = [
  { pattern: /^\/sales\/customers\/\d+\/edit$/, title: 'Müşteri Düzenle' },
  { pattern: /^\/purchases\/suppliers\/\d+\/edit$/, title: 'Tedarikçi Düzenle' },
  { pattern: /^\/inventory\/products\/\d+\/edit$/, title: 'Ürün Düzenle' },
  { pattern: /^\/sales\/offers\/(new|\d+)$/, title: 'Satış Teklifi' },
  { pattern: /^\/sales\/orders\/(new|\d+)$/, title: 'Satış Siparişi' },
  { pattern: /^\/purchases\/orders\/(new|\d+)$/, title: 'Satın Alma Siparişi' },
  { pattern: /^\/hr\/operations\/payroll\/\d+$/, title: 'Bordro Dönemi' },
  { pattern: /^\/pricing\/price-lists\/(new|\d+)$/, title: 'Fiyat Listesi' },
  { pattern: /^\/pricing\/(campaigns|agreements)\/(new|\d+)$/, title: 'Fiyat ve İndirimler' },
]

// bkz. GÖREV bölüm 1-2 (madde 44) - Musteri/Tedarikci artik Modal ACAN bir
// liste route'u degil, GERCEK ayri sayfalar (`/sales/customers/new` vb.) -
// eski "iki adimli /form -> NewRecordRedirect" workaround'u (mount-once
// modal-ac sorunundan kaynaklaniyordu, bkz. git gecmisi) artik GEREKSIZ,
// dogrudan hedef rotaya gidilir.
const QUICK_CREATE_ITEMS = [
  { key: 'customer', label: 'Müşteri', icon: Users, route: '/sales/customers/new' },
  { key: 'supplier', label: 'Tedarikçi', icon: Building2, route: '/purchases/suppliers/new' },
  { key: 'invoice', label: 'Fatura', icon: FileText, route: '/sales/invoices/form' },
  { key: 'delivery-note', label: 'İrsaliye', icon: Truck, route: '/sales/delivery-notes/form' },
]

/**
 * bkz. GÖREV bölüm 4 (Top Bar SaaS Redesign). Sayfa basligi + global arama
 * (Ctrl/Cmd+K) + Hizli Olustur menusu + Depo/Yil global secicileri (bkz.
 * AppSelectionContext) + bildirim + kullanici menusu.
 */
export function TopBar({ menuTitleByRoute, onToggleSidebar }: { menuTitleByRoute: Record<string, string>; onToggleSidebar: () => void }) {
  const { username, role, logout, selectCompany } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const { notifications, unreadCount, markAsRead, markAllAsRead, clearAll, showNotification } = useNotification()
  useStorefrontAttention()
  const [searchOpen, setSearchOpen] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [userMenuOpen, setUserMenuOpen] = useState(false)
  const [notifOpen, setNotifOpen] = useState(false)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.E - "Sağ Üst Profil & Hızlı Hesabım Menüsü".
  const [profileModalTab, setProfileModalTab] = useState<'PROFILE' | 'SECURITY' | 'SESSIONS' | null>(null)

  const createRef = useRef<HTMLDivElement>(null)
  const userRef = useRef<HTMLDivElement>(null)
  const notifRef = useRef<HTMLDivElement>(null)

  // bkz. kullanıcının "hangi şirkette olduğumu görebileyim" talimatı (madde 160 devam) - Depo/Yıl
  // global seçicilerinin yerine (bkz. AppSelectionContext.tsx sınıf yorumu - hiçbir ekran henüz
  // bu seçime göre filtreleme YAPMIYOR, kaldırılmaları güvenli) şirket logosu/adı.
  const [companyBrand, setCompanyBrand] = useState<{ name: string; logoDataUri?: string } | null>(null)
  useEffect(() => {
    apiClient
      .get<{ name: string; logoDataUri?: string }>('/api/company/profile')
      .then((res) => setCompanyBrand(res.data))
      .catch(() => {})
  }, [])

  // Çoklu şirket üyeliği: birden çok şirketi varsa marka bloğu açılır bir şirket değiştiriciye dönüşür.
  const [myCompanies, setMyCompanies] = useState<CompanyOption[]>([])
  const [switcherOpen, setSwitcherOpen] = useState(false)
  useEffect(() => {
    apiClient
      .get<CompanyOption[]>('/api/auth/companies')
      .then((res) => setMyCompanies(res.data))
      .catch(() => {})
  }, [])
  const switchTo = async (option: CompanyOption) => {
    if (option.active) {
      setSwitcherOpen(false)
      return
    }
    try {
      await selectCompany(option.companyId)
      // Tüm önbellekler (izinler, seçili depo/yıl, listeler) yeni şirketle yeniden yüklenir.
      window.location.assign(option.companyId === 0 ? '/platform' : '/')
    } catch {
      showNotification({ type: 'error', title: 'Şirket değiştirilemedi', message: 'Bu şirkete erişim yok ya da şirket kullanıma kapalı.' })
    }
  }

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        setSearchOpen(true)
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [])

  useEffect(() => {
    const onClickOutside = (e: MouseEvent) => {
      const target = e.target as Node
      if (createRef.current && !createRef.current.contains(target)) setCreateOpen(false)
      if (userRef.current && !userRef.current.contains(target)) setUserMenuOpen(false)
      if (notifRef.current && !notifRef.current.contains(target)) setNotifOpen(false)
    }
    document.addEventListener('mousedown', onClickOutside)
    return () => document.removeEventListener('mousedown', onClickOutside)
  }, [])

  const onLogout = () => {
    logout()
    navigate('/login')
  }

  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.D "Alarm & Takip - eşzamanlı farklı IP girişlerinde anlık sağ üst
  // Toast bildirimi". Bu projede WebSocket/SSE altyapısı YOK (bilinçli kapsam kararı - yeni
  // bir gerçek-zamanlı taşıma katmanı eklemek bu görevin çok ötesine geçerdi); bunun yerine
  // `/api/users/me/sessions`i periyodik olarak (60sn) yoklayıp, bir önceki yoklamada
  // GÖRÜLMEMİŞ ve mevcut oturumdan FARKLI bir IP'den açılmış yeni bir oturum belirirse
  // anında uyarı toast'ı fırlatılır - "neredeyse anlık" (60sn içinde), gerçek push olmadan.
  useEffect(() => {
    let knownIds: Set<number> | null = null
    const poll = () => {
      apiClient.get<UserSessionInfo[]>('/api/users/me/sessions').then((res) => {
        const sessions = res.data
        if (knownIds) {
          const currentIp = sessions.find((s) => s.current)?.ipAddress
          for (const s of sessions) {
            if (!s.current && !knownIds.has(s.id) && s.ipAddress && s.ipAddress !== currentIp) {
              showNotification({
                type: 'warning',
                title: 'Yeni Cihazdan Giriş Algılandı',
                message: `Hesabınıza farklı bir IP adresinden (${s.ipAddress}) yeni bir oturum açıldı. Siz değilseniz "Hesabım > Aktif Cihazlar" bölümünden oturumu kapatın.`,
              })
            }
          }
        }
        knownIds = new Set(sessions.map((s) => s.id))
      })
    }
    poll()
    const interval = setInterval(poll, 60_000)
    return () => clearInterval(interval)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const pageTitle =
    menuTitleByRoute[location.pathname] ??
    TITLE_OVERRIDES[location.pathname] ??
    EDIT_ROUTE_TITLES.find((r) => r.pattern.test(location.pathname))?.title ??
    'VertiCore'
  return (
    <header className="topbar">
      <div className="topbar-left">
        <button type="button" className="topbar-sidebar-toggle" title="Menü" onClick={onToggleSidebar}>
          <span />
          <span />
          <span />
        </button>
        <h1 className="topbar-title">{pageTitle}</h1>
        <div className="topbar-divider" />
        <button type="button" className="topbar-search-trigger" onClick={() => setSearchOpen(true)}>
          <Search size={15} />
          <span>Sistemde ara...</span>
          <kbd>Ctrl+K</kbd>
        </button>
      </div>
      <div className="topbar-right">
        <div className="topbar-dropdown-wrap" ref={createRef}>
          <button type="button" className="btn btn-primary btn-sm topbar-quick-create" onClick={() => setCreateOpen((v) => !v)}>
            <Plus size={15} />
            Hızlı Oluştur
          </button>
          {createOpen && (
            <div className="topbar-menu">
              {QUICK_CREATE_ITEMS.map((item) => {
                const Icon = item.icon
                return (
                  <button
                    key={item.key}
                    type="button"
                    className="topbar-menu-item"
                    onClick={() => {
                      navigate(item.route)
                      setCreateOpen(false)
                    }}
                  >
                    <Icon size={15} />
                    {item.label}
                  </button>
                )
              })}
            </div>
          )}
        </div>

        {/* bkz. kullanıcının "hangi şirkette olduğumu görebileyim" talimatı (madde 160 devam) -
            eskiden buradaki Depo/Yıl seçicileri hiçbir ekran tarafından okunmuyordu (bkz.
            AppSelectionContext.tsx sınıf yorumu), kaldırıldı. */}
        {companyBrand && myCompanies.length > 1 && (
          <div className="topbar-dropdown-wrap">
            <button type="button" className="topbar-company-brand topbar-company-switch" title="Şirket değiştir" onClick={() => setSwitcherOpen((v) => !v)}>
              {companyBrand.logoDataUri ? <img src={companyBrand.logoDataUri} alt="" /> : <Building2 size={16} />}
              <span>{companyBrand.name}</span>
              <ChevronDown size={14} />
            </button>
            {switcherOpen && (
              <div className="topbar-menu topbar-menu-wide">
                {myCompanies.map((c) => (
                  <button
                    key={c.companyId}
                    type="button"
                    className={c.active ? "topbar-menu-item topbar-menu-item-active" : "topbar-menu-item"}

                    onClick={() => void switchTo(c)}
                  >
                    <Building2 size={14} /> {c.name}
                    <span style={{ marginLeft: 'auto', fontSize: '0.7rem', color: 'var(--color-text-muted)' }}>{c.role}</span>
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
        {companyBrand && myCompanies.length <= 1 && (
          <div className="topbar-company-brand" title={companyBrand.name}>
            {companyBrand.logoDataUri ? (
              <img src={companyBrand.logoDataUri} alt="" />
            ) : (
              <Building2 size={16} />
            )}
            <span>{companyBrand.name}</span>
          </div>
        )}

        <div className="topbar-dropdown-wrap" ref={notifRef}>
          <button type="button" className="topbar-icon-btn" title="Bildirimler" style={{ position: 'relative' }} onClick={() => setNotifOpen((v) => !v)}>
            <Bell size={17} />
            {/* bkz. GÖREV bölüm 3 "Kırmızı Yanıp Sönen Nokta" - Tailwind'in animate-ping'inin
                bu projenin (Tailwind kullanmayan) CSS sistemine çevrilmiş hali, bkz. index.css
                `.notif-ping-dot`/`@keyframes notif-ping`. Okunmamış bildirim kalmayınca (ya da
                Bildirimleri Temizle ile) otomatik kaybolur. */}
            {unreadCount > 0 && (
              <span className="notif-dot-wrap">
                <span className="notif-dot-ping" />
                <span className="notif-dot-solid" />
              </span>
            )}
          </button>
          {notifOpen && (
            <div className="topbar-menu topbar-menu-wide">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0.3rem 0.5rem', gap: '0.5rem' }}>
                <span style={{ fontSize: '0.78rem', fontWeight: 700, color: 'var(--color-text-muted)', textTransform: 'uppercase', letterSpacing: '0.03em' }}>
                  Bildirimler
                </span>
                {notifications.length > 0 && (
                  <div style={{ display: 'flex', gap: '0.6rem' }}>
                    <button type="button" onClick={markAllAsRead} className="notif-action-link">
                      Tümünü Okundu İşaretle
                    </button>
                    <button type="button" onClick={clearAll} className="notif-action-link" title="Bildirimleri Temizle">
                      <Trash2 size={13} />
                    </button>
                  </div>
                )}
              </div>
              {notifications.length === 0 ? (
                <div className="topbar-menu-empty">Henüz bildirim yok.</div>
              ) : (
                notifications.map((n) => <NotificationRow key={n.id} notification={n} onRead={() => markAsRead(n.id)} />)
              )}
            </div>
          )}
        </div>

        <div className="topbar-dropdown-wrap" ref={userRef}>
          <button type="button" className="topbar-avatar-btn" onClick={() => setUserMenuOpen((v) => !v)}>
            <span className="topbar-avatar">{(username ?? '?').slice(0, 1).toUpperCase()}</span>
            <span className="topbar-avatar-name">
              {username} <span className="topbar-avatar-role">({role})</span>
            </span>
            <ChevronDown size={13} />
          </button>
          {userMenuOpen && (
            <div className="topbar-menu">
              <button
                type="button"
                className="topbar-menu-item"
                onClick={() => {
                  setProfileModalTab('PROFILE')
                  setUserMenuOpen(false)
                }}
              >
                <UserCircle2 size={15} /> Kişisel Bilgilerim & Güvenlik
              </button>
              <button
                type="button"
                className="topbar-menu-item"
                onClick={() => {
                  setProfileModalTab('SESSIONS')
                  setUserMenuOpen(false)
                }}
              >
                <Smartphone size={15} /> Aktif Oturumlarım
              </button>
              <button type="button" className="topbar-menu-item topbar-menu-item-danger" onClick={onLogout}>
                <LogOut size={15} /> Çıkış Yap
              </button>
            </div>
          )}
        </div>
      </div>

      {searchOpen && <GlobalSearchModal onClose={() => setSearchOpen(false)} />}
      {profileModalTab && <ProfileModal initialTab={profileModalTab} onClose={() => setProfileModalTab(null)} />}
    </header>
  )
}

const NOTIF_ICON_BY_TYPE: Record<NotificationType, { Icon: typeof CheckCircle2; color: string }> = {
  success: { Icon: CheckCircle2, color: '#059669' },
  error: { Icon: XCircle, color: '#e11d48' },
  warning: { Icon: AlertTriangle, color: '#d97706' },
  info: { Icon: Info, color: '#2563eb' },
}

/** bkz. GÖREV bölüm 3 "Açılır Menü İşlevleri" - bildirime tıklandığında isRead: true olur. */
function NotificationRow({ notification, onRead }: { notification: { id: string; type: NotificationType; title: string; message: string; isRead: boolean }; onRead: () => void }) {
  const { Icon, color } = NOTIF_ICON_BY_TYPE[notification.type]
  return (
    <button
      type="button"
      className="topbar-menu-item"
      onClick={onRead}
      style={{ alignItems: 'flex-start', gap: '0.6rem', opacity: notification.isRead ? 0.6 : 1, whiteSpace: 'normal' }}
    >
      <Icon size={16} color={color} style={{ flexShrink: 0, marginTop: '0.1rem' }} />
      <span style={{ display: 'flex', flexDirection: 'column', gap: '0.1rem', minWidth: 0 }}>
        <span style={{ fontWeight: notification.isRead ? 500 : 700 }}>{notification.title}</span>
        <span style={{ fontSize: '0.78rem', color: 'var(--color-text-muted)', wordBreak: 'break-word', whiteSpace: 'pre-line' }}>{notification.message}</span>
      </span>
      {!notification.isRead && <span style={{ marginLeft: 'auto', width: '7px', height: '7px', borderRadius: '50%', background: '#2563eb', flexShrink: 0, marginTop: '0.3rem' }} />}
    </button>
  )
}
