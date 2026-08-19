import { useLocation } from 'react-router-dom'

/** Menude gorunen ama bu Faz 1 iskeletinde henuz ekrani yazilmamis rotalar icin. */
export function PlaceholderPage() {
  const location = useLocation()
  const route = location.pathname.replace(/^\/soon/, '')
  return (
    <div className="placeholder-page">
      <h2>Yakinda</h2>
      <p>
        <code>{route}</code> ekrani backend uzerinde tam calisir durumda (bkz. ilgili REST/GraphQL uc noktalari),
        ancak bu web arayuzu iskeletinde henuz olusturulmadi.
      </p>
    </div>
  )
}
