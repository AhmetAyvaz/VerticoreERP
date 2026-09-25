import { ShieldAlert } from 'lucide-react'
import { useAuth } from '../auth/AuthContext'

/** Destek oturumu açıkken tüm sayfaların üstünde görünür: kim, hangi yetkiyle çalışıyor ve nasıl bitirilir. */
export function SupportBanner() {
  const { scope, username, endSupport } = useAuth()
  if (scope !== 'SUPPORT') return null
  return (
    <div className="support-banner" role="alert">
      <ShieldAlert size={16} />
      <span>
        <strong>Destek oturumu</strong> — {username} olarak bu şirkette yönetici yetkisiyle çalışıyorsunuz. Tüm değişiklikler şirketin denetim izine kaydedilir; oturum en fazla 60 dakika sürer.
      </span>
      <button
        type="button"
        onClick={async () => {
          await endSupport().catch(() => undefined)
          window.location.assign('/platform')
        }}
      >
        Destek oturumunu bitir
      </button>
    </div>
  )
}
