import { Navigate, Route, Routes, useParams } from 'react-router-dom'
import { AcceptInvitePage } from './auth/AcceptInvitePage'
import { AuthProvider } from './auth/AuthContext'
import { LoginPage } from './auth/LoginPage'
import { PlatformRoute, ProtectedRoute } from './auth/ProtectedRoute'
import { PlatformLayout } from './platform/PlatformLayout'
import { PlatformDashboardPage } from './platform/PlatformDashboardPage'
import { PlatformCompanyManagePage } from './platform/PlatformCompanyManagePage'
import { PlatformUsersPage } from './platform/PlatformUsersPage'
import { PlatformCompanyOnboardingPage } from './platform/PlatformCompanyOnboardingPage'
import { PlatformPlansPage } from './platform/PlatformPlansPage'
import { PlatformPlanFormPage } from './platform/PlatformPlanFormPage'
import { PlatformStaffRolesPage } from './platform/PlatformStaffRolesPage'
import { PlatformRoleTemplatesPage } from './platform/PlatformRoleTemplatesPage'
import { PlatformAuditPage } from './platform/PlatformAuditPage'
import { PlatformAnnouncementsPage } from './platform/PlatformAnnouncementsPage'
import { ResetPasswordPage } from './auth/ResetPasswordPage'
import { AppLayout } from './layout/AppLayout'
import { ChartOfAccountsPage } from './pages/accounting/ChartOfAccountsPage'
import { JournalEntryCreatePage } from './pages/accounting/JournalEntryCreatePage'
import { JournalEntryDetailPage } from './pages/accounting/JournalEntryDetailPage'
import { JournalEntryListPage } from './pages/accounting/JournalEntryListPage'
import { FxRevaluationPage } from './pages/accounting/FxRevaluationPage'
import { FixedAssetsPage } from './pages/accounting/FixedAssetsPage'
import { PeriodEndClosePage } from './pages/accounting/PeriodEndClosePage'
import { NoteRediscountPage } from './pages/accounting/NoteRediscountPage'
import { SubLedgerReconciliationPage } from './pages/accounting/SubLedgerReconciliationPage'
import { TaxDeclarationsPage } from './pages/accounting/TaxDeclarationsPage'
import { ProfessionalReceiptsPage } from './pages/accounting/ProfessionalReceiptsPage'
import { ProfessionalReceiptFormPage } from './pages/accounting/ProfessionalReceiptFormPage'
import { PaymentTermsPage } from './pages/settings/PaymentTermsPage'
import { StorefrontsPage } from './pages/storefront/StorefrontsPage'
import { StorefrontProductsPage } from './pages/storefront/StorefrontProductsPage'
import { StorefrontContentPage } from './pages/storefront/StorefrontContentPage'
import { StorefrontRequestsPage } from './pages/storefront/StorefrontRequestsPage'
import { TransferMatchingPage } from './pages/finance/TransferMatchingPage'
import { ChequeReviewPage } from './pages/finance/ChequeReviewPage'
import { DealerApplicationsPage } from './pages/storefront/DealerApplicationsPage'
import { StorefrontAccountsPage } from './pages/storefront/StorefrontAccountsPage'
import { ExchangeRatesPage } from './pages/settings/ExchangeRatesPage'
import { DocumentTemplatesPage } from './pages/settings/DocumentTemplatesPage'
import { PosOperationsConsolePage } from './pages/pos/PosOperationsConsolePage'
import { PurchaseRequisitionListPage } from './pages/purchases/PurchaseRequisitionListPage'
import { PurchaseRequisitionFormPage } from './pages/purchases/PurchaseRequisitionFormPage'
import { StockVouchersPage } from './pages/inventory/StockVouchersPage'
import { ConsignmentSettlementPage } from './pages/inventory/ConsignmentSettlementPage'
// bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi).
import { WmsInboundListPage } from './pages/wms/WmsInboundListPage'
import { WmsInboundProcessPage } from './pages/wms/WmsInboundProcessPage'
import { WmsOutboundListPage } from './pages/wms/WmsOutboundListPage'
import { WmsPickingPage } from './pages/wms/WmsPickingPage'
import { WmsPutawayPage } from './pages/wms/WmsPutawayPage'
import { WmsPutawayListPage } from './pages/wms/WmsPutawayListPage'
import { WmsCapacityReportPage } from './pages/wms/WmsCapacityReportPage'
import { WmsLocationInventoryReportPage } from './pages/wms/WmsLocationInventoryReportPage'
import { StockVoucherFormPage } from './pages/inventory/StockVoucherFormPage'
import { WarehouseLocationsPage } from './pages/inventory/WarehouseLocationsPage'
import { MealTicketProviderFormPage } from './pages/finance/MealTicketProviderFormPage'
import { MealTicketProvidersPage } from './pages/finance/MealTicketProvidersPage'
import { MealTicketReconciliationPage } from './pages/finance/MealTicketReconciliationPage'
import { TraceabilityMatrixPage } from './pages/inventory-reports/TraceabilityMatrixPage'
import { FiscalYearListPage } from './pages/accounting/FiscalYearListPage'
import { CustomerFormPage } from './pages/customers/CustomerFormPage'
import { CustomerListPage } from './pages/customers/CustomerListPage'
import { DeliveryNoteFormPage } from './pages/delivery-notes/DeliveryNoteFormPage'
import { DeliveryNoteListPage } from './pages/delivery-notes/DeliveryNoteListPage'
import { OfferListPage } from './pages/offers/OfferListPage'
import { OfferFormPage } from './pages/offers/OfferFormPage'
import { OrderListPage } from './pages/orders/OrderListPage'
import { OrderFormPage } from './pages/orders/OrderFormPage'
import { SalesRepresentativeListPage } from './pages/sales-representatives/SalesRepresentativeListPage'
import { SalesRepresentativeFormPage } from './pages/sales-representatives/SalesRepresentativeFormPage'
import { CashBankAccountFormPage } from './pages/finance/CashBankAccountFormPage'
import { CashBankAccountListPage } from './pages/finance/CashBankAccountListPage'
import { PaymentFormPage } from './pages/finance/PaymentFormPage'
import { PaymentListPage } from './pages/finance/PaymentListPage'
import { CheckPortfolioPage } from './pages/finance/CheckPortfolioPage'
import { PlaceholderPage } from './pages/PlaceholderPage'
import { RequirePermission } from './hooks/usePermissions'
import { AuditLogListPage } from './pages/users/AuditLogListPage'
import { ForbiddenPage } from './pages/users/ForbiddenPage'
import { NotFoundPage } from './pages/users/NotFoundPage'
import { RoleListPage } from './pages/users/RoleListPage'
import { SecuritySettingsPage } from './pages/users/SecuritySettingsPage'
import { UserListPage } from './pages/users/UserListPage'
import { PosTerminalPage } from './pages/pos/PosTerminalPage'
import { ProductFormPage } from './pages/products/ProductFormPage'
import { ProductListPage } from './pages/products/ProductListPage'
import { PurchaseInvoiceFormPage } from './pages/purchase-invoices/PurchaseInvoiceFormPage'
import { BalanceSheetPage } from './pages/reports/BalanceSheetPage'
import { GeneralLedgerPage } from './pages/reports/GeneralLedgerPage'
import { IncomeStatementPage } from './pages/reports/IncomeStatementPage'
import { CurrentStockStatusPage } from './pages/inventory-reports/CurrentStockStatusPage'
import { ReorderAlertsPage } from './pages/inventory-reports/ReorderAlertsPage'
import { ConsignmentStockReportPage } from './pages/inventory-reports/ConsignmentStockReportPage'
import { ExpiringLotsPage } from './pages/inventory-reports/ExpiringLotsPage'
import { StockValuationPage } from './pages/inventory-reports/StockValuationPage'
import { StockCountingListPage } from './pages/inventory-counting/StockCountingListPage'
import { StockCountingScannerPage } from './pages/inventory-counting/StockCountingScannerPage'
import { StockCountingDiffAnalysisPage } from './pages/inventory-counting/StockCountingDiffAnalysisPage'
import { JournalBookPage } from './pages/reports/JournalBookPage'
import { TrialBalancePage } from './pages/reports/TrialBalancePage'
import { B2bSalesAnalysisPage } from './pages/reports/B2bSalesAnalysisPage'
import { AgingAnalysisPage } from './pages/reports/AgingAnalysisPage'
import { CashBankBalancesPage } from './pages/reports/CashBankBalancesPage'
import { PersonnelListPage } from './pages/hr/PersonnelListPage'
import { EmployeeFormPage } from './pages/hr/EmployeeFormPage'
import { LeaveRequestsPage } from './pages/hr/LeaveRequestsPage'
import { PayrollPage } from './pages/hr/PayrollPage'
import { PayrollPeriodDetailPage } from './pages/hr/PayrollPeriodDetailPage'
import { PayrollPayslipPage } from './pages/hr/PayrollPayslipPage'
import { PayrollAttendancePage } from './pages/hr/PayrollAttendancePage'
import { SeverancePage } from './pages/hr/SeverancePage'
import { GarnishmentsPage } from './pages/hr/GarnishmentsPage'
import { HrCostAnalysisPage } from './pages/hr/HrCostAnalysisPage'
import { DepartmentsPage } from './pages/hr/setup/DepartmentsPage'
import { TitlesPage } from './pages/hr/setup/TitlesPage'
import { EmploymentTypesPage } from './pages/hr/setup/EmploymentTypesPage'
import { LeaveTypesPage } from './pages/hr/setup/LeaveTypesPage'
import { LeaveTypeRulesPage } from './pages/hr/setup/LeaveTypeRulesPage'
import { PayrollParametersPage } from './pages/hr/setup/PayrollParametersPage'
import { PayrollItemDefinitionsPage } from './pages/hr/setup/PayrollItemDefinitionsPage'
import { PayrollAccountMappingsPage } from './pages/accounting/PayrollAccountMappingsPage'
import { ProfitLossStatementPage } from './pages/reports/ProfitLossStatementPage'
import { SupplierAgingAnalysisPage } from './pages/reports/SupplierAgingAnalysisPage'
import { SupplierPurchaseAnalysisPage } from './pages/reports/SupplierPurchaseAnalysisPage'
import { ReturnFormPage } from './pages/returns/ReturnFormPage'
import { ReturnListPage } from './pages/returns/ReturnListPage'
import { InvoiceListPage } from './pages/sales-invoices/InvoiceListPage'
import { SalesInvoiceFormPage } from './pages/sales-invoices/SalesInvoiceFormPage'
import { PurchaseInvoiceListPage } from './pages/purchase-invoices/PurchaseInvoiceListPage'
import { InboundEDocumentsPage } from './pages/purchases/InboundEDocumentsPage'
import { CategoryTreePage } from './pages/settings/CategoryTreePage'
import { ProductTypeListPage } from './pages/settings/ProductTypeListPage'
import { UnitListPage } from './pages/settings/UnitListPage'
import { PriceListsPage } from './pages/pricing/PriceListsPage'
import { PriceListDetailPage } from './pages/pricing/PriceListDetailPage'
import { AgreementsPage } from './pages/pricing/AgreementsPage'
import { AgreementDetailPage } from './pages/pricing/AgreementDetailPage'
import { CampaignsPage } from './pages/pricing/CampaignsPage'
import { CampaignFormPage } from './pages/pricing/CampaignFormPage'
import { PricingHistoryPage } from './pages/pricing/PricingHistoryPage'
import { CustomerGroupListPage } from './pages/settings/CustomerGroupListPage'
import { TaxOfficesPage } from './pages/accounting/setup/TaxOfficesPage'
import { CurrenciesPage } from './pages/accounting/setup/CurrenciesPage'
import { VatRatesPage } from './pages/accounting/setup/VatRatesPage'
import { InvoiceScenariosPage } from './pages/accounting/setup/InvoiceScenariosPage'
import { InvoiceTypesPage } from './pages/accounting/setup/InvoiceTypesPage'
import { PaymentTypesPage } from './pages/accounting/setup/PaymentTypesPage'
import { SpecialTaxDefinitionListPage } from './pages/accounting/SpecialTaxDefinitionListPage'
import { LegalRatesPage } from './pages/accounting/LegalRatesPage'
import { TaxReferencePage } from './pages/accounting/TaxReferencePage'
import { AccountMappingRuleListPage } from './pages/accounting/AccountMappingRuleListPage'
import { ProductAccountMappingsPage } from './pages/accounting/ProductAccountMappingsPage'
import { AccountRolesPage } from './pages/accounting/AccountRolesPage'
import { TaxAccountMappingsPage } from './pages/accounting/TaxAccountMappingsPage'
import { CashBankAccountMappingsPage } from './pages/accounting/CashBankAccountMappingsPage'
import { NumeratorListPage } from './pages/settings/NumeratorListPage'
import { WorkflowSettingsPage } from './pages/settings/WorkflowSettingsPage'
import { SystemControlPanelPage } from './pages/settings/SystemControlPanelPage'
import { EmailSettingsPage } from './pages/settings/EmailSettingsPage'
import { CompanyProfilePage } from './pages/settings/CompanyProfilePage'
import { CompanyProfileDocumentPage } from './pages/settings/CompanyProfileDocumentPage'
import { CompaniesPage } from './pages/settings/CompaniesPage'
import { IntegrationsSettingsPage } from './pages/settings/IntegrationsSettingsPage'
import { SmsSettingsPage } from './pages/settings/SmsSettingsPage'
import { SupplierGroupListPage } from './pages/settings/SupplierGroupListPage'
import { SupplierFormPage } from './pages/suppliers/SupplierFormPage'
import { SupplierListPage } from './pages/suppliers/SupplierListPage'
import { AccountingTransactionsPage } from './pages/transactions/AccountingTransactionsPage'
import { InventoryTransactionsPage } from './pages/transactions/InventoryTransactionsPage'
import { PurchaseTransactionsPage } from './pages/transactions/PurchaseTransactionsPage'
import { SalesTransactionsPage } from './pages/transactions/SalesTransactionsPage'
import { WarehouseFormPage } from './pages/warehouses/WarehouseFormPage'
import { WarehouseListPage } from './pages/warehouses/WarehouseListPage'
import { DriverListPage } from './pages/drivers/DriverListPage'
import { EdefterPage } from './pages/edefter/EdefterPage'
import { EdefterRuleVersionsPage } from './pages/edefter/EdefterRuleVersionsPage'
import { DashboardPage } from './pages/DashboardPage'

