import type { CashBankAccount, Customer, Driver, Product, SalesRepresentative, Supplier, Warehouse } from '../api/types'
import type { LookupColumn } from './LookupField'

/** bkz. PROGRESS madde 234 - proje konvansiyonu (paylaşılan bir money util YOK, her dosya
 * kendi local const'unu tutuyor - `JournalEntryAccountsCell.tsx`/`RelatedDocumentsDrawer.tsx`
 * ile AYNI desen). */
const money = (n?: number | null) => (n == null ? '-' : n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }))

/** bkz. `WarehouseListPage.tsx`/`WarehouseFormPage.tsx`'teki AYNI harita - proje genelinde
 * paylaşılmıyor (her dosya kendi kopyasını tutuyor), burada da AYNI konvansiyon. */
const WAREHOUSE_TYPE_LABELS: Record<string, string> = {
  FIXED: 'Ana Depo / Merkez Depo',
  VEHICLE: 'Saha / Araç Deposu',
  TRANSIT: 'Transit / Sevk Deposu',
  SCRAP: 'Hurda / Zayi Deposu',
  CONSIGNMENT: 'Konsinye Deposu',
}

/** bkz. `CashBankAccountListPage.tsx`/`CashBankAccountMappingsPage.tsx`'teki AYNI harita. */
const ACCOUNT_TYPE_LABELS: Record<string, string> = { KASA: 'Kasa', BANKA: 'Banka', POS: 'POS' }

/** bkz. PROGRESS madde 234 onaylanan kolon planı - Cari (Müşteri/Tedarikçi) 4 kolon: Cari
 * Kodu · Ünvan · VKN/TCKN · Bakiye. Customer/Supplier'ın kod alanı adı farklı olsa da
 * (`customerCode`/`supplierCode`) diğer 3 alan ortak - TEK fonksiyon hem salt Customer/
 * Supplier hem karışık `(Customer|Supplier)[]` (Sipariş/Teklif/Tahsilat-Ödeme'nin "parties"
 * dizisi) ekranlarında kullanılabilir. */
export function partyLookupColumns<T extends { customerCode?: string; supplierCode?: string; companyName: string; taxNumber?: string; balance?: number }>(): LookupColumn<T>[] {
  return [
    { header: 'Cari Kodu', render: (p) => p.customerCode ?? p.supplierCode ?? '-', width: '110px' },
    { header: 'Ünvan', render: (p) => p.companyName, width: '1fr' },
    { header: 'VKN/TCKN', render: (p) => p.taxNumber ?? '-', width: '110px' },
    { header: 'Bakiye', render: (p) => money(p.balance), width: '110px', align: 'right' },
  ]
}

export function partyDisplayLabel(p: { customerCode?: string; supplierCode?: string; companyName: string }): string {
  const code = p.customerCode ?? p.supplierCode
  return code ? `${code} - ${p.companyName}` : p.companyName
}

export function partySearchText(p: { customerCode?: string; supplierCode?: string; companyName: string; taxNumber?: string }): string {
  return [p.customerCode, p.supplierCode, p.companyName, p.taxNumber].filter(Boolean).join(' ')
}

/** Somut Customer/Supplier tipleri için hazır kolon dizileri (generic çağrıda tip çıkarımı
 * bazı call site'larda garip davranabildiğinden, iki somut export de ayrıca sunulur). */
export const customerLookupColumns: LookupColumn<Customer>[] = partyLookupColumns<Customer>()
export const supplierLookupColumns: LookupColumn<Supplier>[] = partyLookupColumns<Supplier>()

/** bkz. PROGRESS madde 234 onaylanan kolon planı - Ürün/Stok 3 kolon: Stok Kodu · Ürün Adı ·
 * Birim. Birim Fiyat BİLİNÇLİ OLARAK YOK - kullanıcı açıkça hariç tuttu. */
export const productLookupColumns: LookupColumn<Product>[] = [
  { header: 'Stok Kodu', render: (p) => p.stockCode ?? '-', width: '110px' },
  { header: 'Ürün Adı', render: (p) => p.productName, width: '1fr' },
  { header: 'Birim', render: (p) => p.unitSymbol ?? p.unit ?? '-', width: '70px' },
]

