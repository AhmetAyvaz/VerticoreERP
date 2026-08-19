import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { LoginPage } from './auth/LoginPage'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { AppLayout } from './layout/AppLayout'
import { ChartOfAccountsPage } from './pages/accounting/ChartOfAccountsPage'
import { JournalEntryFormPage } from './pages/accounting/JournalEntryFormPage'
import { CustomerFormPage } from './pages/customers/CustomerFormPage'
import { CustomerListPage } from './pages/customers/CustomerListPage'
import { CashBankAccountFormPage } from './pages/finance/CashBankAccountFormPage'
import { CheckNoteFormPage } from './pages/finance/CheckNoteFormPage'
import { CheckNoteListPage } from './pages/finance/CheckNoteListPage'
import { PlaceholderPage } from './pages/PlaceholderPage'
import { ProductFormPage } from './pages/products/ProductFormPage'
import { ProductListPage } from './pages/products/ProductListPage'
import { SalesInvoiceFormPage } from './pages/sales-invoices/SalesInvoiceFormPage'
import { SettingsPage } from './pages/settings/SettingsPage'
import { SupplierFormPage } from './pages/suppliers/SupplierFormPage'
import { SupplierListPage } from './pages/suppliers/SupplierListPage'
import { WarehouseListPage } from './pages/warehouses/WarehouseListPage'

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
          <Route path="sales/customers/form" element={<CustomerFormPage />} />
          <Route path="inventory/products" element={<ProductListPage />} />
          <Route path="inventory/products/form" element={<ProductFormPage />} />
          <Route path="inventory/warehouses" element={<WarehouseListPage />} />
          <Route path="sales/invoices/form" element={<SalesInvoiceFormPage />} />
          <Route path="purchases/suppliers" element={<SupplierListPage />} />
          <Route path="purchases/suppliers/form" element={<SupplierFormPage />} />
          <Route path="finance/accounts/form" element={<CashBankAccountFormPage />} />
          <Route path="finance/checks/form" element={<CheckNoteFormPage />} />
          <Route path="finance/checks" element={<CheckNoteListPage />} />
          <Route path="accounting/chart-of-accounts" element={<ChartOfAccountsPage />} />
          <Route path="accounting/journal-entries/form" element={<JournalEntryFormPage />} />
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