/** bkz. UI/UX Yeniden Tasarım Paketi madde 7 - eski /pricing/group-agreements/:id bağlantısını
 * id'yi koruyarak yeni birleşik /pricing/agreements/:id'ye yönlendirir (aynı commercial_agreements
 * tablosu, tek id uzayı). */
function GroupAgreementRedirect() {
  const { id } = useParams()
  return <Navigate to={`/pricing/agreements/${id}`} replace />
}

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
        {/* bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
            REFACTORING" bölüm 9.A - LoginPage.tsx ile AYNI, kimliksiz erişilebilir seviyede. */}
        <Route path="/accept-invite" element={<AcceptInvitePage />} />
        <Route
          path="/platform"
          element={
            <PlatformRoute>
              <PlatformLayout />
            </PlatformRoute>
          }
        >
          <Route index element={<PlatformDashboardPage />} />
          <Route path="companies" element={<CompaniesPage />} />
          <Route path="companies/new" element={<PlatformCompanyOnboardingPage />} />
          <Route path="companies/:id" element={<CompanyProfilePage />} />
          <Route path="companies/:id/manage" element={<PlatformCompanyManagePage />} />
          <Route path="users" element={<PlatformUsersPage />} />
          <Route path="plans" element={<PlatformPlansPage />} />
          <Route path="plans/new" element={<PlatformPlanFormPage />} />
          <Route path="plans/:code/edit" element={<PlatformPlanFormPage />} />
          <Route path="staff-roles" element={<PlatformStaffRolesPage />} />
          <Route path="roles" element={<PlatformRoleTemplatesPage />} />
          <Route path="announcements" element={<PlatformAnnouncementsPage />} />
          <Route path="audit" element={<PlatformAuditPage />} />
        </Route>
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route
          path="/"
          element={
            <ProtectedRoute>
              <AppLayout />
            </ProtectedRoute>
          }
        >
          <Route index element={<DashboardPage />} />
          <Route path="sales/customers" element={<CustomerListPage />} />
          <Route path="sales/customers/new" element={<CustomerFormPage />} />
          <Route path="sales/customers/:id/edit" element={<CustomerFormPage />} />
          {/* bkz. GÖREV bölüm 1-2 (madde 44) - eski Modal-tetikleyici rota, geriye donuk uyumluluk icin dogrudan /new'e yonlendirir. */}
          <Route path="sales/customers/form" element={<Navigate to="/sales/customers/new" replace />} />
          <Route path="inventory/products" element={<ProductListPage />} />
          <Route path="inventory/products/new" element={<ProductFormPage />} />
          <Route path="inventory/products/:id/edit" element={<ProductFormPage />} />
          <Route path="inventory/products/form" element={<Navigate to="/inventory/products/new" replace />} />
          {/* bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - GÖREV'in
              "/stock/counting/..." rotaları, STOK modülünün TÜM rotalarının "/inventory/..."
              önekini kullandığı YERLEŞİK ilkeyle uyarlandı (madde 73'teki AYNI kapsam kararı). */}
          {/* bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt - liste ekranı
              (sidebar'daki TEK giriş noktası) + id alan scanner/diff-analysis rotaları (madde
              87'nin id'siz, tek-kullanıcılı rotalarının yerini alır). */}
          <Route path="inventory/counting/list" element={<StockCountingListPage />} />
          <Route path="inventory/counting/scanner/:id" element={<StockCountingScannerPage />} />
          <Route path="inventory/counting/diff-analysis/:id" element={<StockCountingDiffAnalysisPage />} />
          <Route path="inventory/warehouses" element={<WarehouseListPage />} />
          {/* bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver
           * Management Architecture" master prompt bölüm 6.A - route GÖREV'in "/stock/
           * operations/drivers" yerine, kodun geri kalanıyla tutarlı olması için
           * "/inventory/drivers" olarak uyarlandı (bkz. MenuService.java'daki kapsam notu). */}
          <Route path="inventory/drivers" element={<DriverListPage />} />
          <Route path="inventory/warehouses/new" element={<WarehouseFormPage />} />
          <Route path="inventory/warehouses/:id/edit" element={<WarehouseFormPage />} />
          {/* bkz. PROGRESS madde 137 - Stok Açılış artık Merkezi Stok Fişleri Konsolunda (OPENING türü). */}
          <Route path="inventory/stock-opening" element={<Navigate to="/inventory/vouchers" replace />} />
          <Route path="sales/invoices/form" element={<SalesInvoiceFormPage />} />
          {/* bkz. test.md MINOR-07 - "yeni kayıt" route eki tutarlılığı (orders/campaigns `/new`). */}
          <Route path="sales/invoices/new" element={<Navigate to="/sales/invoices/form" replace />} />
          <Route path="sales/invoices" element={<InvoiceListPage />} />
          {/* bkz. PROGRESS madde 136 MODÜL 1 - Dönem Sonu Toplu Faturalama artık İrsaliye Listesi
              > İşlemler dropdown'ından açılan bir Drawer (bağımsız rota kaldırıldı). */}
          <Route path="sales/operations/bulk-invoicing" element={<Navigate to="/sales/delivery-notes" replace />} />
          <Route path="purchases/suppliers" element={<SupplierListPage />} />
          <Route path="purchases/suppliers/new" element={<SupplierFormPage />} />
          <Route path="purchases/suppliers/:id/edit" element={<SupplierFormPage />} />
          <Route path="purchases/suppliers/form" element={<Navigate to="/purchases/suppliers/new" replace />} />
          <Route path="purchases/invoices/form" element={<PurchaseInvoiceFormPage />} />
          <Route path="purchases/invoices/new" element={<Navigate to="/purchases/invoices/form" replace />} />
          <Route path="purchases/invoices" element={<PurchaseInvoiceListPage />} />
          {/* bkz. PROGRESS madde 156 - gelen e-Fatura/e-Arşiv/e-İrsaliye staging ekranı */}
          <Route path="purchases/inbound-edocuments" element={<InboundEDocumentsPage />} />
          <Route path="finance/accounts" element={<CashBankAccountListPage />} />
          <Route path="finance/accounts/form" element={<CashBankAccountFormPage />} />
          <Route path="finance/transactions/form" element={<PaymentFormPage />} />
          {/* bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 4 -
              bağımsız Çek/Senet sayfaları KALDIRILDI, Tahsilat/Ödeme modülüne birleştirildi (bkz.
              PaymentListPage.tsx/PaymentFormPage.tsx) - eski rotalar kırık link/yer imi bırakmasın
              diye buraya yönlendirilir. */}
          <Route path="finance/checks/form" element={<Navigate to="/finance/transactions/form" replace />} />
          <Route path="finance/checks" element={<Navigate to="/finance/transactions" replace />} />
          {/* bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master
              prompt bölüm 1 - eski /sales|purchases|inventory/transactions rotaları RAPORLAR
              akordiyonuna taşınmayı yansıtacak şekilde /reports/movements'a taşındı. */}
          <Route path="sales/reports/movements" element={<SalesTransactionsPage />} />
          <Route path="purchases/reports/movements" element={<PurchaseTransactionsPage />} />
          <Route path="inventory/reports/movements" element={<InventoryTransactionsPage />} />
          <Route path="finance/transactions" element={<PaymentListPage />} />
          <Route path="finance/check-portfolio" element={<CheckPortfolioPage />} />
          {/* bkz. "UI/UX Standardizasyonu" yönergesi madde F - Yemek Çeki 2 sayfaya bölündü. */}
          <Route path="finance/meal-tickets" element={<MealTicketProvidersPage />} />
          <Route path="finance/meal-tickets/providers/new" element={<MealTicketProviderFormPage />} />
          <Route path="finance/meal-tickets/providers/:id/edit" element={<MealTicketProviderFormPage />} />
          <Route path="finance/meal-tickets/reconciliation" element={<MealTicketReconciliationPage />} />
          <Route path="accounting/reports/transactions" element={<AccountingTransactionsPage />} />
          {/* bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR
           * EKRANININ EKLENMESİ" (madde 69) - eski, tekil "Satış Raporu" (/sales/reports,
           * SalesReportsPage.tsx + SalesReportController.java) TAMAMEN kaldırıldı; yerine
           * bağımsız "Raporlar" modülü altında 3 ayrı, kapsamlı rapor ekranı geldi. */}
          <Route path="reports/b2b-sales-analysis" element={<B2bSalesAnalysisPage />} />
          {/* bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 3 - Müşteri/
           * Tedarikçi Yaşlandırma raporları Satış/Satın Alma modüllerinden Finans modülüne
           * TAŞINDI; eski rotalar (bookmark/link uyumluluğu için) yeni rotaya YÖNLENDİRİR. */}
          <Route path="reports/aging-analysis" element={<Navigate to="/finance/reports/customer-aging" replace />} />
          {/* bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture"
           * master prompt bölüm 2 - eski "purchases/reports" (Satın Alma Raporları,
           * PurchaseReportsPage.tsx) rotası TAMAMEN kaldırıldı. */}
          <Route path="purchases/reports/supplier-aging" element={<Navigate to="/finance/reports/supplier-aging" replace />} />
          <Route path="purchases/reports/supplier-purchase-analysis" element={<SupplierPurchaseAnalysisPage />} />
          {/* bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK
           * ANALİZ & RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt - eski tek "/inventory/reports"
           * (InventoryReportsPage.tsx) TAMAMEN kaldırıldı, yerine 3 ayrı rapor rotası geldi. */}
          <Route path="inventory/reports/current-status" element={<CurrentStockStatusPage />} />
          <Route path="inventory/reports/reorder-alerts" element={<ReorderAlertsPage />} />
          {/* bkz. UI/UX yeniden tasarım paketi madde 1 - Konsinye Stok Durumu raporu. */}
          <Route path="inventory/reports/consignment-stock" element={<ConsignmentStockReportPage />} />
          {/* bkz. PROGRESS madde 139 - "Stok Hareket Logu" Stok Hareketleri'ne konsolide edildi (Bakiye kolonu taşındı). */}
          <Route path="inventory/reports/audit-trail" element={<Navigate to="/inventory/reports/movements" replace />} />
          <Route path="inventory/reports/expiring-lots" element={<ExpiringLotsPage />} />
          <Route path="inventory/reports/stock-valuation" element={<StockValuationPage />} />
          <Route path="inventory/reports/traceability" element={<TraceabilityMatrixPage />} />
          {/* bkz. PROGRESS madde 144/11 - toplu "Finans Raporlari" giriş sayfası kaldırıldı;
           * eski deep-link'ler Kasa & Banka Bakiye raporuna yönlendirilir. */}
          <Route path="finance/reports" element={<Navigate to="/finance/reports/cash-bank-balances" replace />} />
          {/* bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 3 - Müşteri/
           * Tedarikçi Yaşlandırma raporları buraya (Finans modülü) taşındı; sayfa bileşenlerinin
           * KENDİSİ (AgingAnalysisPage.tsx/SupplierAgingAnalysisPage.tsx) DEĞİŞMEDİ, yalnızca
           * rota + breadcrumb + KPI ikonları güncellendi (bkz. o dosyalardaki yorum). */}
          <Route path="finance/reports/customer-aging" element={<AgingAnalysisPage />} />
          <Route path="finance/reports/supplier-aging" element={<SupplierAgingAnalysisPage />} />
          <Route path="finance/reports/cash-bank-balances" element={<CashBankBalancesPage />} />
          <Route path="finance/reports/profit-loss-statement" element={<ProfitLossStatementPage />} />
          {/* bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU"
           * master prompt bölüm 1/4 - sıfırdan İK modülü rotaları. */}
          <Route path="hr/operations/employees" element={<PersonnelListPage />} />
          {/* bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master
              prompt bölüm 1 - Modal yerine tam sayfa rotalar (CustomerFormPage.tsx ile AYNI
              "new"/":id/edit" deseni). */}
          <Route path="hr/operations/employees/create" element={<EmployeeFormPage />} />
          <Route path="hr/operations/employees/:id/edit" element={<EmployeeFormPage />} />
          <Route path="hr/operations/leave-requests" element={<LeaveRequestsPage />} />
          <Route path="hr/operations/payroll" element={<PayrollPage />} />
          {/* bkz. İK Modülü Komple Ele Alış Faz 1 - Bordro Dönemleri (liste) + Dönem Detayı ayrımı. */}
          <Route path="hr/operations/payroll/:periodId" element={<PayrollPeriodDetailPage />} />
          <Route path="hr/operations/payroll/lines/:lineId/payslip" element={<PayrollPayslipPage />} />
          <Route path="hr/operations/attendance" element={<PayrollAttendancePage />} />
          <Route path="hr/operations/severance" element={<SeverancePage />} />
          <Route path="hr/operations/garnishments" element={<GarnishmentsPage />} />
          <Route path="hr/reports/cost-analysis" element={<HrCostAnalysisPage />} />
          {/* bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master
              prompt bölüm 1 - YENİ Kurulum alt-akordiyonu. */}
          <Route path="hr/setup/departments" element={<DepartmentsPage />} />
          <Route path="hr/setup/titles" element={<TitlesPage />} />
          <Route path="hr/setup/employment-types" element={<EmploymentTypesPage />} />
          <Route path="hr/setup/leave-types" element={<LeaveTypesPage />} />
          <Route path="hr/setup/leave-type-rules" element={<LeaveTypeRulesPage />} />
          <Route path="hr/setup/payroll-parameters" element={<PayrollParametersPage />} />
          <Route path="hr/setup/payroll-item-definitions" element={<PayrollItemDefinitionsPage />} />
          <Route path="accounting/setup/payroll-account-mappings" element={<PayrollAccountMappingsPage />} />
          <Route path="accounting/reports/trial-balance" element={<TrialBalancePage />} />
          <Route path="accounting/reports/balance-sheet" element={<BalanceSheetPage />} />
          <Route path="accounting/reports/income-statement" element={<IncomeStatementPage />} />
          <Route path="accounting/reports/ledger" element={<GeneralLedgerPage />} />
          <Route path="accounting/reports/journal-book" element={<JournalBookPage />} />
          <Route path="accounting/chart-of-accounts" element={<ChartOfAccountsPage />} />
          <Route path="accounting/journal-entries" element={<JournalEntryListPage />} />
          <Route path="accounting/journal-entries/create" element={<JournalEntryCreatePage />} />
          <Route path="accounting/journal-entries/view/:id" element={<JournalEntryDetailPage />} />
          <Route path="accounting/fiscal-years" element={<FiscalYearListPage />} />
          {/* bkz. PROGRESS madde 128 - e-Defter Listesi, Genel Muhasebe > İşlemler
           * (eski bağımsız "/e-transformation/e-defter" rotası taşındı). */}
          <Route path="accounting/operations/e-defter" element={<EdefterPage />} />
          <Route path="accounting/setup/edefter-rules" element={<EdefterRuleVersionsPage />} />
          <Route path="accounting/operations/fx-revaluation" element={<FxRevaluationPage />} />
          <Route path="accounting/operations/fixed-assets" element={<FixedAssetsPage />} />
          <Route path="accounting/operations/period-end-close" element={<PeriodEndClosePage />} />
          <Route path="accounting/operations/note-rediscount" element={<NoteRediscountPage />} />
          <Route path="accounting/reports/sub-ledger-reconciliation" element={<SubLedgerReconciliationPage />} />
          <Route path="accounting/reports/tax-declarations" element={<TaxDeclarationsPage />} />
          <Route path="accounting/operations/professional-receipts" element={<ProfessionalReceiptsPage />} />
          {/* bkz. PROGRESS madde 140 - makbuz girişi tam sayfa (Yevmiye Fişi standardı). */}
          <Route path="accounting/operations/professional-receipts/new" element={<ProfessionalReceiptFormPage />} />
          <Route path="accounting/operations/professional-receipts/edit/:id" element={<ProfessionalReceiptFormPage />} />
          <Route path="settings/payment-terms" element={<PaymentTermsPage />} />
          <Route path="storefront/storefronts" element={<StorefrontsPage />} />
          <Route path="storefront/products" element={<StorefrontProductsPage />} />
          <Route path="storefront/content" element={<StorefrontContentPage />} />
          <Route path="storefront/requests" element={<StorefrontRequestsPage />} />
          <Route path="finance/transfer-matching" element={<TransferMatchingPage />} />
          <Route path="finance/cheque-review" element={<ChequeReviewPage />} />
          <Route path="storefront/applications" element={<DealerApplicationsPage />} />
          <Route path="storefront/accounts" element={<StorefrontAccountsPage />} />
          <Route path="settings/exchange-rates" element={<ExchangeRatesPage />} />
          <Route path="settings/document-templates" element={<DocumentTemplatesPage />} />
          {/* bkz. PROGRESS madde 157 - RFQ konsolu KALDIRILDI; bağımsız Satınalma Talepleri (İç Talep). */}
          <Route path="purchases/requisitions" element={<PurchaseRequisitionListPage />} />
          <Route path="purchases/requisitions/new" element={<PurchaseRequisitionFormPage />} />
          <Route path="purchases/requisitions/:id" element={<PurchaseRequisitionFormPage />} />
          <Route path="purchases/requests-and-offers" element={<Navigate to="/purchases/requisitions" replace />} />
          {/* bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine). */}
          <Route path="inventory/vouchers" element={<StockVouchersPage />} />
          {/* bkz. PROGRESS madde 138 - fiş girişi modal DEĞİL, Yevmiye Fişi standardında tam sayfa. */}
          <Route path="inventory/vouchers/new" element={<StockVoucherFormPage />} />
          <Route path="inventory/vouchers/edit/:id" element={<StockVoucherFormPage />} />
          <Route path="inventory/consignment" element={<Navigate to="/inventory/vouchers" replace />} />
          {/* bkz. PROGRESS madde 173 - "Konsinye Sat": müşteride bekleyen konsinye malının
              faturalaşması, depo stoğunu ikinci kez düşürmeden. */}
          <Route path="inventory/consignment-settlement" element={<ConsignmentSettlementPage direction="OUT" />} />
          {/* bkz. PROGRESS madde 194 - "Konsinye Al": tedarikçi konsinyesinin (CONSIGNMENT/Giriş
              ile fiilen depoya alınmış mal) faturalaşması - madde 173'ün simetriği, AYNI component. */}
          <Route path="inventory/consignment-settlement-purchase" element={<ConsignmentSettlementPage direction="IN" />} />
          <Route path="inventory/scrap" element={<Navigate to="/inventory/vouchers" replace />} />
          <Route path="inventory/warehouse-locations" element={<WarehouseLocationsPage />} />
          {/* bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi) FAZ 2 - Mal Kabul. */}
          <Route path="wms/inbound" element={<WmsInboundListPage />} />
          <Route path="wms/inbound/process/:id" element={<WmsInboundProcessPage />} />
          {/* bkz. PROGRESS madde 141 - WMS FAZ 3 - Sevkiyat. */}
          <Route path="wms/outbound" element={<WmsOutboundListPage />} />
          <Route path="wms/picking/:id" element={<WmsPickingPage />} />
          <Route path="wms/picking/wave/:waveId" element={<WmsPickingPage />} />
          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 10 - Lokasyon Yerleştirme artık İKİ SEVİYELİ
              (liste→detay, Mal Kabul ile AYNI desen): /wms/putaway başlık listesi, /wms/putaway/:headerId
              o başlığın kalem listesi (barkod okutmalı atama modalı açar). */}
          <Route path="wms/putaway" element={<WmsPutawayListPage />} />
          <Route path="wms/putaway/:headerId" element={<WmsPutawayPage />} />
          {/* bkz. PROGRESS madde 141 - WMS FAZ 5 - Raporlar. */}
          <Route path="wms/reports/capacity" element={<WmsCapacityReportPage />} />
          <Route path="wms/reports/location-inventory" element={<WmsLocationInventoryReportPage />} />
          {/* bkz. PROGRESS madde 136 MODÜL 1 - POS Operasyon & Kasa Yönetimi Konsolu (3 sekme). */}
          <Route path="sales/pos-operations" element={<PosOperationsConsolePage />} />
          <Route path="pos/shifts" element={<Navigate to="/sales/pos-operations" replace />} />
          <Route path="pos/okc" element={<Navigate to="/sales/pos-operations" replace />} />
          {/* bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi (SATIŞ > TANIMLAMALAR). */}
          <Route path="sales/representatives" element={<SalesRepresentativeListPage />} />
          <Route path="sales/representatives/new" element={<SalesRepresentativeFormPage />} />
          <Route path="sales/representatives/:id/edit" element={<SalesRepresentativeFormPage />} />
          {/* bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) - Teklif -> Sipariş ->
           * İrsaliye -> Fatura zinciri. `direction` prop deseni (DeliveryNoteFormPage ile AYNI). */}
          <Route path="sales/offers" element={<OfferListPage kind="SALES" />} />
          <Route path="sales/offers/new" element={<OfferFormPage kind="SALES" />} />
          <Route path="sales/offers/:id" element={<OfferFormPage kind="SALES" />} />
          <Route path="sales/offers/:id/edit" element={<OfferFormPage kind="SALES" />} />
          <Route path="sales/orders" element={<OrderListPage kind="SALES" />} />
          <Route path="sales/orders/new" element={<OrderFormPage kind="SALES" />} />
          <Route path="sales/orders/:id" element={<OrderFormPage kind="SALES" />} />
          <Route path="sales/orders/:id/edit" element={<OrderFormPage kind="SALES" />} />
          {/* bkz. PROGRESS madde 157 - Tedarikçi Teklifleri (purchase offers) TAMAMEN KALDIRILDI. */}
          <Route path="purchases/offers" element={<Navigate to="/purchases/requisitions" replace />} />
          <Route path="purchases/offers/*" element={<Navigate to="/purchases/requisitions" replace />} />
          <Route path="purchases/orders" element={<OrderListPage kind="PURCHASE" />} />
          <Route path="purchases/orders/new" element={<OrderFormPage kind="PURCHASE" />} />
          <Route path="purchases/orders/:id" element={<OrderFormPage kind="PURCHASE" />} />
          <Route path="purchases/orders/:id/edit" element={<OrderFormPage kind="PURCHASE" />} />
          <Route path="sales/delivery-notes/form" element={<DeliveryNoteFormPage direction="SALES" />} />
          <Route path="sales/delivery-notes/new" element={<Navigate to="/sales/delivery-notes/form" replace />} />
          <Route path="sales/delivery-notes" element={<DeliveryNoteListPage direction="SALES" />} />
          <Route path="purchases/delivery-notes/form" element={<DeliveryNoteFormPage direction="PURCHASE" />} />
          <Route path="purchases/delivery-notes" element={<DeliveryNoteListPage direction="PURCHASE" />} />
          {/* bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 4 (madde 77) -
           * madde 76'da eklenen bağımsız İadeler LİSTESİ route'ları kaldırıldı; iadeler artık
           * Fatura Listesi içinde "Fatura Tipi = İade" olarak görünür. Oluşturma formu route'ları
           * ("İade Et" butonu tarafından kullanılır) AYNEN korunur. */}
          <Route path="sales/returns" element={<ReturnListPage direction="SALES" />} />
          <Route path="purchases/returns" element={<ReturnListPage direction="PURCHASE" />} />
          <Route path="sales/returns/form" element={<ReturnFormPage direction="SALES" />} />
          <Route path="purchases/returns/form" element={<ReturnFormPage direction="PURCHASE" />} />
          <Route path="sales/settings/customer-groups" element={<CustomerGroupListPage />} />
          <Route path="purchases/settings/supplier-groups" element={<SupplierGroupListPage />} />
          <Route path="inventory/settings/categories" element={<CategoryTreePage />} />
          <Route path="inventory/settings/product-types" element={<ProductTypeListPage />} />
          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama". */}
          <Route path="inventory/settings/units" element={<UnitListPage />} />
          {/* bkz. PROGRESS madde 126 - Fiyat ve Anlaşma Yönetimi (FAZ 4). */}
          <Route path="pricing/price-lists" element={<PriceListsPage />} />
          <Route path="pricing/price-lists/new" element={<PriceListDetailPage />} />
          <Route path="pricing/price-lists/:id" element={<PriceListDetailPage />} />
          <Route path="pricing/agreements" element={<AgreementsPage />} />
          <Route path="pricing/agreements/new" element={<AgreementDetailPage />} />
          <Route path="pricing/agreements/:id" element={<AgreementDetailPage />} />
          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 7 - Grup Bazlı Anlaşmalar artık ayrı bir ekran
              değil, "Cari Anlaşmalar" formunun kendi içindeki "Cari Türü" seçimiyle kapsanıyor; eski
              route'lar eski bağlantı/yer imlerini kırmamak için yönlendirilir. */}
          <Route path="pricing/group-agreements" element={<Navigate to="/pricing/agreements" replace />} />
          <Route path="pricing/group-agreements/new" element={<Navigate to="/pricing/agreements/new" replace />} />
          <Route path="pricing/group-agreements/:id" element={<GroupAgreementRedirect />} />
          {/* bkz. PROGRESS madde 143 - Kampanya (additive "Fiyat ve İndirimler" katmanı). */}
          <Route path="pricing/campaigns" element={<CampaignsPage />} />
          <Route path="pricing/campaigns/new" element={<CampaignFormPage />} />
          <Route path="pricing/campaigns/:id" element={<CampaignFormPage />} />
          <Route path="pricing/history" element={<PricingHistoryPage />} />
          {/* bkz. "SİSTEM KONTROL PANELİ" VE MERKEZİ İŞ KURALLARI MİMARİSİ (PHASE 2)" master
              promptu bölüm 1 - eski `SettingsPage.tsx`nin (system_parameters "Genel Ayarlar" +
              field_definitions "Alan Ayarlari") 6 ayrı modül rotası SİLİNMEDİ, tek bir
              `/system/control-panel`e YÖNLENDİRİLDİ (bkz. madde 80'deki AYNI <Navigate replace>
              deseni) - yeni sayfa (SystemControlPanelPage.tsx) HER İKİ işlevi de (sekme bazlı)
              tek ekranda birleştirir, hiçbir işlev kaybı YOK. */}
          <Route path="sales/settings" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="purchases/settings" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="inventory/settings" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="finance/settings" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="accounting/settings" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="settings/system" element={<Navigate to="/system/control-panel" replace />} />
          <Route path="system/control-panel" element={<SystemControlPanelPage />} />
          {/* bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ
              SYSTEM REFACTORING" bölüm 9.B "UI Directives" - `<RequirePermission>` (bkz.
              hooks/usePermissions.tsx) yetkisiz erişimde `/403-forbidden`e yönlendirir; backend
              tarafında AYRICA `PermissionService.requireAdminOrManager` ile ZORUNLU kılınır
              (bkz. UserController/RoleController/AuditLogController) - bu istemci-taraflı guard
              yalnızca UX kolaylığıdır, gerçek yetkilendirme sunucuda yapılır. */}
          <Route
            path="users"
            element={
              <RequirePermission permission="USERS.LIST">
                <UserListPage />
              </RequirePermission>
            }
          />
          <Route
            path="roles"
            element={
              <RequirePermission permission="USERS.ROLES">
                <RoleListPage />
              </RequirePermission>
            }
          />
          <Route
            path="security-settings"
            element={
              <RequirePermission permission="USERS.SECURITY_SETTINGS">
                <SecuritySettingsPage />
              </RequirePermission>
            }
          />
          <Route
            path="audit-logs"
            element={
              <RequirePermission permission="USERS.AUDIT_LOGS">
                <AuditLogListPage />
              </RequirePermission>
            }
          />
          <Route path="403-forbidden" element={<ForbiddenPage />} />
          {/* bkz. kullanicinin E-Donusum master promptu bolum 2 - "Sistem Modulu Altina...
              Entegrasyonlar" yeni yonetim sayfasi (E_INTEGRATION_* parametreleri, V66). */}
          <Route path="system/integrations" element={<IntegrationsSettingsPage />} />
          {/* bkz. madde 159 (kullanıcı direktifi) - Çoklu Şirket FAZ 1: Şirket Profili artık
              düzenlenebilir (V42'de kapsam dışı bırakılmıştı - bkz. CompanyController). */}
          <Route path="system/company-profile" element={<CompanyProfileDocumentPage />} />
          {/* bkz. madde 159 (kullanıcı direktifi) - Çoklu Şirket FAZ 2. Kasıtlı olarak
              MenuService.java/sidebar'da DEĞİL - CompanyProfilePage.tsx'teki koşullu
              bağlantıdan (yalnızca isPlatformAdmin) ulaşılır. */}
          {/* bkz. kullanicinin "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ" talimati
              bolum 3 - "Sistem" basligi altina E-Mail (SMTP)/SMS ayarlari yonetim sayfalari
              (V68, system_parameters). `system/integrations` ile AYNI, RequirePermission
              SARMALAYICISIZ desen (menude zaten adminManagerOnly ile korunuyor - bkz.
              MenuService.java). */}
          <Route path="system/email-settings" element={<EmailSettingsPage />} />
          <Route path="system/sms-settings" element={<SmsSettingsPage />} />
          {/* bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN
              KALDIRILMASI" master prompt bölüm 2.3 - eski "Sistem Tanımlamaları > Finans &
              Vergi Tanımları"/"Fatura & Satış Tanımları" (sekmeli) sayfaları TAMAMEN kaldırıldı
              (bkz. GÖREV bölüm 1); eski rotalar buraya - yeni Muhasebe > Kurulum alt
              sayfalarının İLKİNE - yönlendirilir (madde 80'deki "/reports/aging-analysis" ile
              AYNI <Navigate replace> deseni). */}
          <Route path="settings/finance-parameters" element={<Navigate to="/accounting/setup/tax-offices" replace />} />
          <Route path="settings/invoicing-parameters" element={<Navigate to="/accounting/setup/invoice-scenarios" replace />} />
          <Route path="accounting/setup/tax-offices" element={<TaxOfficesPage />} />
          <Route path="accounting/setup/currencies" element={<CurrenciesPage />} />
          <Route path="accounting/setup/vat-rates" element={<VatRatesPage />} />
          <Route path="accounting/setup/invoice-scenarios" element={<InvoiceScenariosPage />} />
          <Route path="accounting/setup/invoice-types" element={<InvoiceTypesPage />} />
          <Route path="accounting/setup/payment-types" element={<PaymentTypesPage />} />
          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi". */}
          <Route path="accounting/setup/special-taxes" element={<SpecialTaxDefinitionListPage />} />
          <Route path="accounting/setup/legal-rates" element={<LegalRatesPage />} />
          <Route path="accounting/setup/tax-reference" element={<TaxReferencePage />} />
          <Route path="accounting/setup/account-mappings" element={<AccountMappingRuleListPage />} />
          {/* bkz. "Hesap Eşleştirme Kuralları" Faz 3 (Bölüm C) - domain-bazlı bağlantı sayfaları. */}
          <Route path="accounting/setup/tax-account-mappings" element={<TaxAccountMappingsPage />} />
          <Route path="accounting/setup/cash-bank-account-mappings" element={<CashBankAccountMappingsPage />} />
          {/* bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Ürün/Ürün Kategorisi × 600/621/153). */}
          <Route path="accounting/setup/product-account-mappings" element={<ProductAccountMappingsPage />} />
          <Route path="accounting/setup/account-roles" element={<AccountRolesPage />} />
          <Route path="settings/numerators" element={<NumeratorListPage />} />
          <Route path="settings/workflows" element={<WorkflowSettingsPage />} />
          {/* bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master
              prompt - eski tekil `/sales/pos` (basit "sepeti doğrudan faturaya çevir" prototipi,
              PosPage.tsx) bu iki ekranla DEĞİŞTİRİLDİ (bkz. PROGRESS.md madde 91). */}
          <Route path="sales/pos/terminal" element={<PosTerminalPage />} />
          <Route path="sales/pos/receipts" element={<Navigate to="/sales/pos-operations" replace />} />
          {/* bkz. PROGRESS madde 241 FAZ 5 - "Yevmiye Otomasyonu" (posting-rules) sayfası
              SİLİNDİ: dinamik yevmiye motoru artık Hesap Bağlantısı ekranlarını kullanıyor,
              ayrı bir kural tanımlama ekranına gerek kalmadı - eski yer imleri buraya yönlenir. */}
          <Route path="accounting/posting-rules" element={<Navigate to="/accounting/setup/account-mappings" replace />} />
          <Route path="soon/*" element={<PlaceholderPage />} />
          {/* bkz. PROGRESS madde 130 (test.md OBS-L-003) - tanımsız her yol için 404 sayfası
              (AppLayout içinde: sidebar korunur). Eskiden boş ekran veriyordu. */}
          <Route path="*" element={<NotFoundPage />} />
        </Route>
        {/* korumalı ağacın DIŞINDaki (login/invite vb. ile aynı seviye) tanımsız yollar */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AuthProvider>
  )
}

export default App
