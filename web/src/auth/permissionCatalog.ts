/**
 * bkz. PROGRESS madde 115 (Full RBAC) - İstemci yetkilendirmesinin TEK KAYNAĞI (declarative
 * izin ağacı). `<PermissionGuard permission="KEY">` ve `RequirePermission` bu anahtarları
 * kullanır; admin girişinde `syncPermissionCatalog()` bu ağacı `POST /api/permissions/sync`
 * ile backend `permissions` tablosuna upsert eder (auto-registration - yeni bir anahtar
 * eklemek için buraya bir satır yazmak YETERLİDİR, kod dışı hiçbir işlem gerekmez).
 *
 * <p>Mevcut (V67) PAGE/MODULE anahtarları AYNEN korunur (çoğul: `SALES.INVOICES` vb.) -
 * eski `role_permissions` grant'ları bozulmaz; bu katalog yalnızca ALTINA buton düğümleri
 * ekler (`SALES.INVOICES.CREATE` vb.). Eski `BTN_*` düğümleri de listede tutulur (orphan
 * kalmasınlar) ama frontend artık namespace'li yeni anahtarları kontrol eder.
 */
export type PermissionLevel = 'MODULE' | 'PAGE' | 'TAB' | 'BUTTON'

export interface PermissionCatalogNode {
  key: string
  label: string
  module: string
  level: PermissionLevel
  parentKey?: string
  sortOrder?: number
}

const MODULES: { key: string; label: string }[] = [
  { key: 'SALES', label: 'Satış & Pazarlama' },
  { key: 'PURCHASE', label: 'Satın Alma' },
  { key: 'INVENTORY', label: 'Stok & Depo' },
  // bkz. PROGRESS madde 126 - Fiyat ve Anlaşma Yönetimi (Pricing & Contract Engine).
  { key: 'PRICING', label: 'Fiyat ve Anlaşma Yönetimi' },
  { key: 'FINANCE', label: 'Finans & Kasa/Banka' },
  { key: 'ACCOUNTING', label: 'Muhasebe' },
  { key: 'EDEFTER', label: 'e-Dönüşüm Yönetimi' },
  { key: 'HR', label: 'İnsan Kaynakları' },
  { key: 'USERS', label: 'Kullanıcı Yönetimi' },
  { key: 'SYSTEM', label: 'Sistem' },
]

/** Bir liste sayfası (mevcut PAGE anahtarı) için standart CRUD + Dışa Aktarma buton anahtarları. */
function buttons(
  module: string,
  pageKey: string,
  entityLabel: string,
  opts: { export?: boolean; extra?: { action: string; label: string }[] } = {},
): PermissionCatalogNode[] {
  const nodes: PermissionCatalogNode[] = [
    { key: `${pageKey}.CREATE`, label: `${entityLabel} - Ekle`, module, level: 'BUTTON', parentKey: pageKey, sortOrder: 1 },
    { key: `${pageKey}.UPDATE`, label: `${entityLabel} - Düzenle`, module, level: 'BUTTON', parentKey: pageKey, sortOrder: 2 },
    { key: `${pageKey}.DELETE`, label: `${entityLabel} - Sil`, module, level: 'BUTTON', parentKey: pageKey, sortOrder: 3 },
  ]
  if (opts.export) {
    nodes.push({ key: `${pageKey}.EXPORT`, label: `${entityLabel} - Dışa Aktar`, module, level: 'BUTTON', parentKey: pageKey, sortOrder: 4 })
  }
  ;(opts.extra ?? []).forEach((e, i) =>
    nodes.push({ key: `${pageKey}.${e.action}`, label: `${entityLabel} - ${e.label}`, module, level: 'BUTTON', parentKey: pageKey, sortOrder: 10 + i }),
  )
  return nodes
}

/** Mevcut olmayan bir PAGE anahtarını da ekle (yeni sayfa). */
function page(module: string, key: string, label: string): PermissionCatalogNode {
  return { key, label, module, level: 'PAGE', parentKey: module }
}

