/**
 * bkz. serp-spec.md SS4.1 (Ekran-Alan Esleme Tablosu) + SS4.1/C ek karari
 * (Liste ekranlari: sales.customers.list / purchases.suppliers.list /
 * inventory.products.list). Backend'deki ScreenRegistry.java ile birebir
 * ayni liste - "Ekran" dropdown'unu doldurmak icin kullanilir.
 */
export interface ScreenInfo {
  screenKey: string
  screenLabel: string
  module: string
}

export const SCREEN_REGISTRY: ScreenInfo[] = [
  { screenKey: 'sales.customers.form', screenLabel: 'Müşteri Tanımlama', module: 'SALES' },
  { screenKey: 'sales.customers.list', screenLabel: 'Müşteri Listesi', module: 'SALES' },
  { screenKey: 'sales.invoices.form', screenLabel: 'Satış Faturası', module: 'SALES' },
  { screenKey: 'sales.delivery_notes.form', screenLabel: 'İrsaliye Oluşturma (Satış)', module: 'SALES' },
  { screenKey: 'sales.vehicles.form', screenLabel: 'Araç/Rota Tanımlama', module: 'SALES' },
  { screenKey: 'sales.van_sales.form', screenLabel: 'Sıcak Satış', module: 'SALES' },
  { screenKey: 'sales.returns.form', screenLabel: 'İade Oluşturma (Satış)', module: 'SALES' },
  { screenKey: 'purchases.suppliers.form', screenLabel: 'Tedarikçi Tanımlama', module: 'PURCHASE' },
  { screenKey: 'purchases.suppliers.list', screenLabel: 'Tedarikçi Listesi', module: 'PURCHASE' },
  { screenKey: 'purchases.invoices.form', screenLabel: 'Satın Alma Faturası', module: 'PURCHASE' },
  { screenKey: 'purchases.delivery_notes.form', screenLabel: 'Gelen İrsaliye Kaydı', module: 'PURCHASE' },
  { screenKey: 'purchases.returns.form', screenLabel: 'İade Oluşturma (Satın Alma)', module: 'PURCHASE' },
  { screenKey: 'inventory.products.form', screenLabel: 'Ürün Kartı Tanımlama', module: 'INVENTORY' },
  { screenKey: 'inventory.products.list', screenLabel: 'Stok/Ürün Listesi', module: 'INVENTORY' },
  { screenKey: 'finance.accounts.form', screenLabel: 'Kasa/Banka Kart Tanımlama', module: 'FINANCE' },
  { screenKey: 'finance.transactions.form', screenLabel: 'Tahsilat/Ödeme Girişi', module: 'FINANCE' },
  { screenKey: 'finance.checks.form', screenLabel: 'Çek/Senet Kaydı', module: 'FINANCE' },
  { screenKey: 'accounting.journal_entries.form', screenLabel: 'Yevmiye Fişi Oluşturma', module: 'ACCOUNTING' },
]

export const screensForModule = (module: string): ScreenInfo[] => SCREEN_REGISTRY.filter((s) => s.module === module)
