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
  { screenKey: 'sales.customers.form', screenLabel: 'Musteri Tanimlama', module: 'SALES' },
  { screenKey: 'sales.customers.list', screenLabel: 'Musteri Listesi', module: 'SALES' },
  { screenKey: 'sales.invoices.form', screenLabel: 'Satis Faturasi', module: 'SALES' },
  { screenKey: 'sales.delivery_notes.form', screenLabel: 'Irsaliye Olusturma (Satis)', module: 'SALES' },
  { screenKey: 'sales.vehicles.form', screenLabel: 'Arac/Rota Tanimlama', module: 'SALES' },
  { screenKey: 'sales.van_sales.form', screenLabel: 'Sicak Satis', module: 'SALES' },
  { screenKey: 'sales.returns.form', screenLabel: 'Iade Olusturma (Satis)', module: 'SALES' },
  { screenKey: 'purchases.suppliers.form', screenLabel: 'Tedarikci Tanimlama', module: 'PURCHASE' },
  { screenKey: 'purchases.suppliers.list', screenLabel: 'Tedarikci Listesi', module: 'PURCHASE' },
  { screenKey: 'purchases.invoices.form', screenLabel: 'Satin Alma Faturasi', module: 'PURCHASE' },
  { screenKey: 'purchases.delivery_notes.form', screenLabel: 'Gelen Irsaliye Kaydi', module: 'PURCHASE' },
  { screenKey: 'purchases.returns.form', screenLabel: 'Iade Olusturma (Satin Alma)', module: 'PURCHASE' },
  { screenKey: 'inventory.products.form', screenLabel: 'Urun Karti Tanimlama', module: 'INVENTORY' },
  { screenKey: 'inventory.products.list', screenLabel: 'Stok/Urun Listesi', module: 'INVENTORY' },
  { screenKey: 'finance.accounts.form', screenLabel: 'Kasa/Banka Kart Tanimlama', module: 'FINANCE' },
  { screenKey: 'finance.transactions.form', screenLabel: 'Tahsilat/Odeme Girisi', module: 'FINANCE' },
  { screenKey: 'finance.checks.form', screenLabel: 'Cek/Senet Kaydi', module: 'FINANCE' },
  { screenKey: 'accounting.journal_entries.form', screenLabel: 'Yevmiye Fisi Olusturma', module: 'ACCOUNTING' },
]

export const screensForModule = (module: string): ScreenInfo[] => SCREEN_REGISTRY.filter((s) => s.module === module)