export const PERMISSION_CATALOG: PermissionCatalogNode[] = [
  ...MODULES.map<PermissionCatalogNode>((m, i) => ({ key: m.key, label: m.label, module: m.key, level: 'MODULE', sortOrder: i })),

  // --- SALES ---
  page('SALES', 'SALES.CUSTOMERS', 'Müşteriler'),
  ...buttons('SALES', 'SALES.CUSTOMERS', 'Müşteri', { export: true }),
  page('SALES', 'SALES.CUSTOMER_GROUPS', 'Müşteri Grupları'),
  ...buttons('SALES', 'SALES.CUSTOMER_GROUPS', 'Müşteri Grubu'),
  // bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi master-data.
  page('SALES', 'SALES.REPS', 'Plasiyerler'),
  ...buttons('SALES', 'SALES.REPS', 'Plasiyer', { extra: [{ action: 'READ', label: 'Görüntüle' }] }),
  page('SALES', 'SALES.INVOICES', 'Satış Faturaları'),
  ...buttons('SALES', 'SALES.INVOICES', 'Satış Faturası', {
    export: true,
    extra: [
      { action: 'APPROVE', label: 'Onayla' },
      { action: 'SEND_GIB', label: "GİB'e Gönder" },
      { action: 'CANCEL', label: 'İptal Et' },
    ],
  }),
  page('SALES', 'SALES.DELIVERY_NOTES', 'İrsaliyeler'),
  ...buttons('SALES', 'SALES.DELIVERY_NOTES', 'İrsaliye', { extra: [{ action: 'APPROVE', label: 'Onayla' }] }),
  // bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) bölüm 27.
  page('SALES', 'SALES.OFFERS', 'Satış Teklifleri'),
  ...buttons('SALES', 'SALES.OFFERS', 'Satış Teklifi', {
    extra: [
      { action: 'SEND', label: 'Gönder' },
      { action: 'ACCEPT', label: 'Kabul Et' },
      { action: 'REJECT', label: 'Reddet' },
      { action: 'CANCEL', label: 'İptal Et' },
      { action: 'CONVERT_ORDER', label: 'Siparişe Dönüştür' },
    ],
  }),
  page('SALES', 'SALES.ORDERS', 'Satış Siparişleri'),
  ...buttons('SALES', 'SALES.ORDERS', 'Satış Siparişi', {
    extra: [
      { action: 'SUBMIT', label: 'Onaya Gönder' },
      { action: 'APPROVE', label: 'Onayla' },
      { action: 'CANCEL', label: 'İptal Et' },
      { action: 'CONVERT_DESPATCH', label: 'İrsaliyeye Dönüştür' },
      { action: 'CONVERT_INVOICE', label: 'Faturaya Dönüştür' },
    ],
  }),

  // --- PURCHASE ---
  page('PURCHASE', 'PURCHASE.SUPPLIERS', 'Tedarikçiler'),
  ...buttons('PURCHASE', 'PURCHASE.SUPPLIERS', 'Tedarikçi', { export: true }),
  page('PURCHASE', 'PURCHASE.SUPPLIER_GROUPS', 'Tedarikçi Grupları'),
  ...buttons('PURCHASE', 'PURCHASE.SUPPLIER_GROUPS', 'Tedarikçi Grubu'),
  page('PURCHASE', 'PURCHASE.INVOICES', 'Satın Alma Faturaları'),
  ...buttons('PURCHASE', 'PURCHASE.INVOICES', 'Satın Alma Faturası', {
    export: true,
    extra: [
      { action: 'APPROVE', label: 'Onayla' },
      { action: 'CANCEL', label: 'İptal Et' },
    ],
  }),
  // bkz. PROGRESS madde 116 bölüm 27.
  page('PURCHASE', 'PURCHASE.OFFERS', 'Satın Alma Teklifleri'),
  ...buttons('PURCHASE', 'PURCHASE.OFFERS', 'Satın Alma Teklifi', {
    extra: [
      { action: 'SEND', label: 'Gönder' },
      { action: 'ACCEPT', label: 'Kabul Et' },
      { action: 'REJECT', label: 'Reddet' },
      { action: 'CANCEL', label: 'İptal Et' },
      { action: 'CONVERT_ORDER', label: 'Siparişe Dönüştür' },
    ],
  }),
  page('PURCHASE', 'PURCHASE.ORDERS', 'Satın Alma Siparişleri'),
  ...buttons('PURCHASE', 'PURCHASE.ORDERS', 'Satın Alma Siparişi', {
    extra: [
      { action: 'SUBMIT', label: 'Onaya Gönder' },
      { action: 'APPROVE', label: 'Onayla' },
      { action: 'CANCEL', label: 'İptal Et' },
      { action: 'CONVERT_DESPATCH', label: 'İrsaliyeye Dönüştür' },
      { action: 'CONVERT_INVOICE', label: 'Faturaya Dönüştür' },
    ],
  }),

  // --- INVENTORY ---
  page('INVENTORY', 'INVENTORY.PRODUCTS', 'Ürünler'),
  ...buttons('INVENTORY', 'INVENTORY.PRODUCTS', 'Ürün / Stok Kartı', { export: true }),
  page('INVENTORY', 'INVENTORY.WAREHOUSES', 'Depolar'),
  ...buttons('INVENTORY', 'INVENTORY.WAREHOUSES', 'Depo'),
  page('INVENTORY', 'INVENTORY.STOCK_COUNTINGS', 'Stok Sayımları'),
  ...buttons('INVENTORY', 'INVENTORY.STOCK_COUNTINGS', 'Stok Sayımı', { extra: [{ action: 'APPROVE', label: 'Onayla' }] }),

  // --- FINANCE ---
  page('FINANCE', 'FINANCE.ACCOUNTS', 'Kasa/Banka/POS Kartları'),
  ...buttons('FINANCE', 'FINANCE.ACCOUNTS', 'Kasa/Banka/POS Kartı'),
  page('FINANCE', 'FINANCE.TRANSACTIONS', 'Tahsilat / Ödeme'),
  ...buttons('FINANCE', 'FINANCE.TRANSACTIONS', 'Tahsilat / Ödeme', { extra: [{ action: 'CANCEL', label: 'İptal Et / Ters Kayıt' }] }),

  // --- ACCOUNTING ---
  page('ACCOUNTING', 'ACCOUNTING.JOURNAL_ENTRIES', 'Yevmiye Fişleri'),
  ...buttons('ACCOUNTING', 'ACCOUNTING.JOURNAL_ENTRIES', 'Yevmiye Fişi', {
    extra: [
      { action: 'POST', label: 'Postala' },
      { action: 'REVERSE', label: 'Ters Kayıt (Storno)' },
    ],
  }),
  page('ACCOUNTING', 'ACCOUNTING.CHART_OF_ACCOUNTS', 'Hesap Planı'),
  ...buttons('ACCOUNTING', 'ACCOUNTING.CHART_OF_ACCOUNTS', 'Hesap', { export: true }),
  page('ACCOUNTING', 'ACCOUNTING.FISCAL_YEARS', 'Mali Yıllar'),
  ...buttons('ACCOUNTING', 'ACCOUNTING.FISCAL_YEARS', 'Mali Yıl'),
  page('ACCOUNTING', 'ACCOUNTING.POSTING_RULES', 'Yevmiye Otomasyonu'),
  ...buttons('ACCOUNTING', 'ACCOUNTING.POSTING_RULES', 'Otomasyon Kuralı'),

  // --- HR ---
  page('HR', 'HR.EMPLOYEES', 'Personel'),
  ...buttons('HR', 'HR.EMPLOYEES', 'Personel', { export: true }),
  page('HR', 'HR.PAYROLL', 'Bordro'),
  ...buttons('HR', 'HR.PAYROLL', 'Bordro', { export: true, extra: [{ action: 'POST', label: 'Finansa Tahakkuk' }] }),
  page('HR', 'HR.DRIVERS', 'Şoförler'),
  ...buttons('HR', 'HR.DRIVERS', 'Şoför'),

  // --- USERS ---
  page('USERS', 'USERS.LIST', 'Kullanıcılar'),
  ...buttons('USERS', 'USERS.LIST', 'Kullanıcı', { extra: [{ action: 'INVITE', label: 'Davet Et' }, { action: 'FORCE_LOGOUT', label: 'Oturumları Kapat' }] }),
  page('USERS', 'USERS.ROLES', 'Roller / İzinler'),
  ...buttons('USERS', 'USERS.ROLES', 'Rol'),
  page('USERS', 'USERS.AUDIT_LOGS', 'Denetim İzi'),
  page('USERS', 'USERS.SECURITY_SETTINGS', 'Güvenlik Ayarları'),
  { key: 'USERS.SECURITY_SETTINGS.EDIT', label: 'Güvenlik Ayarları - Düzenle', module: 'USERS', level: 'BUTTON', parentKey: 'USERS.SECURITY_SETTINGS' },

  // --- SYSTEM ---
  page('SYSTEM', 'SYSTEM.NUMERATORS', 'Numaratör Yönetimi'),
  ...buttons('SYSTEM', 'SYSTEM.NUMERATORS', 'Numaratör'),
  { key: 'SYSTEM.CONTROL_PANEL.EDIT', label: 'Kontrol Paneli - Parametre Düzenle', module: 'SYSTEM', level: 'BUTTON', parentKey: 'SYSTEM.CONTROL_PANEL' },

  // --- eski BTN_* düğümleri (V67) - orphan kalmasınlar, admin görsün/yönetebilsin ---
  { key: 'BTN_INVOICE_DELETE', label: '(Eski) Fatura Sil', module: 'SALES', level: 'BUTTON', parentKey: 'SALES.INVOICES', sortOrder: 90 },
  { key: 'BTN_INVOICE_SEND_GIB', label: "(Eski) GİB'e Gönder", module: 'SALES', level: 'BUTTON', parentKey: 'SALES.INVOICES', sortOrder: 91 },
  { key: 'BTN_PAYMENT_CANCEL', label: '(Eski) Ödeme İptal', module: 'FINANCE', level: 'BUTTON', parentKey: 'FINANCE.TRANSACTIONS', sortOrder: 90 },
  { key: 'BTN_JOURNAL_POST', label: '(Eski) Fişi Postala', module: 'ACCOUNTING', level: 'BUTTON', parentKey: 'ACCOUNTING.JOURNAL_ENTRIES', sortOrder: 90 },
  { key: 'BTN_USER_INVITE', label: '(Eski) Kullanıcı Davet Et', module: 'USERS', level: 'BUTTON', parentKey: 'USERS.LIST', sortOrder: 90 },
  { key: 'BTN_USER_FORCE_LOGOUT', label: '(Eski) Oturumları Kapat', module: 'USERS', level: 'BUTTON', parentKey: 'USERS.LIST', sortOrder: 91 },
  { key: 'BTN_EXPORT_EXCEL', label: 'Excel Dışa Aktar (Genel)', module: 'SYSTEM', level: 'BUTTON', sortOrder: 99 },
]

/**
 * Admin uygulamayı açtığında bir kez çağrılır (bkz. App.tsx). Idempotent - eksik düğümleri
 * ekler, mevcutları günceller, HİÇBİRİNİ SİLMEZ. Admin olmayan / hatalı yanıtta sessizce geçer.
 */
export async function syncPermissionCatalog(apiPost: (url: string, body: unknown) => Promise<unknown>): Promise<void> {
  try {
    await apiPost(
      '/api/permissions/sync',
      PERMISSION_CATALOG.map((n) => ({
        key: n.key,
        label: n.label,
        module: n.module,
        level: n.level,
        parentKey: n.parentKey ?? null,
        sortOrder: n.sortOrder ?? 0,
      })),
    )
  } catch {
    // yetki yoksa / ağ hatası - sessiz geç
  }
}
