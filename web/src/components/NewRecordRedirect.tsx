import { Navigate } from 'react-router-dom'

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Spec'teki ayri
 * "Tanimlama" route'lari (orn. /sales/customers/form) artik kendi
 * basina sayfa render etmez; Liste sayfasina yonlenip Ekle modalini
 * otomatik acar.
 */
export function NewRecordRedirect({ listRoute }: { listRoute: string }) {
  return <Navigate to={`${listRoute}?openNew=1`} replace />
}
