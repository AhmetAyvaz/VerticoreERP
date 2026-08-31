import { useEffect, useRef, type ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import { useAuth } from './AuthContext'
import { syncPermissionCatalog } from './permissionCatalog'

export function ProtectedRoute({ children }: { children: ReactNode }) {
  const { token, role } = useAuth()
  const syncedRef = useRef(false)

  // bkz. PROGRESS madde 115 (Full RBAC / auto-registration) - admin oturum açtığında
  // frontend'in declarative izin kataloğunu backend `permissions` tablosuna bir kez upsert et
  // (idempotent). Böylece kataloğa eklenen yeni buton anahtarları Rol/İzin ağacına ve
  // effectivePermissionKeys çözümüne kod dışı işlem olmadan düşer.
  useEffect(() => {
    if (token && role === 'ADMIN' && !syncedRef.current) {
      syncedRef.current = true
      void syncPermissionCatalog((url, body) => apiClient.post(url, body))
    }
  }, [token, role])

  if (!token) {
    return <Navigate to="/login" replace />
  }
  return <>{children}</>
}
