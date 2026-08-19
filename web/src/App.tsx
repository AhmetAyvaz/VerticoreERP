import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { LoginPage } from './auth/LoginPage'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { AppLayout } from './layout/AppLayout'
import { CustomerListPage } from './pages/customers/CustomerListPage'
import { PlaceholderPage } from './pages/PlaceholderPage'
import { ProductListPage } from './pages/products/ProductListPage'
import { SalesInvoiceFormPage } from './pages/sales-invoices/SalesInvoiceFormPage'

/**
 * bkz. serp-spec.md ilke #9 (parametre tabanli menu gorunurlugu, SS15
 * madde 5) ve SS15 ek gorev 16. Rota agaci, backend'deki GET /api/config/
 * menu'nun dondurdugu route sabitleriyle eslesir; henuz ekrani yazilmamis
 * olanlar /soon/* altina yonlendirilir (bkz. AppLayout).
 */
function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route
          path="/"
          element={
            <ProtectedRoute>
              <AppLayout />
            </ProtectedRoute>
          }
        >
          <Route index element={<Navigate to="/sales/customers" replace />} />
          <Route path="sales/customers" element={<CustomerListPage />} />
          <Route path="inventory/products" element={<ProductListPage />} />
          <Route path="sales/invoices/form" element={<SalesInvoiceFormPage />} />
          <Route path="soon/*" element={<PlaceholderPage />} />
        </Route>
      </Routes>
    </AuthProvider>
  )
}

export default App
