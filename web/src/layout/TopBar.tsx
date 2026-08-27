import { Bell, Building2, CheckCircle2, ChevronDown, FileText, Info, LogOut, Plus, Search, Smartphone, Trash2, Truck, UserCircle2, Users, XCircle, AlertTriangle } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { UserSessionInfo } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { useAppSelection } from './AppSelectionContext'
import { GlobalSearchModal } from './GlobalSearchModal'
import { useNotification, type NotificationType } from './NotificationContext'
import { ProfileModal } from './ProfileModal'

const TITLE_OVERRIDES: Record<string, string> = {
  '/sales/customers/form': 'Yeni Musteri',
  '/inventory/products/form': 'Yeni Urun',
  '/purchases/suppliers/form': 'Yeni Tedarikci',
  '/sales/invoices/form': 'Fatura Formu',
  '/purchases/invoices/form': 'Satin Alma Fatura Formu',
  '/sales/delivery-notes/form': 'Irsaliye Olusturma (Satis)',
  '/purchases/delivery-notes/form': 'Irsaliye Olusturma (Satin Alma)',
  '/sales/returns/form': 'Iade Olusturma (Satis)',
  '/purchases/returns/form': 'Iade Olusturma (Satin Alma)',
  '/finance/accounts/form': 'Kasa/Banka Kart Tanimlama',
  '/finance/transactions/form': 'Tahsilat/Odeme Girisi',
  '/sales/customers/new': 'Yeni Musteri',
  '/purchases/suppliers/new': 'Yeni Tedarikci',
  '/inventory/products/new': 'Yeni Urun',
}

// bkz. GÖREV bölüm 1-2 (madde 44) - `/sales/customers/:id/edit` gibi ID
// iceren dinamik rotalar TITLE_OVERRIDES'in duz esitlik eslesmesine
// uymaz; bu 3 Duzenle rotasi icin ayri bir desen-bazli fallback.
const EDIT_ROUTE_TITLES: { pattern: RegExp; title: string }[] = [
  { pattern: /^\/sales\/customers\/\d+\/edit$/, title: 'Musteri Duzenle' },
  { pattern: /^\/purchases\/suppliers\/\d+\/edit$/, title: 'Tedarikci Duzenle' },
  { pattern: /^\/inventory\/products\/\d+\/edit$/, title: 'Urun Duzenle' },
]

// bkz. GÖREV bölüm 1-2 (madde 44) - Musteri/Tedarikci artik Modal ACAN bir
// liste route'u degil, GERCEK ayri sayfalar (`/sales/customers/new` vb.) -
// eski "iki adimli /form -> NewRecordRedirect" workaround'u (mount-once
// modal-ac sorunundan kaynaklaniyordu, bkz. git gecmisi) artik GEREKSIZ,
// dogrudan hedef rotaya gidilir.
const QUICK_CREATE_ITEMS = [
  { key: 'customer', label: 'Musteri', icon: Users, route: '/sales/customers/new' },
  { key: 'supplier', label: 'Tedarikci', icon: Building2, route: '/purchases/suppliers/new' },
  { key: 'invoice', label: 'Fatura', icon: FileText, route: '/sales/invoices/form' },
  { key: 'delivery-note', label: 'Irsaliye', icon: Truck, route: '/sales/delivery-notes/form' },
]

/**
 * bkz. GÖREV bölüm 4 (Top Bar SaaS Redesign). Sayfa basligi + global arama
 * (Ctrl/Cmd+K) + Hizli Olustur menusu + Depo/Yil global secicileri (bkz.
 * AppSelectionContext) + bildirim + kullanici menusu.
 */
export function TopBar({ menuTitleByRoute, onToggleSidebar }: { menuTitleByRoute: Record<string, string>; onToggleSidebar: () => void }) {
  const { username, role, logout } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const { warehouses, activeWarehouseId, setActiveWarehouseId, activeYear, setActiveYear, years } = useAppSelection()
  const { notifications, unreadCount, markAsRead, markAllAsRead, clearAll, showNotification } = useNotification()
  const [searchOpen, setSearchOpen] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [warehouseMenuOpen, setWarehouseMenuOpen] = useState(false)
  const [yearMenuOpen, setYearMenuOpen] = useState(false)
  const [userMenuOpen, setUserMenuOpen] = useState(false)
  const [notifOpen, setNotifOpen] = useState(false)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.E - "Sağ Üst Profil & Hızlı Hesabım Menüsü".
  const [profileModalTab, setProfileModalTab] = useState<'PROFILE' | 'SECURITY' | 'SESSIONS' | null>(null)

  const createRef = useRef<HTMLDivElement>(null)
  const warehouseRef = useRef<HTMLDivElement>(null)
  const yearRef = useRef<HTMLDivElement>(null)
  const userRef = useRef<HTMLDivElement>(null)
  const notifRef = useRef<HTMLDivElement>(null)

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
      if (warehouseRef.current && !warehouseRef.current.contains(target)) setWarehouseMenuOpen(false)
      if (yearRef.current && !yearRef.current.contains(target)) setYearMenuOpen(false)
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
  const activeWarehouse = warehouses.find((w) => w.id === activeWarehouseId)

  return (
    <header className="topbar">
      <div className="topbar-left">
        <button type="button" className="topbar-sidebar-toggle" title="Menu" onClick={onToggleSidebar}>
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
            Hizli Olustur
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

        <div className="topbar-dropdown-wrap" ref={warehouseRef}>
          <button type="button" className="topbar-selector" onClick={() => setWarehouseMenuOpen((v) => !v)}>
            <Building2 size={14} />
            <span>{activeWarehouse?.warehouseName ?? 'Depo sec'}</span>
            <ChevronDown size={13} />
          </button>
          {warehouseMenuOpen && (
            <div className="topbar-menu">
              {warehouses.length === 0 && <div className="topbar-menu-empty">Depo bulunamadi</div>}
              {warehouses.map((w) => (
                <button
                  key={w.id}
                  type="button"
                  className={`topbar-menu-item${w.id === activeWarehouseId ? ' topbar-menu-item-active' : ''}`}
                  onClick={() => {
                    setActiveWarehouseId(w.id!)
                    setWarehouseMenuOpen(false)
                  }}
                >
                  {w.warehouseName}
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="topbar-dropdown-wrap" ref={yearRef}>
          <button type="button" className="topbar-selector" onClick={() => setYearMenuOpen((v) => !v)}>
            <span>{activeYear}</span>
            <ChevronDown size={13} />
          </button>
          {yearMenuOpen && (
            <div className="topbar-menu">
              {years.map((y) => (
                <button
                  key={y}
                  type="button"
                  className={`topbar-menu-item${y === activeYear ? ' topbar-menu-item-active' : ''}`}
                  onClick={() => {
                    setActiveYear(y)
                    setYearMenuOpen(false)
                  }}
                >
                  {y}
                </button>
              ))}
            </div>
          )}
        </div>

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
                <div className="topbar-menu-empty">Henuz bildirim yok.</div>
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
                <LogOut size={15} /> Cikis Yap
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
  info: { Icon: Info, color: '#9333ea' },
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
        <span style={{ fontSize: '0.78rem', color: 'var(--color-text-muted)', wordBreak: 'break-word' }}>{notification.message}</span>
      </span>
      {!notification.isRead && <span style={{ marginLeft: 'auto', width: '7px', height: '7px', borderRadius: '50%', background: '#9333ea', flexShrink: 0, marginTop: '0.3rem' }} />}
    </button>
  )
}
