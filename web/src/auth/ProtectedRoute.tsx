import { type ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { useAuth } from './AuthContext'

export function ProtectedRoute({ children }: { children: ReactNode }) {
  // İzin kataloğu artık backend'de tek kaynak (PermissionCatalog.java, açılışta senkronlanır) - eskiden admin
  // girişinde frontend kataloğu buradan yükleniyordu.
  const { token } = useAuth()

  if (!token) {
    return <Navigate to="/login" replace />
  }
  return <>{children}</>
}
