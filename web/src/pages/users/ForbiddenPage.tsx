import { ShieldAlert } from 'lucide-react'
import { useNavigate } from 'react-router-dom'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - "UI Directives: Yetkisiz URL yönlendirmelerinde /403-forbidden
 * guard'ı çalıştır." bkz. hooks/usePermissions.ts `<RequirePermission>` bileşeni.
 */
export function ForbiddenPage() {
  const navigate = useNavigate()
  return (
    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', minHeight: '60vh', textAlign: 'center', gap: '1rem' }}>
      <ShieldAlert size={56} color="var(--color-danger)" />
      <h2 style={{ margin: 0 }}>Erişim Reddedildi</h2>
      <p style={{ color: 'var(--color-text-muted)', maxWidth: '420px' }}>
        Bu sayfayı görüntülemek veya bu işlemi gerçekleştirmek için yetkiniz bulunmuyor. Yetki almak için sistem yöneticinizle iletişime geçin.
      </p>
      <button type="button" className="btn btn-primary" onClick={() => navigate('/')}>
        Ana Sayfaya Dön
      </button>
    </div>
  )
}
