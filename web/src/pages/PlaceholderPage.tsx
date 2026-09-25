import { useLocation } from 'react-router-dom'

/** Menude gorunen ama bu Faz 1 iskeletinde henuz ekrani yazilmamis rotalar icin. */
export function PlaceholderPage() {
  const location = useLocation()
  const route = location.pathname.replace(/^\/soon/, '')
  return (
    <div className="placeholder-page">
      <h2>Yakında</h2>
      <p>
        <code>{route}</code> ekranı bu sürümde henüz kullanıma açılmadı. Bu işlem için ilgili listedeki eylem menüsünü kullanabilir
        veya sistem yöneticinizle iletişime geçebilirsiniz.
      </p>
    </div>
  )
}