export function productDisplayLabel(p: Product): string {
  return p.stockCode ? `${p.stockCode} - ${p.productName}` : p.productName
}

export function productSearchText(p: Product): string {
  return [p.stockCode, p.productName].filter(Boolean).join(' ')
}

/** bkz. PROGRESS madde 234 onaylanan kolon planı - Depo 3 kolon: Depo Kodu · Depo Adı · Tip. */
export const warehouseLookupColumns: LookupColumn<Warehouse>[] = [
  { header: 'Depo Kodu', render: (w) => w.warehouseCode ?? '-', width: '90px' },
  { header: 'Depo Adı', render: (w) => w.warehouseName, width: '1fr' },
  { header: 'Tip', render: (w) => WAREHOUSE_TYPE_LABELS[w.warehouseType ?? ''] ?? w.warehouseType ?? '-', width: '160px' },
]

export function warehouseDisplayLabel(w: Warehouse): string {
  return w.warehouseCode ? `${w.warehouseCode} - ${w.warehouseName}` : w.warehouseName
}

export function warehouseSearchText(w: Warehouse): string {
  return [w.warehouseCode, w.warehouseName, WAREHOUSE_TYPE_LABELS[w.warehouseType ?? '']].filter(Boolean).join(' ')
}

/** bkz. PROGRESS madde 234 onaylanan kolon planı - Kasa/Banka/POS 3 kolon: Hesap Adı · Tip ·
 * Bakiye (para birimiyle). */
export const cashBankAccountLookupColumns: LookupColumn<CashBankAccount>[] = [
  { header: 'Hesap Adı', render: (a) => a.accountName, width: '1fr' },
  { header: 'Tip', render: (a) => ACCOUNT_TYPE_LABELS[a.accountType ?? ''] ?? a.accountType ?? '-', width: '70px' },
  { header: 'Bakiye', render: (a) => `${money(a.currentBalance)} ${a.currency ?? ''}`, width: '140px', align: 'right' },
]

export function cashBankAccountDisplayLabel(a: CashBankAccount): string {
  return a.accountName
}

export function cashBankAccountSearchText(a: CashBankAccount): string {
  return [a.accountName, ACCOUNT_TYPE_LABELS[a.accountType ?? ''], a.bankName].filter(Boolean).join(' ')
}

/** bkz. UI Standardizasyon turu - Plasiyer/Satış Temsilcisi 3 kolon: ID (ham DB id) · Ad Soyad ·
 * Bölge - kullanıcı onayıyla ayrı bir "Plasiyer Kodu" kolonu İSTENMEDİ, ham id yeterli. */
export const salesRepresentativeLookupColumns: LookupColumn<SalesRepresentative>[] = [
  { header: 'ID', render: (r) => (r.id != null ? `#${r.id}` : '-'), width: '70px' },
  { header: 'Ad Soyad', render: (r) => salesRepDisplayLabel(r), width: '1fr' },
  { header: 'Bölge', render: (r) => r.region ?? '-', width: '140px' },
]

export function salesRepDisplayLabel(r: SalesRepresentative): string {
  return r.fullName ?? `${r.firstName ?? ''} ${r.lastName ?? ''}`.trim()
}

export function salesRepSearchText(r: SalesRepresentative): string {
  return [String(r.id ?? ''), salesRepDisplayLabel(r), r.code, r.region].filter(Boolean).join(' ')
}

/** bkz. UI Standardizasyon turu - Şoför 4 kolon: Ad Soyad · Araç Plakası · Firması · TCKN/VKN. */
export const driverLookupColumns: LookupColumn<Driver>[] = [
  { header: 'Ad Soyad', render: (d) => d.driverFullName, width: '1fr' },
  { header: 'Araç Plakası', render: (d) => d.defaultPlate ?? '-', width: '110px' },
  { header: 'Firması', render: (d) => d.carrierTitle ?? '-', width: '1fr' },
  { header: 'TCKN/VKN', render: (d) => d.carrierTaxOrNationalId ?? '-', width: '110px' },
]

export function driverDisplayLabel(d: Driver): string {
  return d.driverFullName
}

export function driverSearchText(d: Driver): string {
  return [d.driverFullName, d.defaultPlate, d.carrierTitle, d.carrierTaxOrNationalId].filter(Boolean).join(' ')
}
