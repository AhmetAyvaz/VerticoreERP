import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { MenuItem } from '../api/types'

/**
 * Açılış ("/") rotası: kullanıcının menüde görebildiği İLK ekrana yönlendirir. Eskiden herkes
 * sabit olarak Müşteri Listesi'ne düşüyordu; o modüle yetkisi olmayan roller (Muhasebeci, Depo
 * Sorumlusu) giriş yapar yapmaz "Erişim Reddedildi" görüyordu.
 */
export function HomeRedirect() {
  const [target, setTarget] = useState<string | null | undefined>(undefined)

  useEffect(() => {
    apiClient
      .get<MenuItem[]>('/api/config/menu')
      .then((res) => setTarget(res.data.find((m) => m.enabled)?.route ?? null))
      .catch(() => setTarget(null))
  }, [])

  if (target === undefined) return null
  if (target === null) {
    return (
      <div style={{ textAlign: 'center', padding: '4rem 1rem', color: 'var(--color-text-muted)' }}>
        <h2 style={{ marginTop: 0 }}>Kullanabileceğiniz bir ekran bulunamadı</h2>
        <p>Hesabınıza henüz yetki tanımlanmamış. Sistem yöneticinizle iletişime geçin.</p>
      </div>
    )
  }
  return <Navigate to={target} replace />
}
