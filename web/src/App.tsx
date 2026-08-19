import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { LoginPage } from './auth/LoginPage'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { AppLayout } from './layout/AppLayout'
import { CustomerListPage } from './pages/customers/CustomerListPage'
import { PlaceholderPage } from './pages/PlaceholderPage'
import { ProductListPage } from './pages/products/ProductListPage'
import { SalesInvoiceFormPage } from './pages/sales-invoices/SalesInvoiceFormPage'
import { SettingsPage } from './pages/settings/SettingsPage'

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
          <Route path="sales/settings" element={<SettingsPage module="SALES" title="Satis Kurulumu" />} />
          <Route path="purchases/settings" element={<SettingsPage module="PURCHASE" title="Satin Alma Kurulumu" />} />
          <Route path="inventory/settings" element={<SettingsPage module="INVENTORY" title="Stok Kurulumu" />} />
          <Route path="finance/settings" element={<SettingsPage module="FINANCE" title="Finans Kurulumu" />} />
          <Route path="accounting/settings" element={<SettingsPage module="ACCOUNTING" title="Muhasebe Kurulumu" />} />
          <Route path="settings/system" element={<SettingsPage module="SYSTEM" title="Sistem Kurulumu" />} />
          <Route path="soon/*" element={<PlaceholderPage />} />
        </Route>
      </Routes>
    </AuthProvider>
  )
}

export default App
