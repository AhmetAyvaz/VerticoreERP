import { type ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { useAuth } from './AuthContext'

export function ProtectedRoute({ children }: { children: ReactNode }) {
  // İzin kataloğu artık backend'de tek kaynak (PermissionCatalog.java, açılışta senkronlanır) - eskiden admin
  // girişinde frontend kataloğu buradan yükleniyordu.
  const { token, scope } = useAuth()

  if (!token) {
    return <Navigate to="/login" replace />
  }
  // Platform (şirket üstü) oturumu şirket uygulamasına değil, kendi paneline gider.
  if (scope === 'PLATFORM') {
    return <Navigate to="/platform" replace />
  }
  // Yapılandırma erişimi (bkz. ConfigRoute) şirketin normal uygulamasını GÖRMEZ - kendi dar sayfasına gider.
  if (scope === 'CONFIG') {
    return <Navigate to="/config" replace />
  }
  return <>{children}</>
}

/** Yalnızca PLATFORM kapsamlı (iki adımlı doğrulamayla açılmış) oturum platform paneline girebilir. */
export function PlatformRoute({ children }: { children: ReactNode }) {
  const { token, scope } = useAuth()
  if (!token) {
    return <Navigate to="/login" replace />
  }
  if (scope !== 'PLATFORM') {
    return <Navigate to="/" replace />
  }
  return <>{children}</>
}

/** Yapılandırma erişimi oturumu: şirketin normal uygulamasına (AppLayout/sidebar) hiç girmez. */
export function ConfigRoute({ children }: { children: ReactNode }) {
  const { token, scope } = useAuth()
  if (!token) {
    return <Navigate to="/login" replace />
  }
  if (scope !== 'CONFIG') {
    return <Navigate to="/" replace />
  }
  return <>{children}</>
}
