// bkz. serp-spec.md ilgili DTO'lar (com.serp.web.dto) ile birebir alan adlari.

/** Şirket seçim listesindeki bir kayıt (çoklu şirket üyeliği). */
export interface CompanyOption {
  companyId: number
  name: string
  role: string
  status: string
  active: boolean
  logoDataUri?: string | null
}

export interface LoginResponse {
  token: string | null
  userId: number
  companyId: number | null
  username: string
  role: string
  requiresTotp: boolean
  mustChangePassword: boolean
  /** true iken şirket henüz seçilmedi; `companies` listesinden seçilip /api/auth/select-company çağrılır. */
  requiresCompanySelection?: boolean
  companies?: CompanyOption[]
  platformAdmin?: boolean
  scope?: string | null
}

export interface MenuItem {
  route: string
  label: string
  module: string
  enabled: boolean
}

/** bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari" (Master Data) modulu. */
/** bkz. GÖREV bölüm 2 (Musteri/Tedarikci Grup Yonetimi). */
export interface PartyGroup {
  id?: number
  /** Salt-okunur, otomatik uretilen Grup No (MG-0001 / TG-0001). */
  groupNo?: string
  name: string
  parentId?: number | null
  isMainGroup?: boolean
  /** Salt-okunur (yalnizca yanitta gelir). */
  parentName?: string
}

/** bkz. GÖREV bölüm 3 (Stok Kategori Iliski Listesi - sinirsiz hiyerarsi). */
export interface Category {
  id?: number
  name: string
  /** bkz. GÖREV bölüm 1 (madde 45) - Numaratör {CATEGORY_CODE} dinamik tokeni icin, opsiyonel. */
  code?: string
  parentId?: number | null
  status?: boolean
  /** Salt-okunur (yalnizca yanitta gelir). */
  hasChildren?: boolean
  pathLabel?: string
}

export interface CategoryRollup {
  categoryId: number
  totalStockWithDescendants: number
  productCount: number
}

export interface MasterDataItem {
  id?: number
  category: string
  code?: string
  name: string
  extraText?: string
  isActive?: boolean
  /** true ise kod değiştirilemez/silinemez (kod, kod tarafında doğrudan karşılaştırılıyor demektir -
   * ör. Fatura/Ödeme Tipi, Para Birimi'nde TRY). Yalnızca ad ve aktif/pasif düzenlenebilir. */
  isSystem?: boolean
  isSystemCurrency?: boolean
  displayOrder?: number
}

export interface Customer {
  /** Nihai Tüketici (perakende) varsayılan carisi; şirkette tek */
  retailDefault?: boolean
  id?: number
  companyId?: number
  customerCode?: string
  companyName: string
  taxNumber?: string
  taxOffice?: string
  taxOfficeId?: number
  email?: string
  phone?: string
  iban?: string
  isEfaturaUser?: boolean
  riskLimit?: number
  maxChequeTermDays?: number | null
  salesmanCode?: string
  balance?: number
  isActive?: boolean
  /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal/operasyonel kolonlari. */
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  paymentTermDays?: number
  /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `customerGroup` yerine gercek PartyGroup FK'i. */
  customerGroupId?: number
  /** Salt-okunur (yalnizca yanitta gelir). */
  customerGroupName?: string
  /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU, account_mapping_rules'a (CARI boyutu)
   * açılan vitrin alan. */
  accountCode?: string
  specialCode?: string
  /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087] / [TC-FIYAT-003/004]). */
  kepAddress?: string
  commercialMessageConsent?: boolean
  commercialMessageConsentDate?: string
  kvkkNoticeDate?: string
  mersisNo?: string
  tradeRegistryNo?: string
  isEarsivUser?: boolean
  defaultPriceListId?: number
  regionCode?: string
  salesChannel?: string
  /** bkz. madde 36 - liste ekraninda salt-okunur varsayilan adres onizlemesi (CustomerController.list()). */
  addresses?: PartyAddress[]
  /** bkz. GÖREV bölüm 4.A (madde 44) - "İletişim Kişileri" bölümü. */
  contacts?: PartyContact[]
  /** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7. */
  bankAccounts?: PartyBankAccount[]
  communicationChannels?: PartyCommunicationChannel[]
  defaultCity?: string
  defaultDistrict?: string
  defaultCountry?: string
  /** bkz. PROGRESS.md madde 37 - salt-okunur, hesaplanan (computed) alanlar. */
  availableLimit?: number
  lastTransactionDate?: string
}

/** bkz. PROGRESS.md madde 34 (V15) - customers/suppliers.country/city/district/
 * full_address/postal_code kolonlarinin yerini alan coklu adres kaydi. */
export interface PartyAddress {
  id?: number
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  title?: string
  addressType: 'BILLING' | 'SHIPPING' | 'BOTH' | 'OTHER'
  country?: string
  city?: string
  district?: string
  neighborhood?: string
  fullAddress?: string
  postalCode?: string
  /** bkz. GÖREV bölüm 4.B (V22, madde 44) - eski tekil `isDefault` yerine birbirinden bağımsız iki switch. */
  isDefaultBilling?: boolean
  isDefaultShipping?: boolean
}

/** bkz. GÖREV bölüm 4.A (madde 44) - Müşteri/Tedarikçi Tanımlama'nın "İletişim Kişileri" bölümü. */
export interface PartyContact {
  id?: number
  fullName: string
  jobTitle?: string
  email?: string
  phone?: string
  phoneExtension?: string
  isPrimary?: boolean
}

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6 - statik tekli "Banka
 * IBAN Numarası" alanının yerine geçen dinamik "Banka Bilgileri" listesi. */
export interface PartyBankAccount {
  id?: number
  bankName: string
  branchCode?: string
  iban: string
  accountHolderName?: string
  currency?: 'TRY' | 'USD' | 'EUR'
  swiftBic?: string
  isDefault?: boolean
}

/** bkz. aynı master prompt bölüm 7 - statik tekli E-Posta/Telefon alanlarının yerine geçen
 * genel "İletişim" (departman/amaç bazlı) dinamik listesi. */
export interface PartyCommunicationChannel {
  id?: number
  contactType: 'GENEL' | 'FATURA' | 'MUHASEBE' | 'LOJISTIK'
  email?: string
  phone?: string
  phoneExtension?: string
  isDefault?: boolean
}

export interface TrProvince {
  id: number
  plateCode: string
  name: string
}

export interface TrDistrict {
  id: number
  name: string
}

// bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" dinamik tanım modülü.
export interface ProductType {
  id?: number
  code: string
  name: string
  description?: string
  sortOrder?: number
  status?: boolean
  isSystem?: boolean
  /** bkz. PROGRESS madde 125 bölüm 1 - "Hizmet Ürünü (Stok Takibi Yapılmaz)". */
  isService?: boolean
  inUse?: boolean
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). */
export interface Unit {
  id?: number
  /** Salt-okunur, otomatik uretilen Birim Kodu (BR-0001). */
  unitNo?: string
  /** Salt-okunur teknik anahtar (urun kartlarinin sakladigi deger). */
  code: string
  /** GIB Birim Kodu (C62, KGM...) - zorunlu, sirkette benzersiz. */
  gibCode?: string
  /** Gorunum sembolu (ad., kg...). */
  symbol?: string
  name: string
  sortOrder?: number
  isActive?: boolean
  isSystem?: boolean
  inUse?: boolean
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim. */
export interface ProductImage {
  id?: number
  productId: number
  imageDataUri: string
  sortOrder?: number
  isPrimary?: boolean
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar). */
export interface SpecialTaxDefinition {
  id?: number
  code: string
  name: string
  gibListNo?: string | null
  ratePercent?: number
  fixedAmount?: number
  /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - opsiyonel. */
  accountCode?: string
  isActive?: boolean
}

export interface Product {
  id?: number
  companyId?: number
  stockCode?: string
  productName: string
  productType?: string
  unit?: string
  purchasePrice?: number
  salesPrice?: number
  purchaseVatRate?: number
  /** bkz. V231 - master_data_items(VAT_RATE).id, YALNIZCA izleme amaçlı; id UI'da hiç gösterilmez. */
  purchaseVatRateId?: number
  salesVatRate?: number
  /** bkz. V231 - #purchaseVatRateId ile AYNI ilke. */
  salesVatRateId?: number
  /** bkz. PROGRESS madde 133 - hareketli ağırlıklı ortalama maliyet (WACC); stok fişlerinde
   * maliyet-tahmini için salt-okunur gösterilir, onayda mühürlenir. */
  movingAvgCost?: number
  /** bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA..."
   * master prompt bölüm 2 (V43) - Fatura kalem satırına ürün seçilince otomatik aktarılan
   * varsayılan iskonto oranı (%). */
  defaultDiscountRate?: number
  /** bkz. PROGRESS madde 131 (test.md GAP-01 / LOGIC-02) - fiyat motoru min fiyat / marj kontrolü. */
  minimumSalePrice?: number
  minimumPurchasePrice?: number
  minimumMarginPercent?: number
  criticalStockLevel?: number
  /** Yayında olduğu vitrinler (liste; salt-okunur). */
  storefrontNames?: string | null
  currentStock?: number
  /** Kullanılabilir stok = currentStock − qtyReserved (sunucuda hesaplanır). */
  availableStock?: number
  /** bkz. PROGRESS madde 116 - Onaylı satış siparişleri nedeniyle taahhüt edilen miktar. */
  qtyReserved?: number
  /** bkz. PROGRESS madde 116 - Onaylı satın alma siparişleri nedeniyle beklenen tedarik. */
  qtyOnWay?: number
  shelfLocationCode?: string
  isActive?: boolean
  /** bkz. GÖREV bölüm 2-3 (madde 45) - eski tekil `barcode` yerine Sistem+Harici barkodların dinamik dizisi. */
  barcodes?: ProductBarcode[]
  /** Salt-okunur (yalnızca liste ekranında, N+1-önleyici olarak doldurulur): birincil barkod. */
  primaryBarcode?: string
  /** bkz. UI/UX Yeniden Tasarım Paketi madde 11 - salt-okunur (N+1-önleyici): ana ürün resmi (data URI). */
  primaryImageDataUri?: string | null
  /** bkz. GÖREV bölüm 3 (V21) - eski serbest-metin `categoryCode` yerine gercek Category FK'i. */
  categoryId?: number
  /** Salt-okunur (yalnizca yanitta gelir): kategorinin tam yol etiketi, orn. "Gida > Mantar Urunleri". */
  categoryPathLabel?: string
  maxStockLevel?: number
  defaultWarehouseId?: number
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  secondaryUnit?: string
  /** Ürün kartı Muhasebe Hesap Bağlantısı (Stok Hesap Bağlantısı vitrini): 153 / 600 / 621. */
  stockAccountCode?: string
  salesAccountCode?: string
  cogsAccountCode?: string
  secondaryUnitId?: number
  secondaryUnitName?: string
  secondaryUnitSymbol?: string
  /** Ana birim (units.id) + salt-okunur ad/sembol. */
  unitId?: number
  unitName?: string
  unitSymbol?: string
  secondaryUnitMultiplier?: number
  withholdingCode?: string
  gtipCode?: string
  originCountry?: string
  /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - NONE | SERIAL | LOT | LOT_EXPIRY. */
  trackingType?: 'NONE' | 'SERIAL' | 'LOT' | 'LOT_EXPIRY'
  /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim tanımları. */
  units?: ProductUnit[]
  /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı ürün (catch-weight). */
  isCatchWeight?: boolean
  nominalWeight?: number
  weightTolerancePct?: number
  /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV'ye tabi ürün. */
  isSpecialTaxLiable?: boolean
  specialTaxCode?: string
  specialTaxRate?: number
  specialTaxFixedAmount?: number
  /** bkz. PROGRESS madde 135 ([TC-BIRIM-006] / [TC-SAT-051] / [TC-SAT-010]). */
  grossWeightKg?: number
  netWeightKg?: number
  widthCm?: number
  heightCm?: number
  depthCm?: number
  volumeM3?: number
  leadTimeDays?: number
  minOrderQty?: number
  preferredSupplierId?: number
  isConsignmentTracked?: boolean
  isKit?: boolean
}

/** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - ürün alternatif birimi. */
export interface ProductUnit {
  id?: number
  unitCode: string
  unitId?: number
  unitName?: string
  unitSymbol?: string
  /** 1 unitCode = baseMultiplier × ana birim. */
  baseMultiplier: number
  isStockUnit?: boolean
  isDefaultSalesUnit?: boolean
  isPurchaseUnit?: boolean
  barcode?: string
  sortOrder?: number
}

/** bkz. GÖREV bölüm 2-3 (madde 45) - Ürün Kartı "Barkod Yönetimi" bölümü. */
export interface ProductBarcode {
  id?: number
  barcode: string
  sourceType: 'SYSTEM' | 'MANUAL'
  description?: string
  isPrimary?: boolean
}

/** bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi (`/settings/numerators`). */
/** bkz. test.md §15 (RC-4) - belge durum-geçiş kuralı. */
export interface WorkflowTransition {
  id: number | null
  documentType: string
  fromState: string
  toState: string
  guardExpression?: string | null
  sideEffects?: string | null
  approvalRuleId?: number | null
  active: boolean
  note?: string | null
  version?: number | null
}

export interface WorkflowDefinition {
  documentType: string
  label: string
  states: string[]
  initialState: string
  terminalStates: string[]
  note?: string | null
  transitions: WorkflowTransition[]
}

export interface Numerator {
  id?: number
  objectType: string
  label: string
  prefix: string
  separator: string
  padding: number
  currentCounter?: number
  yearlyReset: boolean
  isEan13: boolean
}

/** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi (çalışma-zamanı;
 * BOM tanımı `ProductKitComponent`'ten AYRI). LOT/LOT_EXPIRY bileşende `lotNo` opsiyonel (boş =
 * FEFO); SERIAL bileşende `serialNumbers` ZORUNLU, uzunluğu bileşen ihtiyacına eşit olmalıdır. */
export interface ComponentSerialSelection {
  componentProductId: number
  lotNo?: string | null
  serialNumbers?: string[] | null
}

/** bkz. PROGRESS madde 135 - kit/BOM tanımı satırı (`GET /api/inventory/products/{kitProductId}/components`). */
export interface ProductKitComponent {
  id?: number
  kitProductId: number
  componentProductId: number
  quantity: number
}

export interface InvoiceItem {
  productId: number
  quantity: number
  unitPrice: number
  discount1?: number
  discount2?: number
  /** bkz. PROGRESS madde 135 ([TC-FIYAT-001]) - 3+ kademeli bileşik iskonto. */
  discount3?: number
  discount4?: number
  /** bkz. PROGRESS.md madde 39 - Tutar (TL) bazli iskonto; discount1/discount2 (yuzde) ile AYNI
   * satirda birlikte kullanilmaz, frontend '%'/'TL' toggle'i ile ikisinden yalnizca biri doldurulur. */
  discountAmount?: number
  vatRate: number
  /** bkz. V231 - master_data_items(VAT_RATE).id, YALNIZCA izleme amaçlı; id UI'da hiç gösterilmez,
   * hesaplama HER ZAMAN vatRate sayısal alanından gelir. */
  vatRateId?: number
  withholdingRate?: number
  /** bkz. PROGRESS madde 132 FAZ A - GİB tevkifat kodu + salt-okunur kesir/hesaplanan tevkif KDV. */
  withholdingCode?: string
  withholdingNumerator?: number
  withholdingDenominator?: number
  withholdingTaxAmount?: number
  taxExemptionReasonCode?: string
  gtipCode?: string
  originCountry?: string
  /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - lot/seri/SKT (çıkışta boşsa FEFO). */
  lotNo?: string
  serialNo?: string
  expiryDate?: string
  productionDate?: string
  supplierBatchRef?: string
  /** bkz. PROGRESS madde 184 - kit/BOM kalemi bileşen seçimi + kit-dışı SERIAL kalemde miktar>1
   * için seri no listesi (boşsa ve miktar==1 ise tekil serialNo kullanılır). */
  componentSerialSelections?: ComponentSerialSelection[]
  serialNumbers?: string[]
  /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - kaleme isabet eden ÖTV (salt-okunur). */
  specialTaxAmount?: number
  lineTotal?: number
  /** bkz. GÖREV bölüm 4 (madde 46) - Ikincil Birim secilince gonderilen carpan (Ana Birim'de 1). */
  unitMultiplier?: number
  /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
  unitCode?: string
  isSecondaryUnit?: boolean
  /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde fiili toplam ağırlık. */
  catchWeight?: number
  /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülür. */
  stockCode?: string
  productName?: string
  unit?: string
  vatAmount?: number
  /** bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
   * prompt bölüm 4.2/4.3 - "GELDİĞİ İRSALİYE" sütunu. */
  sourceDespatchId?: number
  sourceDespatchNumber?: string
  /** bkz. PROGRESS madde 116/155 - kaynak sipariş/irsaliye KALEMİ (kilitli fiyat işareti). */
  sourceOrderItemId?: number
  sourceDeliveryNoteItemId?: number
  /** bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi, salt-okunur. */
  sourceDocLabel?: string
  /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - satır bazlı not. */
  lineNote?: string
  /** bkz. PROGRESS madde 126 FAZ 5 (spec §5) - Pricing Engine snapshot alanları. Frontend
   * `/api/v1/pricing/calculate-batch` sonucundan taşır; backend RULE-001/RULE-002 uyarınca
   * yalnızca DRAFT create/update'te yazar, onay sonrası dokunmaz. */
  baseUnitPrice?: number
  netUnitPrice?: number
  pricingCurrency?: string
  exchangeRate?: number
  priceSourceType?: string
  priceSourceId?: number
  priceRuleId?: number
  agreementId?: number
  agreementVersion?: number
  isPriceOverridden?: boolean
  overrideReason?: string
  overrideUserId?: number
  /** Ham JSON snapshot. */
  pricingSnapshot?: string
  // bkz. PROGRESS madde 143 - Kampanya alanları (additive).
  appliedCampaignId?: number
  isPromotionalGift?: boolean
  /** bkz. PROGRESS madde 173 - "Konsinye Sat" akışı: bu kalem müşteride bekleyen konsinye malı
   * kapatıyor - onayda depo stoğuna dokunulmaz, yalnızca konsinye bakiyesi düşer. */
  isConsignmentSettlement?: boolean
}

/** bkz. PROGRESS madde 173 - GET /api/inventory/consignment-balances sonucu: bir müşteride
 * bekleyen (faturalanmamış) konsinye kalemi. */
export interface ConsignmentBalanceLine {
  productId: number
  productName?: string
  stockCode?: string
  unit?: string
  qtyOnHand: number
  salesPrice?: number
  salesVatRate?: number
  /** bkz. PROGRESS madde 194 - "Konsinye Al" (PURCHASE/IN yön) ekranı bu alanları kullanır. */
  purchasePrice?: number
  purchaseVatRate?: number
}

/** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 2/3 (V55 migration) - `displayTitle`/
 * `enumOptions`/`unitLabel` YENİ alanlar; `ParameterCard`in görsel kartı doğrudan bunlardan
 * beslenir (eskiden `description`nin sonuna gömülü ": DEĞER1, DEĞER2" metni regex ile
 * parse ediliyordu, artık `enumOptions` kendi alanı). */
/** bkz. "Integration Hub" - dinamik form alanı şeması. */
export interface IntegrationProviderField {
  key: string
  label: string
  type: 'text' | 'password' | 'url' | 'number' | 'checkbox'
  required: boolean
  secret: boolean
  defaultValue?: string
  placeholder?: string | null
}

export interface IntegrationProvider {
  providerCode: string
  category: string
  displayName: string
  description: string
  supportsHealthCheck: boolean
  wired: boolean
  fields: IntegrationProviderField[]
}

export interface IntegrationConfig {
  id: number
  category: string
  providerCode: string
  providerDisplayName: string
  name: string
  active: boolean
  logoDataUri?: string | null
  testMode: boolean
  wired: boolean
  values: Record<string, string>
  lastHealthCheckAt?: string | null
  lastHealthStatus?: string | null
  version?: number | null
  createdAt?: string
  updatedAt?: string
}

export interface IntegrationLogRow {
  id: number
  actionName: string
  status: string
  httpStatusCode?: number | null
  executionTimeMs: number
  requestPayload?: string | null
  responsePayload?: string | null
  errorMessage?: string | null
  createdAt: string
}

export interface IntegrationLogsResponse {
  kpi: {
    total30d: number
    successRate?: number | null
    avgResponseMs?: number | null
    byStatus: Record<string, number>
  }
  rows: IntegrationLogRow[]
}

export interface SystemParameter {
  id?: number
  paramKey: string
  paramValue: string
  dataType: 'BOOLEAN' | 'STRING' | 'INTEGER' | 'DECIMAL' | 'ENUM'
  module: string
  description?: string
  isActiveLogic?: boolean
  displayTitle?: string
  /** Virgülle ayrılmış - yalnızca dataType==='ENUM' iken anlamlıdır. */
  enumOptions?: string
  /** '%' | 'Gün' | 'TL' vb. - yalnızca dataType==='INTEGER'|'DECIMAL' iken anlamlıdır. */
  unitLabel?: string
  /** bkz. test.md SEC-01 - true ise paramValue gerçek değer değil, maske ("********").
   * Değiştirmeden kaydedilirse backend mevcut sırrı korur. */
  secretMasked?: boolean
  /** bkz. test.md FP-01 - kod katalogunda tanımlı mı. */
  known?: boolean
  /** bkz. test.md FP-01 - katalogda en az bir tüketici sınıf var mı (yoksa "bağlanmamış"). */
  bound?: boolean
  /** Bu parametreyi okuyan sınıf(lar). */
  consumedBy?: string[]
}

/** bkz. test.md FP-01 FAZ 3 - katalog REQUIRES/CONFLICTS kuralı. */
export interface ParameterRule {
  kind: 'REQUIRES' | 'CONFLICTS'
  whenValue?: string | null
  otherKey: string
  otherValue: string
  message: string
}

/** bkz. test.md FP-01 - GET /api/settings/parameter-catalog çıktısı. */
export interface ParameterCatalogEntry {
  paramKey: string
  module: string
  dataType: SystemParameter['dataType']
  defaultValue?: string | null
  enumOptions?: string
  unitLabel?: string
  displayTitle?: string
  description?: string
  consumedBy: string[]
  min?: string | null
  max?: string | null
  regex?: string | null
  scopeLevels: string[]
  advanced: boolean
  secret: boolean
  dependsOn: string[]
  conflictsWith: string[]
  /** bkz. test.md FP-01 FAZ 3 - değer-duyarlı tutarlılık kuralları. */
  rules?: ParameterRule[]
  /** Bu şirket için kaydedilmiş değer (yoksa null = katalog varsayılanı geçerli). Secret ise maske. */
  currentCompanyValue?: string | null
  bound: boolean
  known: boolean
}

/** bkz. test.md FP-01 FAZ 2 - bir parametrenin kapsam/tarih bazlı override kaydı. */
export interface ParameterOverride {
  id: number
  paramKey: string
  scopeType: string
  scopeId?: number | null
  paramValue: string
  validFrom: string
  validTo?: string | null
  note?: string | null
  createdBy?: number | null
  createdAt?: string
  version?: number | null
  open: boolean
}

/** bkz. serp-spec.md SS13 (field_definitions) - Kurulum "Alan Ayarlari" bolumu. */
export interface FieldDefinition {
  id?: number
  screenKey: string
  screenLabel: string
  fieldKey: string
  fieldLabel: string
  description?: string
  fieldScope: 'HEADER' | 'LINE_ITEM' | 'LIST_COLUMN'
  /** READ_ONLY_STATUS: kullanici girdisi degil, sistem/servis tarafindan hesaplanan durum (bkz. V12, is_efaktura_user). */
  fieldType: 'TEXT' | 'NUMBER' | 'DATE' | 'DROPDOWN' | 'READ_ONLY_STATUS'
  dropdownOptions?: string
  isActive?: boolean
  isRequired?: boolean
  /** true ise Aktif durumu Kurulum'dan degistirilemez (bkz. V11 "sistem korumali" alanlar). */
  isLocked?: boolean
  /** doluysa etkin zorunluluk bu alanin degil, referans alanin (ayni ekrandaki) deger uzunluguna gore hesaplanir. */
  conditionalOnFieldKey?: string
  conditionalLengthRequired?: number
  minValue?: number
  maxValue?: number
  exactLength?: number
  formatPattern?: string
  showInReport?: boolean
  displayOrder?: number
  /** bkz. PROGRESS.md madde 34 - Sekmeli form UI'sinin alanlari gruplamasi icin (GENERAL/CONTACT/FINANCE vb., ekrana ozel). */
  groupKey?: string
}

export interface Supplier {
  id?: number
  companyId?: number
  supplierCode?: string
  companyName: string
  taxNumber?: string
  taxOffice?: string
  taxOfficeId?: number
  email?: string
  phone?: string
  isEfaturaUser?: boolean
  iban?: string
  balance?: number
  isActive?: boolean
  /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal/satin alma kolonlari. */
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  paymentTermDays?: number
  specialCode?: string
  /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `supplierCategory` yerine gercek PartyGroup FK'i. */
  supplierGroupId?: number
  /** Salt-okunur (yalnizca yanitta gelir). */
  supplierGroupName?: string
  /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU, account_mapping_rules'a (CARI boyutu)
   * açılan vitrin alan. */
  accountCode?: string
  abcClass?: string
  leadTimeDays?: number
  purchasingOwner?: string
  /** bkz. madde 36 - liste ekraninda salt-okunur varsayilan adres onizlemesi (SupplierController.list()). */
  addresses?: PartyAddress[]
  /** bkz. GÖREV bölüm 4.A (madde 44) - "İletişim Kişileri" bölümü. */
  contacts?: PartyContact[]
  /** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7. */
  bankAccounts?: PartyBankAccount[]
  communicationChannels?: PartyCommunicationChannel[]
  defaultCity?: string
  defaultDistrict?: string
  defaultCountry?: string
  /** bkz. PROGRESS.md madde 37 - salt-okunur, hesaplanan (computed) alanlar. */
  availableLimit?: number
  lastTransactionDate?: string
}

/** Depoda stok hareketini (WMS fişini) hangi belgenin doğuracağı. */
export type WmsTrigger = 'DELIVERY_NOTE' | 'INVOICE' | 'FIRST_DOCUMENT'

export interface Warehouse {
  id?: number
  companyId?: number
  warehouseName: string
  warehouseType?: 'FIXED' | 'VEHICLE' | 'TRANSIT' | 'SCRAP' | 'CONSIGNMENT'
  warehouseCode?: string
  /** @deprecated bkz. UI/UX yeniden tasarım paketi madde 14 - yapılandırılmış alanlar (addressFull vb.) yerine geçti. */
  address?: string
  addressCountry?: string
  addressCity?: string
  addressDistrict?: string
  addressNeighborhood?: string
  addressFull?: string
  addressPostalCode?: string
  responsibleName?: string
  responsiblePhone?: string
  responsibleEmail?: string
  isDefault?: boolean
  isActive?: boolean
  // bkz. PROGRESS madde 141 - WMS Operasyon Kuralları (bkz. Warehouse.java yorumu - tamamen ek).
  isLocationRequired?: boolean
  hasInboundStaging?: boolean
  /** ORDER | INVOICE */
  inboundTriggerType?: WmsTrigger
  /** MANUAL | BARCODE */
  inboundEntryType?: 'MANUAL' | 'BARCODE'
  hasOutboundStaging?: boolean
  /** ORDER | INVOICE */
  outboundTriggerType?: WmsTrigger
}

// bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu.
export interface StockTransferItem {
  id?: number
  productId: number
  /** Salt-okunur (yalnizca yanitta gelir). */
  stockCode?: string
  productName?: string
  unit?: string
  quantity: number
  unitCost?: number
}

export interface StockTransfer {
  id?: number
  transferNumber?: string
  transferDate: string
  sourceWarehouseId: number
  targetWarehouseId: number
  sourceWarehouseName?: string
  targetWarehouseName?: string
  notes?: string
  status?: 'COMPLETED' | 'CANCELLED'
  items: StockTransferItem[]
}

// bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine).
// bkz. PROGRESS madde 138 - LOCATION_TRANSFER (depo içi lokasyon transferi) türü.
export type StockVoucherType =
  | 'CONSIGNMENT'
  | 'SCRAP'
  | 'TRANSFER'
  | 'COUNT_DIFF'
  | 'OPENING'
  | 'LOCATION_TRANSFER'
export type StockVoucherStatus = 'DRAFT' | 'APPROVED' | 'CANCELLED'

export interface StockVoucherItem {
  id?: number
  productId: number
  quantity: number
  unitCost?: number
  vatRate?: number
  /** bkz. madde 138 - yalnız LOCATION_TRANSFER: kaynak/hedef adresli-depo lokasyonu. */
  sourceLocationId?: number
  targetLocationId?: number
  lotNo?: string
  expiryDate?: string
  lineNote?: string
  /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi (kit-dışı
   * SERIAL kalem StockVoucher'da madde 176'dan beri desteklenmediği için burada yok). */
  componentSerialSelections?: ComponentSerialSelection[]
}

// bkz. PROGRESS madde 138 - adresli depo lokasyonu.
export interface WarehouseLocation {
  id?: number
  companyId?: number
  warehouseId: number
  code: string
  parentId?: number
  /** ZONE | AISLE | RACK | CABINET | DRAWER | BIN */
  locationType: string
  isPickable?: boolean
  /** Azami toplam miktar; boş = sınırsız (politika: Lokasyon Kapasite Politikası). */
  maxCapacityQty?: number | null
  isActive?: boolean
  /** bkz. UI/UX Yeniden Tasarım Paketi madde 13 - aktif/taranan barkod. */
  barcode?: string | null
  /** Sistemin ürettiği değerin değişmez kopyası (geri dönüş için). */
  generatedBarcode?: string | null
  isSystemBarcode?: boolean
}

export interface StockVoucher {
  id?: number
  companyId?: number
  voucherNo?: string
  voucherType: StockVoucherType
  voucherDate?: string
  status?: StockVoucherStatus
  /** 'IN' | 'OUT' - SCRAP daima OUT. */
  direction?: string
  warehouseId?: number
  sourceWarehouseId?: number
  targetWarehouseId?: number
  /** 'CUSTOMER' | 'SUPPLIER' (konsinye). */
  partyType?: string
  partyId?: number
  reasonCode?: string
  referenceNo?: string
  vatAdjustment?: boolean
  inventoryCountId?: number
  notes?: string
  totalCost?: number
  totalVatAdjustment?: number
  journalEntryId?: number
  reversalJournalEntryId?: number
  deliveryNoteId?: number
  approvedAt?: string
  cancelledAt?: string
  createdAt?: string
  items: StockVoucherItem[]
}

// bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master promptu.
export interface InternalTransfer {
  id?: number
  transferNumber?: string
  transferDate: string
  sourceAccountId: number
  targetAccountId: number
  sourceAccountName?: string
  targetAccountName?: string
  amount: number
  description?: string
  status?: 'COMPLETED' | 'CANCELLED'
}

export interface Vehicle {
  id?: number
  companyId?: number
  plateNumber: string
  driverUserId?: number
  warehouseId?: number
  isActive?: boolean
}

export interface DeliveryNoteItem {
  /** bkz. GÖREV bölüm 12/13 (madde 63) - Kısmi Kabul yanıtı gönderiminde satırı tanımlamak için. */
  id?: number
  productId: number
  quantity: number
  unitPrice: number
  notes?: string
  /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItem.unitMultiplier ile AYNI. */
  unitMultiplier?: number
  /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
  unitCode?: string
  isSecondaryUnit?: boolean
  /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde fiili toplam ağırlık. */
  catchWeight?: number
  /** bkz. PROGRESS madde 133 FAZ B ([TC-DEPO-001] carryover) - lot/seri/SKT. */
  lotNo?: string
  serialNo?: string
  expiryDate?: string
  /** bkz. PROGRESS madde 184 - kit/BOM kalemi bileşen seçimi + kit-dışı SERIAL kalemde miktar>1
   * için seri no listesi. */
  componentSerialSelections?: ComponentSerialSelection[]
  serialNumbers?: string[]
  // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - İrsaliye UI'da gizli, veri korunur.
  discount1?: number
  discount2?: number
  discount3?: number
  vatRate?: number
  priceSource?: string
  lineNote?: string
  /** bkz. GÖREV bölüm 3 (madde 48) - salt-okunur, sunucu tarafında çözülür. */
  stockCode?: string
  productName?: string
  unit?: string
  /** bkz. GÖREV bölüm 12/13 - Kısmi Kabul/Red yanıtı sonrası dolan alanlar. */
  acceptedQuantity?: number
  rejectedQuantity?: number
  rejectionReason?: string
  /** bkz. PROGRESS madde 155 FAZ 9 - "Belge Çağır" ile aktarılan kalemin kaynak sipariş kalemi. */
  sourceOrderItemId?: number
  /** bkz. PROGRESS madde 162 FAZ 3 - kaynak siparişin numarası, salt-okunur (bağlı belge rozeti). */
  sourceDocLabel?: string
}

export interface DeliveryNote {
  id?: number
  companyId?: number
  direction: 'SALES' | 'PURCHASE'
  deliveryNoteNumber?: string
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  warehouseId?: number
  deliveryDate: string
  shippingAddressId?: number
  /** bkz. PROGRESS.md madde 39 - fiili sevk tarihi/saati (e-Irsaliye icin zorunlu), arac plakasi, tasiyici VKN. */
  actualShipDate?: string
  vehiclePlate?: string
  carrierTaxNumber?: string
  /** bkz. GÖREV bölüm 3 (madde 48) - Şoför Adı Soyadı. */
  driverName?: string
  /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
   * Architecture" master prompt bölüm 6.C - "Şoför Seç" oto-doldurmasının ürettiği alanlar. */
  carrierTitle?: string
  driverId?: number
  /** bkz. PROGRESS madde 135 ([TC-SEVK-001] / [TC-SAT-010]). */
  driver2Name?: string
  driver2Tckn?: string
  trailerPlate?: string
  packageCount?: number
  packageType?: string
  transportMode?: string
  receiverName?: string
  receiverTckn?: string
  isConsignment?: boolean
  status?: string
  /** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1 - TEK ve MERKEZİ
   * state machine alanı, ORTAK 5 statü: 'TASLAK' | 'GONDERIME_HAZIR' | 'KESINLESTI' |
   * 'HATA_ALINDI' | 'REDDEDILDI' (eski 7-değerli sürüm - bkz. DeliveryNoteState.java javadoc'u -
   * buraya sadeleşti). */
  state?: string
  approvalRejectionReason?: string
  /** bkz. GÖREV bölüm 3 "REDDEDILDI (Yeni İrsaliye Oluştur)" - kopya irsaliyede orijinaline
   * işaret eder (yalnızca kopyalarda dolu). */
  originalDeliveryNoteId?: number
  source?: string
  /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
   * e-İrsaliye Visual Template" master prompt bölüm 4.5 (V42) - resmi GİB e-İrsaliye şablonunun
   * ETTN'i. Bu alan eklenmeden ÖNCE oluşturulmuş irsaliyelerde `undefined` kalır. */
  ettn?: string
  /** bkz. PROGRESS madde 153 — GİB Belge No (e-İrsaliye entegrasyonu tamamlanınca otomatik dolar). */
  gibDocumentNumber?: string
  items: DeliveryNoteItem[]

  /** bkz. GÖREV bölüm 3 (madde 48) - salt-okunur, sunucu tarafında çözülen görüntüleme alanları. */
  warehouseName?: string
  shippingAddressText?: string
  linkedInvoiceId?: number
  linkedInvoiceNumber?: string

  /** bkz. kullanıcının "gerçek UBL-TR XML... entegratöre POST" talimatı - son gönderim
   * denemesinin hata metni/zamanı. `integratorSentAt` dolu ama state hâlâ GONDERIME_HAZIR ise
   * "gönderildi, alıcı sonucu bekleniyor" anlamına gelir (henüz hiç gönderilmemiş TASLAK/
   * GONDERIME_HAZIR'dan ayırt etmek için). */
  gibErrorMessage?: string
  integratorSentAt?: string
  relatedDocuments?: RelatedDocument[]
  // bkz. PROGRESS madde 155 FAZ 1/6 - FATURA DURUMU süreç izleme
  invoiceableQuantityTotal?: number
  invoicedQuantityTotal?: number
}

export interface CreditNoteItem {
  productId: number
  quantity: number
  unitPrice: number
  vatRate: number
  lineTotal?: number
}

export interface CreditNote {
  id?: number
  companyId?: number
  direction: 'SALES' | 'PURCHASE'
  originalInvoiceId?: number
  creditNoteNumber?: string
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  warehouseId?: number
  creditNoteDate: string
  reason?: string
  status?: string
  netTotal?: number
  vatTotal?: number
  grandTotal?: number
  items: CreditNoteItem[]
}

export interface Payment {
  id?: number
  /** bkz. PROGRESS madde 114 bölüm 1 - Numaratör Yönetimi'nden dinamik fiş no (TAH-{YYYY}-000001);
   * eski kayıtlarda undefined - liste #<id> gösterir. */
  paymentNumber?: string
  /** bkz. PROGRESS madde 114 bölüm 3 - "Cari Bakiyeden Fatura Kapama (Mahsup)" kaydı. */
  isBalanceOffset?: boolean
  /** bkz. PROGRESS madde 114 bölüm 4.3 - "Uygun yevmiye otomasyon kuralı bulunamadı" (yalnızca create yanıtı). */
  warning?: string
  paymentType: 'TAHSILAT' | 'ODEME'
  paymentMethod?: string
  paymentMethodId?: number
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  cashBankAccountId?: number
  amount: number
  paymentDate: string
  matchedInvoiceId?: number
  status?: 'ACTIVE' | 'CANCELLED'
  reversalOfPaymentId?: number
  journalEntryId?: number
  journalEntryNumber?: string
  // bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 2 - Kredi Karti/Sanal POS
  // ve masrafli Havale/EFT'nin sunucu-tarafi HESAPLADIGI (salt-okunur) kirilim alanlari.
  grossAmount?: number
  commissionAmount?: number
  commissionVatAmount?: number
  bankFeeAmount?: number
  bankFeeVatAmount?: number
  bankFeeVatRate?: number
  referenceNo?: string
  counterpartyIban?: string
}

export interface StockMovement {
  id?: number
  /** B2B | B2C | POS | SALES_ORDER; siparişe bağlanamayan hareketlerde boş (bkz. Faz T / T10). */
  sourceChannel?: string | null
  productId: number
  warehouseId?: number
  movementType: string
  sourceDocumentId?: number
  quantityIn?: number
  quantityOut?: number
  unitCost?: number
  movementDate?: string
  /** bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 2.C - salt-okunur,
   * sunucu tarafında çözülen görüntüleme alanları (StockMovementController#toDto). */
  productStockCode?: string
  productName?: string
  unit?: string
  warehouseName?: string
  relatedDocumentNumber?: string
  partyName?: string
  /** bkz. PROGRESS madde 139 - eski "Stok Hareket Logu" ekranından taşınan, ürün bazında
   * kronolojik sırada biriken bakiye. */
  runningBalance?: number
}

// bkz. PROGRESS madde 140 - e-SMM / e-Müstahsil Makbuzu TASLAK→ONAY yaşam döngüsü.
export interface ProfessionalReceipt {
  id?: number
  receiptType: 'SMM' | 'MUSTAHSIL'
  receiptNumber?: string
  receiptDate: string
  partyName: string
  partyTckn?: string
  description?: string
  grossAmount: number
  withholdingRate?: number
  withholdingAmount?: number
  vatRate?: number
  vatAmount?: number
  netPayable?: number
  cashBankAccountId: number
  journalEntryId?: number
  reversalEntryId?: number
  status?: 'DRAFT' | 'POSTED' | 'CANCELLED'
  /** bkz. "Tüm e-Dönüşüm Modülleri" - e-belge yaşam döngüsü (status'tan ortogonal). */
  ettn?: string | null
  /** bkz. PROGRESS madde 153 — GİB Belge No (e-SMM/e-Müstahsil entegrasyonu tamamlanınca otomatik dolar). */
  gibDocumentNumber?: string | null
  edocumentStatus?: 'NONE' | 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED'
  edocumentSentAt?: string | null
  edocumentError?: string | null
  profileType?: string | null
}

/** bkz. "Tüm e-Dönüşüm Modülleri" 1 - GET /api/e-documents/{type}/{id}. */
export interface EDocumentDetail {
  id: number
  documentType: string
  documentId: number
  ettn?: string | null
  gibDocumentNumber?: string | null
  envelopeId?: string | null
  gibStatusCode?: number | null
  gibStatusMessage?: string | null
  profileType?: string | null
  providerCode?: string | null
  hasOutgoingXml: boolean
  hasSignedXml: boolean
  hasOfficialHtml: boolean
  lastSentAt?: string | null
  lastQueryAt?: string | null
}

export interface CashBankAccount {
  id?: number
  companyId?: number
  accountName: string
  accountType?: 'KASA' | 'BANKA' | 'POS'
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  bankName?: string
  branchNo?: string
  accountNo?: string
  iban?: string
  accountCode?: string
  currentBalance?: number
  // POS'a ozgu alanlar (bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 1)
  linkedBankAccountId?: number
  linkedBankAccountName?: string
  commissionRate?: number
  commissionVatRate?: number
  valorDays?: number
  commissionExpenseAccountCode?: string
  commissionVatAccountCode?: string
  /** Bu kartın varsayılan olduğu kullanımlar: SALES_STANDARD, POS, VAN_SALES, PURCHASE_PAYMENT */
  defaultUsages?: string[]
}

export interface CheckNote {
  id?: number
  companyId?: number
  instrumentType: 'CEK' | 'SENET'
  direction: 'ALINAN' | 'VERILEN'
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  instrumentNumber?: string
  bankName?: string
  dueDate: string
  amount: number
  status?: string
  cashBankAccountId?: number
  journalEntryId?: number
  journalEntryNumber?: string
}

/** bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu). */
export interface AccountMappingRule {
  id?: number
  partyType: 'CUSTOMER' | 'SUPPLIER'
  dimensionType: 'CARI' | 'CARI_GRUBU'
  dimensionValueId: number
  /** Salt-okunur: cari/grup adı. */
  dimensionValueLabel?: string
  targetAccountCode: string
  /** Salt-okunur: hedef hesabın hesap planındaki adı. */
  targetAccountName?: string
  isActive?: boolean
}

/** bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Ürün/Ürün Kategorisi × 600/621/153 Hesap
 * Yönlendirmesi). {@link AccountMappingRule} İLE AYNI desen, farkı `partyType` yerine `baseCode`
 * (hangi hesap rolü - "600"/"621"/"153") taşıması. */
export interface ProductAccountMapping {
  id?: number
  dimensionType: 'URUN' | 'URUN_KATEGORISI'
  dimensionValueId: number
  /** Salt-okunur: ürün/kategori adı. */
  dimensionValueLabel?: string
  baseCode: '600' | '621' | '153'
  targetAccountCode: string
  /** Salt-okunur: hedef hesabın hesap planındaki adı. */
  targetAccountName?: string
  isActive?: boolean
}

/** bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi. */
export interface VatRateAccountMapping {
  id?: number
  baseCode: string
  ratePercent: number
  targetAccountCode: string
  /** Salt-okunur: hedef hesabın hesap planındaki adı. */
  targetAccountName?: string
  isActive?: boolean
}

export interface ChartOfAccount {
  id?: number
  accountCode: string
  accountName: string
  parentCode?: string
  accountType?: string
  /** bkz. GÖREV bölüm 1 (madde 47) - 'GRUP' | 'SINIF' | 'ANA_HESAP' | 'ALT_HESAP'. */
  accountLevel?: string
  isActive?: boolean

  /** PHASE 1 (Muhasebe Altyapısı) - 'DEBIT' | 'CREDIT'. */
  normalBalance?: string
  /** PHASE 1 - 'DONEN_VARLIK' | 'DURAN_VARLIK' | 'KV_YABANCI_KAYNAK' | 'UV_YABANCI_KAYNAK' |
   * 'OZKAYNAK' | undefined (Gelir Tablosu hesabı, bilanço dışı). */
  financialStatementClass?: string
  isSelectable?: boolean

  /** PHASE 2 (Muhasebe Altyapısı) - salt-okunur, sunucu tarafında hesaplanır. */
  effectiveActive?: boolean
  hasChildren?: boolean
  isDeletable?: boolean
}

/** PHASE 1 (Muhasebe Altyapısı) - bkz. PHASE 0 raporu §7. */
export interface FiscalYear {
  id?: number
  startDate: string
  endDate: string
  /** 'OPEN' | 'CLOSED' | 'LOCKED'. */
  status?: string
  createdAt?: string
  /** `/close` yanıtında dolu - bkz. FiscalYearClosingService. Gerçek bir KAPANIŞ fişi
   * üretildiyse fiş numarası; net sonuç sıfırsa (kapatılacak P&L hareketi yoksa) undefined. */
  closingEntryNumber?: string
  closingNetResult?: number
  /** bkz. PROGRESS madde 127 - e-Defter Management Engine. */
  year?: number
  edefterEnabled?: boolean
  uploadPreference?: string
  edefterStartDate?: string
}

export interface ChartOfAccountImportResult {
  importedCount: number
  errors: { row: number; message: string }[]
  /** PHASE 2 (Muhasebe Altyapısı) - Import Wizard "Preview" adımı. */
  dryRun?: boolean
  preview?: { accountCode: string; accountName: string; accountLevel: string; parentCode?: string; newAccount: boolean }[]
}

export interface JournalEntryLine {
  accountCode: string
  /** bkz. GÖREV bölüm 3.B.2 (madde 47) - salt-okunur, hesap kodu secilince otomatik dolar. */
  accountName?: string
  description?: string
  debit: number
  credit: number
  /** bkz. GÖREV bölüm 3.B.4 - 'FATURA' | 'CEK' | 'MAKBUZ' | 'DEKONT' | 'Z_RAPORU' | 'DIGER'. */
  documentType?: string
  documentDate?: string
  documentNumber?: string
  /** bkz. GÖREV bölüm 3.B.6 - 'CUSTOMER' | 'SUPPLIER' (hesap kodu 120/320 onekine gore). */
  partyType?: string
  partyId?: number
}

export interface JournalEntry {
  id?: number
  entryNumber?: string
  entryDate: string
  /** bkz. GÖREV bölüm 3.A (madde 47) - 'ACILIS' | 'TAHSIL' | 'TEDIYE' | 'MAHSUP' | 'KAPANIS' | 'OTOMATIK'. */
  entryType?: string
  /** bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Fiş Tipi:
   * 'ACILIS' | 'TAHSIL' | 'TEDIYE' | 'MAHSUP' | 'KAPANIS'. "Fiş Tipi" sütunu bunu okur. */
  voucherType?: string
  /** PHASE 1 (Muhasebe Altyapısı) - 'DRAFT' | 'POSTED' | 'CANCELLED'. */
  status?: string
  description?: string
  lines: JournalEntryLine[]

  /** bkz. GÖREV bölüm 1 (madde 48) - "BELGE NO / KAYNAK" cross-navigation; salt-okunur. */
  sourceEvent?: string
  sourceDocumentId?: number
  sourceDocumentNumber?: string
  /** bkz. GÖREV bölüm 1 - "SATIR (HESAPLAR)" ve "TUTAR" sütunları için hazır özet. */
  lineAccountCodes?: string[]
  totalAmount?: number
  /** bkz. GÖREV bölüm 2.4 (Denetim İzi) - salt-okunur. */
  createdByName?: string
  createdAt?: string
  /** bkz. GÖREV bölüm 5.C (madde 48) - Ters Kayıt (Storno) izlenebilirliği. */
  reversalOfEntryId?: number
  reversalOfEntryNumber?: string
  isReversed?: boolean
  /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
   * prompt bölüm 8/9 - `isReversed=true` iken BU fişi storno eden fişin kendi no/id'si. */
  reversalEntryNumber?: string
  reversalEntryId?: number
}

/** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt. */
export interface PosReceiptItem {
  id?: number
  productId: number
  stockCode?: string
  productName?: string
  unit?: string
  quantity: number
  unitPrice: number
  vatRate: number
  discountType?: 'AMOUNT' | 'PERCENT'
  discountValue?: number
  netAmount?: number
  vatAmount?: number
  lineTotal?: number
}

export interface PosReceipt {
  id?: number
  receiptNumber?: string
  saleDatetime?: string
  warehouseId: number
  warehouseName?: string
  // bkz. PROGRESS madde 136 - çoklu kasa + gün sonu.
  registerId?: number
  registerName?: string
  shiftId?: number
  corporateEinvoice?: boolean
  dayEnded?: boolean
  customerId: number
  customerName?: string
  cashierUserId?: number
  cashierName?: string
  paymentType: 'NAKIT' | 'KREDI_KARTI' | 'PARCALI'
  cashAmount?: number
  cardAmount?: number
  receivedCashAmount?: number
  changeAmount?: number
  cashAccountId?: number
  cashAccountName?: string
  cardAccountId?: number
  cardAccountName?: string
  cashPaymentId?: number
  cardPaymentId?: number
  netTotal?: number
  vatTotal?: number
  discountTotal?: number
  grandTotal?: number
  status?: 'SATILDI' | 'IPTAL'
  invoiceStatus?: 'FATURALANMADI' | 'FATURALANDI'
  invoiceId?: number
  invoiceNumber?: string
  items: PosReceiptItem[]
}

export interface Invoice {
  id?: number
  companyId?: number
  invoiceNumber?: string
  customerId?: number
  warehouseId?: number
  invoiceDate: string
  dueDate?: string
  paymentType?: 'CASH' | 'CREDIT'
  status?: string
  /** bkz. GÖREV bölüm 7 (madde 46) - 'NONE' | 'PENDING' | 'CONFIRMED' | 'REJECTED'. */
  efaturaStatus?: string
  /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" gerekçesi. */
  approvalRejectionReason?: string
  netTotal?: number
  vatTotal?: number
  grandTotal?: number
  /** bkz. PROGRESS madde 132 FAZ A - tevkifat / istisna / döviz / dip iskonto / e-Arşiv internet satış. */
  withholdingTaxTotal?: number
  payableTotal?: number
  taxExemptionReasonCode?: string
  taxExemptionReason?: string
  exchangeRate?: number
  headerDiscountAmount?: number
  /** bkz. PROGRESS madde 143 FAZ 3 - eşiği geçince otomatik uygulanan sepet kampanyası (salt-okunur, sunucu). */
  basketCampaignId?: number
  basketCampaignDiscountAmount?: number
  /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV toplamı (salt-okunur) + konaklama vergisi. */
  specialTaxTotal?: number
  applyAccommodationTax?: boolean
  accommodationTaxRate?: number
  accommodationTaxAmount?: number
  deliveryTerms?: string
  paymentMeansCode?: string
  earsivSiteUrl?: string
  earsivPaymentMethod?: string
  earsivPaymentAgent?: string
  earsivPaymentDate?: string
  earsivCarrierVkn?: string
  earsivCarrierName?: string
  earsivShipmentDate?: string
  source?: 'STANDARD' | 'POS' | 'VAN_SALES'
  carrierCompany?: string
  driverName?: string
  vehiclePlate?: string
  invoiceProfile?: string
  invoiceType?: string
  invoiceTypeId?: number
  waybillNumber?: string
  /** bkz. GÖREV bölüm 4 (madde 48) - "İrsaliye Bilgisi Ekle" toggle'ının İrsaliye Tarihi alanı. */
  waybillDate?: string
  orderNumber?: string
  contractNumber?: string
  billingAddressId?: number
  /** bkz. PROGRESS.md madde 39 - fatura Para Birimi + e-Faturada gorunecek Not/Aciklama. */
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  notes?: string
  /** bkz. GÖREV bölüm 3/4 (madde 48) - "📄 Faturalaştır" akışı; yalnızca istek alanı, kalıcı değil. */
  sourceDeliveryNoteIds?: number[]
  items: InvoiceItem[]

  /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülen görüntüleme alanları. */
  gibEttn?: string
  /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (örn. FAT2026000000086). */
  gibInvoiceNumber?: string
  /** bkz. PROGRESS madde 153 — İADE tipli faturada iade edilen orijinal faturanın id'si
   * (GİB cac:BillingReference için ZORUNLU). */
  originalInvoiceId?: number
  /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
   * EKRANLARI REFACTORING" master prompt bölüm 1 "Statü Güncellemesi" - salt-okunur, türetilmiş
   * 'NONE' | 'PARTIAL' | 'FULL' etiketi. */
  returnStatus?: 'NONE' | 'PARTIAL' | 'FULL'
  customerTaxNumber?: string
  customerTaxOffice?: string
  billingAddressText?: string
  linkedDeliveryNoteId?: number
  linkedDeliveryNoteNumber?: string
  /** bkz. Yevmiye Fişi Detayı QuickDetailDrawer'ı - TÜM bağlı İrsaliye id'leri (bir fatura
   * birden fazla İrsaliye'den "Faturalaştır" ile oluşabilir). */
  linkedDeliveryNoteIds?: number[]
  /** bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
   * prompt bölüm 4.1/4.3 - `linkedDeliveryNoteIds` ile AYNI sırada, insan-okur numaralar. */
  linkedDeliveryNoteNumbers?: string[]
  /** bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt bölüm
   * 3 (V48) - salt-okunur, 'ACIK' | 'KAPALI' (bkz. InvoicePaymentStatusService). */
  paymentStatus?: 'ACIK' | 'KAPALI'
  remainingBalance?: number
  /** bkz. kullanıcının "gerçek UBL-TR XML... entegratöre POST" talimatı - son gönderim
   * denemesinin hata metni/zamanı (başarılı gönderimde `efaturaSendError` boşalır). */
  efaturaSendError?: string
  efaturaSentAt?: string
  /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - EInvoiceStateResolver'dan türetilen,
   * salt-okunur 7 değerli TEK durum: 'TASLAK' | 'KAYDEDILDI' | 'ONAYLANDI' |
   * 'CEVAP_BEKLENIYOR' | 'GIB_ONAYLANDI' | 'GIB_REDDEDILDI' | 'IPTAL_EDILDI'. */
  eInvoiceState?: string
  isLocked?: boolean
  /** bkz. PROGRESS madde 114 bölüm 4.3 - GİB onayında eşleşen yevmiye otomasyon kuralı yoksa
   * "Uygun yevmiye otomasyon kuralı bulunamadı" (yalnızca confirm-efatura yanıtında). */
  journalWarning?: string
  /** bkz. PROGRESS madde 163 - `eInvoiceState==='CEVAP_BEKLENIYOR'` iken Uyumsoft'un ham durumunun
   * Türkçe karşılığı ("Kuyrukta", "GİB'e İletildi" vb.) - salt bilgilendirme, iş kararını etkilemez. */
  gibStatusMessage?: string
  relatedDocuments?: RelatedDocument[]
}

/** bkz. PROGRESS.md madde 39 - PurchaseInvoiceFormPage'de yerel/tekrar eden interface'ler yerine
 * ortak tip (yeni Fatura Listesi/PurchaseInvoiceListPage de bunu kullanir). */
export interface PurchaseInvoiceItem {
  productId: number
  quantity: number
  unitPrice: number
  vatRate: number
  /** bkz. V231 - InvoiceItem.vatRateId ile AYNI ilke. */
  vatRateId?: number
  /** bkz. test.md ALS-01 (madde 242 FAZ 4) - PurchaseOrderItem ile SİMETRİK 3 kademeli + sabit
   * tutar iskonto (Belge Çağır ile taşınır, manuel de girilebilir). */
  discount1?: number
  discount2?: number
  discount3?: number
  discountAmount?: number
  /** bkz. test.md ALS-02 (madde 242 FAZ 4) - InvoiceItem (Satış) ile SİMETRİK; backend zaten
   * hesaplıyordu, sadece bu ekranda hiç alan yoktu. */
  withholdingCode?: string
  withholdingNumerator?: number
  withholdingDenominator?: number
  withholdingTaxAmount?: number
  lineTotal?: number
  /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - mal kabulde lot/seri/SKT. */
  lotNo?: string
  serialNo?: string
  productionDate?: string
  expiryDate?: string
  supplierBatchRef?: string
  /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItem.unitMultiplier ile AYNI. */
  unitMultiplier?: number
  /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
  unitCode?: string
  isSecondaryUnit?: boolean
  /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde fiili toplam ağırlık. */
  catchWeight?: number
  /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülür. */
  stockCode?: string
  productName?: string
  unit?: string
  vatAmount?: number
  /** bkz. InvoiceItem.sourceDespatchId/Number ile AYNI (master prompt bölüm 4.2/4.3). */
  sourceDespatchId?: number
  sourceDespatchNumber?: string
  /** bkz. PROGRESS madde 161 FAZ 2 - InvoiceItem.sourceOrderItemId/sourceDeliveryNoteItemId ile
   * SİMETRİK (satın alma "Belge Çağır" paritesi). */
  sourceOrderItemId?: number
  sourceDeliveryNoteItemId?: number
  /** bkz. PROGRESS madde 161 FAZ 3 - kur dönüşümü denetim izi: kaynak belge hedeften farklı para
   * biriminde ise doldurulur (unitPrice hedef para birimine çevrilmiş tutardır). */
  originalCurrency?: string
  originalUnitPrice?: number
  /** bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi, salt-okunur. */
  sourceDocLabel?: string
  /** bkz. PROGRESS madde 194 - "Konsinye Al": InvoiceItem.isConsignmentSettlement ile AYNI
   * (madde 173), PURCHASE/IN yönünde simetriği. */
  isConsignmentSettlement?: boolean
}

export interface PurchaseInvoice {
  id?: number
  companyId?: number
  invoiceNumber?: string
  supplierId?: number
  warehouseId?: number
  invoiceDate: string
  dueDate?: string
  status?: string
  /** bkz. GÖREV bölüm 7 (madde 46) - 'NONE' | 'PENDING' | 'CONFIRMED' | 'REJECTED'. */
  efaturaStatus?: string
  /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" gerekçesi. */
  approvalRejectionReason?: string
  netTotal?: number
  vatTotal?: number
  grandTotal?: number
  invoiceProfile?: string
  invoiceType?: string
  invoiceTypeId?: number
  waybillNumber?: string
  /** bkz. GÖREV bölüm 4 (madde 48) - "İrsaliye Bilgisi Ekle" toggle'ının İrsaliye Tarihi alanı. */
  waybillDate?: string
  orderNumber?: string
  contractNumber?: string
  currency?: string
  /** bkz. V230 - master_data_items(CURRENCY).id, id KULLANICI UI'INDA GOSTERILMEZ (sadece kod/ad). */
  currencyId?: number
  notes?: string
  /** bkz. GÖREV bölüm 3/4 (madde 48) - InvoiceDto.sourceDeliveryNoteIds ile AYNI. */
  sourceDeliveryNoteIds?: number[]
  /** bkz. PROGRESS madde 161 FAZ 2 - InvoiceDto.sourceOrderIds ile AYNI (yalnızca istek). */
  sourceOrderIds?: number[]
  items: PurchaseInvoiceItem[]

  /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülen görüntüleme alanları. */
  gibEttn?: string
  /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (satış ile SİMETRİK). */
  gibInvoiceNumber?: string
  /** bkz. PROGRESS madde 153 — İADE tipli alış faturasında iade edilen orijinal faturanın id'si. */
  originalInvoiceId?: number
  /** bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 1 - InvoiceDto.returnStatus
   * ile AYNI (SİMETRİK). */
  returnStatus?: 'NONE' | 'PARTIAL' | 'FULL'
  supplierTaxNumber?: string
  supplierTaxOffice?: string
  linkedDeliveryNoteId?: number
  linkedDeliveryNoteNumber?: string
  linkedDeliveryNoteIds?: number[]
  linkedDeliveryNoteNumbers?: string[]
  /** bkz. Invoice.paymentStatus/remainingBalance ile AYNI (V48). */
  paymentStatus?: 'ACIK' | 'KAPALI'
  remainingBalance?: number
  /** bkz. Invoice.efaturaSendError/efaturaSentAt ile AYNI. */
  efaturaSendError?: string
  efaturaSentAt?: string
  /** bkz. Invoice.eInvoiceState/isLocked ile AYNI. */
  eInvoiceState?: string
  isLocked?: boolean
  /** bkz. PROGRESS madde 114 bölüm 4.3 - GİB onayında eşleşen yevmiye otomasyon kuralı yoksa
   * "Uygun yevmiye otomasyon kuralı bulunamadı" (yalnızca confirm-efatura yanıtında). */
  journalWarning?: string
  /** bkz. Invoice.gibStatusMessage ile AYNI (PROGRESS madde 163). */
  gibStatusMessage?: string
  relatedDocuments?: RelatedDocument[]
}

/** PHASE 4 (Muhasebe Altyapısı) - bkz. GÖREV bölüm 28-33 (Mizan). Eski `totalDebit`/
 * `totalCredit`/`balance` (tek sütun) yapısı YERİNE Açılış/Dönem/Bakiye 6 sütunu. */
export interface TrialBalanceRow {
  accountCode: string
  accountName: string
  accountType?: string
  /** 'GRUP' | 'SINIF' | 'ANA_HESAP' | 'ALT_HESAP'. */
  accountLevel?: string
  /** 'DEBIT' | 'CREDIT'. */
  normalBalance?: string
  openingDebit: number
  openingCredit: number
  periodDebit: number
  periodCredit: number
  balanceDebit: number
  balanceCredit: number
  reverseBalanceWarning?: boolean
}

export interface TrialBalanceResponse {
  rows: TrialBalanceRow[]
  totalOpeningDebit: number
  totalOpeningCredit: number
  totalPeriodDebit: number
  totalPeriodCredit: number
  totalBalanceDebit: number
  totalBalanceCredit: number
  balanced: boolean
}

/** PHASE 5 (Muhasebe Altyapısı) - bkz. GÖREV bölüm 34-41 (Bilanço). */
export interface BalanceSheetRow {
  accountCode: string
  accountName: string
  /** 'SINIF' | 'ANA_HESAP' | 'ALT_HESAP' (bkz. detailLevel). */
  accountLevel?: string
  amount: number
  /** true ise gerçek bir hesaba değil, dinamik enjekte edilen 590/591 satırına karşılık gelir. */
  synthetic?: boolean
  /** bkz. GÖREV bölüm 15 (madde 63) - detailLevel='TUMU' iken bu Ana Hesap satırının
   * ALT_HESAP çocukları (ağaç/accordion görünümü). */
  children?: BalanceSheetRow[]
}

export interface BalanceSheetSection {
  /** FinancialStatementClass adı: 'DONEN_VARLIK' | 'DURAN_VARLIK' | 'KV_YABANCI_KAYNAK' |
   * 'UV_YABANCI_KAYNAK' | 'OZKAYNAK'. */
  classCode: string
  title: string
  rows: BalanceSheetRow[]
  subtotal: number
}

export interface BalanceSheetResponse {
  asOfDate: string
  /** 'OZET' | 'DETAYLI'. */
  detailLevel: string
  aktifSections: BalanceSheetSection[]
  pasifSections: BalanceSheetSection[]
  totalAktif: number
  totalPasif: number
  balanced: boolean
  difference: number
  /** 'CLOSING_ENTRY' | 'DYNAMIC_INJECTED' | 'NONE'. */
  netResultSource: string
  netResultAmount?: number
}

/** PHASE 6 (Muhasebe Altyapısı) - bkz. GÖREV bölüm 42-45 (Gelir Tablosu waterfall). */
export interface IncomeStatementLine {
  /** TDHP 2 haneli SINIF önekiı (örn. '60') ya da ara toplam satırlarında undefined. */
  code?: string
  label: string
  amount: number
  subtotal?: boolean
}

export interface IncomeStatementResponse {
  startDate: string
  endDate: string
  lines: IncomeStatementLine[]
  /** Dönem Net Kârı/Zararı - Bilanço'nun `netResultAmount`ı ile (AYNI periyot için) TUTARLI olmalıdır. */
  netResult: number
}

/** PHASE 7 (Muhasebe Altyapısı) - bkz. GÖREV bölümü (Muavin Defter). Eski sürüm yalnızca
 * entryNumber/entryDate/description/debit/credit taşıyordu (tarih aralığı/devir bakiyesi/
 * running balance/karşı hesap YOKTU). */
export interface LedgerLine {
  entryNumber: string
  entryDate: string
  entryType?: string
  description?: string
  documentType?: string
  documentNumber?: string
  debit: number
  credit: number
  counterAccount?: string
  balanceDebit: number
  balanceCredit: number
}

/** PHASE 8 (Muhasebe Altyapısı) - bkz. GÖREV bölümü (Yevmiye Defteri / Journal Book). Mevcut
 * `/accounting/transactions` (Muhasebe Hareketleri) İLE KARIŞTIRILMASIN - bu, yalnızca POSTED
 * fişlerin, KESİN tarih+fiş no sıralı, SATIR bazında yasal Yevmiye Defteri dökümüdür. */
/** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.B) -
 * `GET /api/returns/prefill` yanıtı. */
export interface ReturnPrefillItem {
  productId: number
  productName?: string
  unit?: string
  soldQuantity: number
  previouslyReturnedQuantity: number
  unitPrice: number
  vatRate: number
}

export interface ReturnPrefill {
  originalInvoiceId: number
  invoiceNumber?: string
  invoiceDate?: string
  partyId?: number
  partyName?: string
  partyTaxNumber?: string
  warehouseId?: number
  items: ReturnPrefillItem[]
}

export interface JournalBookLine {
  sequenceNo: number
  entryNumber: string
  entryDate: string
  entryType?: string
  description?: string
  accountCode: string
  accountName: string
  debit: number
  credit: number
}

export interface JournalBookResponse {
  startDate: string
  endDate: string
  lines: JournalBookLine[]
  totalDebit: number
  totalCredit: number
  balanced: boolean
}

export interface LedgerResponse {
  accountCode: string
  accountName: string
  /** 'DEBIT' | 'CREDIT'. */
  normalBalance?: string
  startDate: string
  endDate: string
  openingDebit: number
  openingCredit: number
  lines: LedgerLine[]
  totalDebit: number
  totalCredit: number
  closingDebit: number
  closingCredit: number
}

/** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt - eski InventoryValuationRow/StockTurnoverRow/
 * DeadStockRow (Envanter Değeri/Stok Devir Hızı/Ölü Stok) TAMAMEN kaldırıldı, yerine aşağıdaki
 * 3 rapor geldi (Ekran 1/2/3). */
export interface CurrentStockStatusRow {
  productId: number
  stockCode?: string
  productName: string
  unit?: string
  categoryId?: number
  warehouseId?: number
  warehouseName?: string
  qtyPhysical: number
  qtyReserved: number
  qtyAvailable: number
  costAvg: number
  totalValue: number
}

export interface ReorderAlertRow {
  productId: number
  stockCode?: string
  productName: string
  unit?: string
  warehouseId?: number
  warehouseName?: string
  qtyPhysical: number
  qtyReserved: number
  qtyAvailable: number
  minLimit: number
  qtyOnWay: number
  shortageQty: number
}

export interface StockMovementLogRow {
  id: number
  productId: number
  stockCode?: string
  productName: string
  warehouseId?: number
  warehouseName?: string
  movementType: string
  sourceDocumentId?: number
  quantityIn?: number
  quantityOut?: number
  unitCost?: number
  movementDate?: string
  runningBalance: number
}

export interface CashFlowRow {
  date: string
  expectedInflow: number
  expectedOutflow: number
}

/** bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.C (Ekran 3 - Kasa &
 * Banka Anlık Bakiye). */
export interface CashBankBalanceRow {
  accountId: number
  accountName: string
  accountCode?: string
  accountType: string
  detail?: string
  currency: string
  originalBalance: number
  exchangeRate: number
  tryEquivalent: number
}

/** bkz. master prompt bölüm 2.D (Ekran 4 - Gelir-Gider ve Özet Gelir Tablosu). */
export interface ProfitLossStatementLine {
  code?: string
  label: string
  amount: number
  comparisonAmount?: number
  subtotal: boolean
}

export interface ProfitLossStatementResponse {
  startDate: string
  endDate: string
  comparisonStartDate?: string
  comparisonEndDate?: string
  lines: ProfitLossStatementLine[]
  netSales: number
  cogs: number
  grossProfit: number
  grossMarginPct: number
  operatingExpenses: number
  netProfit: number
}

export interface SupplierSummaryRow {
  supplierId: number
  supplierName: string
  invoiceCount: number
  totalAmount: number
}

// bkz. PROGRESS.md madde 69 (GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET
// YENİ RAPOR EKRANININ EKLENMESİ") - Rapor 1: Müşteri Bazlı Satış Analizi (B2B).
export interface B2bSalesKpi {
  grossSalesAmount: number
  discountAmount: number
  discountPercentOfSales: number
  returnAmount: number
  returnPercentOfSales: number
  netRevenue: number
  invoiceCount: number
  // bkz. PROGRESS madde 136 MODÜL 2
  activeCustomerCount: number
  revenuePerCustomer: number
}

export interface B2bSalesRow {
  customerId: number
  customerCode: string
  customerName: string
  customerGroupName: string | null
  salesmanCode: string | null
  invoiceCount: number
  grossAmount: number
  discountAmount: number
  returnAmount: number
  netAmount: number
  sharePercent: number
  abcClass: 'A' | 'B' | 'C' | null
}

export interface B2bChartPoint {
  label: string
  netRevenue: number
  sharePercent: number
}

export interface B2bSalesAnalysisResponse {
  kpi: B2bSalesKpi
  rows: B2bSalesRow[]
  totalElements: number
  page: number
  size: number
  currency: string
  salesRepPerformance: B2bChartPoint[]
  segmentBreakdown: B2bChartPoint[]
}

export interface B2bCustomerDrillDown {
  categories: { category: string; netAmount: number }[]
  invoices: B2bCustomerInvoiceRow[]
  overdueRisk: { overdueAmount: number; oldestDueDate: string | null; openAmount: number }
}

export interface B2bCustomerInvoiceRow {
  invoiceId: number
  invoiceNumber: string
  invoiceDate: string
  paymentType: string | null
  currency: string
  netAmount: number
  netAmountConverted: number
}

// Rapor 2: Müşteri Alacak ve Yaşlandırma Raporu.
export interface AgingKpi {
  totalOpenReceivable: number
  notYetDueReceivable: number
  overdueReceivable: number
  highRisk90PlusReceivable: number
}

export interface AgingRow {
  customerId: number
  customerCode: string
  customerName: string
  riskLimit: number
  riskLimitExceeded: boolean
  totalBalance: number
  notYetDue: number
  bucket1_30: number
  bucket31_60: number
  bucket61_90: number
  bucket90Plus: number
  avgOverdueDays: number
}

export interface AgingAnalysisResponse {
  kpi: AgingKpi
  rows: AgingRow[]
}

export interface AgingInvoiceDrilldownRow {
  invoiceId: number
  invoiceNumber: string
  dueDate: string
  overdueDays: number
  remainingBalance: number
}

export interface PosReceiptRow {
  id: number
  receiptNumber: string
  saleDatetime: string
  paymentType: string
  grossAmount: number
}

export interface StoreOption {
  id: number
  storeCode: string
  storeName: string
}

export interface PosTerminalOption {
  id: number
  storeId: number
  terminalCode: string
  terminalName: string
}

export interface UserLookupOption {
  id: number
  fullName: string | null
  role: string | null
}

// bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
// prompt - Satın Alma > Raporlar altına eklenen 2 yeni rapor.
export interface SupplierAgingKpi {
  totalOpenPayable: number
  notYetDuePayable: number
  overduePayable: number
  highRisk90PlusPayable: number
}

export interface SupplierAgingRow {
  supplierId: number
  supplierCode: string
  supplierName: string
  totalPayable: number
  notYetDue: number
  bucket1_30: number
  bucket31_60: number
  bucket61_90: number
  bucket90Plus: number
  avgOverdueDays: number
}

export interface SupplierAgingAnalysisResponse {
  kpi: SupplierAgingKpi
  rows: SupplierAgingRow[]
}

export interface SupplierPurchaseKpi {
  grossPurchaseAmount: number
  discountAmount: number
  discountPercentOfPurchases: number
  returnAmount: number
  netPurchaseVolume: number
  invoiceCount: number
}

export interface SupplierPurchaseRow {
  supplierId: number
  supplierCode: string
  supplierName: string
  supplierGroupName: string | null
  invoiceCount: number
  grossAmount: number
  discountAmount: number
  returnAmount: number
  netAmount: number
  sharePercent: number
}

export interface SupplierPurchaseAnalysisResponse {
  kpi: SupplierPurchaseKpi
  rows: SupplierPurchaseRow[]
  currency: string
}

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6 - Şoför Kartı Yönetimi. */
export interface Driver {
  id?: number
  driverFullName: string
  driverNationalId: string
  defaultPlate: string
  carrierType: 'SIRKET' | 'SAHIS'
  carrierTitle: string
  carrierTaxOrNationalId: string
  isActive?: boolean
}

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğu için salt-okunur şirket profili (`GET /api/company/profile`). */
export interface CompanyProfile {
  id: number
  name: string
  taxNumber?: string
  taxOffice?: string
  address?: string
  phone?: string
  fax?: string
  email?: string
  website?: string
  buildingNumber?: string
  naceCode?: string
  legalType?: string
  kepAddress?: string
  hasMaliMuhur?: boolean
  accountantName?: string
  accountantEngagement?: string
  accountantPhone?: string
  accountantEmail?: string
  accountantBuildingNo?: string
  accountantStreet?: string
  accountantCity?: string
  accountantZip?: string
  accountantCountry?: string
  mersisNo?: string
  tradeRegistryNo?: string
  /** bkz. PROGRESS madde 153 — e-Belge / fatura PDF markası için firma logosu (tam data URI);
   * boşsa VertiCore ürün logosu kullanılır. */
  logoDataUri?: string
  /** bkz. madde 159 (V165) — öncesinde DTO'da hiç yoktu, entity'de vardı ama dönülmüyordu. */
  iban?: string
  city?: string
  district?: string
  postalCode?: string
  defaultCurrency?: string
  /** bkz. madde 159 (V165) — GİB UBL-TR Country; öncesinde sendToGib'te hardcoded "Türkiye" idi. */
  country?: string
  /** bkz. madde 160 devam — "Şirketler" tablosu, salt-okunur (PUT isteğinde yok sayılır). */
  createdAt?: string
  userCount?: number
  eDonusumStatus?: string
  /** Şifresini henüz belirlememiş (davet bekleyen) ilk kullanıcı - yoksa null. */
  pendingInviteUsername?: string | null
  pendingInviteExpired?: boolean | null
}

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
 * prompt bölüm 3.A (Personel Listesi). */
export interface Employee {
  id?: number
  employeeNo?: string
  /** bkz. UI Standardizasyon turu - `employeeNo` ("Sicil No") ve `sgkRegistrationNo`'dan
   * TAMAMEN BAĞIMSIZ, opsiyonel bir tanımlayıcı alan. */
  personnelNo?: string
  fullName: string
  tckn?: string
  iban?: string
  department?: string
  jobTitle?: string
  /** bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt -
   * eskiden sabit union'du; artık HR_EMPLOYMENT_TYPE master verisinden (bkz. useMasterData)
   * beslenen serbest bir koddur (admin yeni türler ekleyebilir). */
  employmentType?: string
  hireDate: string
  terminationDate?: string
  /** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
   * bölüm 4 (madde 86) - "İşten Çıkar" onay popup'ının artık aldığı neden. */
  terminationReason?: string
  status?: 'ACTIVE' | 'TERMINATED'
  baseNetSalary?: number
  // bkz. PROGRESS madde 132 FAZ A - yasal bordro özlük
  salaryType?: 'GROSS' | 'NET'
  grossSalary?: number
  disabilityDegree?: number
  besStatus?: 'DAHIL' | 'CAYDI' | 'HARIC'
  sgkRegistrationNo?: string
  maritalStatus?: 'EVLI' | 'BEKAR'
  childCount?: number
  spouseWorking?: boolean
  birthDate?: string
  gender?: 'E' | 'K'
  occupationCode?: string
  // bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-001] / [TC-BORDRO-012/013/014])
  costCenterCode?: string
  mealAllowanceDaily?: number
  transportAllowanceDaily?: number
  sgkIncentiveCode?: string
  sgkExitCode?: string
  privatePensionRate?: number
  phone?: string
  email?: string
  onLeaveToday?: boolean
  remainingAnnualLeaveDays?: number
  /** bkz. GÖREV bölüm 2.A (madde 86) - "İletişim & Adres Bilgileri", tam sayfa formun tek
   * POST/PUT payload'ında (PartyAddress ile AYNI desen) taşınır. */
  addresses?: EmployeeAddress[]
}

/** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 2.A - Personel adresleri: `PartyAddress`in (Müşteri/Tedarikçi) küçük, personel-özgü
 * karşılığı (Fatura/Sevkiyat yerine Ev/İş/Acil Durum, ek bir Telefon alanı, TEK bir
 * Varsayılan switch'i). */
export interface EmployeeAddress {
  id?: number
  addressType: 'EV' | 'IS' | 'ACIL_DURUM'
  city?: string
  district?: string
  fullAddress?: string
  phone?: string
  isDefault?: boolean
}

/** bkz. master prompt bölüm 3.A - "Sözleşme & Dosya Yükleme". */
export interface EmployeeDocument {
  id?: number
  employeeId: number
  docType: 'EHLIYET' | 'KIMLIK' | 'SOZLESME' | 'ADLI_SICIL' | 'DIGER'
  fileName: string
  contentType?: string
  fileSize?: number
  uploadedAt?: string
}

/** bkz. master prompt bölüm 3.B (İzin Talepleri Listesi). */
export interface LeaveRequest {
  id?: number
  employeeId: number
  employeeName?: string
  /** bkz. Employee.employmentType ile AYNI dönüşüm - eskiden sabit union'du, artık
   * HR_LEAVE_TYPE master verisinden beslenen serbest bir koddur. */
  leaveType: string
  startDate: string
  endDate: string
  totalDays?: number
  netDays?: number
  status?: 'BEKLIYOR' | 'ONAYLANDI' | 'REDDEDILDI'
  reason?: string
}

/** bkz. master prompt bölüm 3.C (Aylık Bordro & Maaş Tahakkuk Listesi). */
export interface PayrollLine {
  id?: number
  payrollPeriodId?: number
  employeeId: number
  employeeName?: string
  department?: string
  netSalary: number
  overtimeBonus: number
  sgkEmployer: number
  taxWithholding: number
  advanceDeduction: number
  missingDayDeduction: number
  netPayable: number
  employerCost: number
  iban?: string
  // bkz. PROGRESS madde 132 FAZ A - yasal bordro kırılımı (brütten hesap)
  grossSalary?: number
  sgkEmployee?: number
  unemploymentEmployee?: number
  unemploymentEmployer?: number
  incomeTaxBase?: number
  incomeTaxBaseCumulative?: number
  incomeTax?: number
  stampTax?: number
  minwageIncomeTaxExemption?: number
  minwageStampTaxExemption?: number
  disabilityDeduction?: number
  besDeduction?: number
  garnishmentDeduction?: number
  privateInsuranceDeduction?: number
  bonus?: number
  workedDays?: number
  missingDays?: number
  missingDayReasonCode?: string
  overtime50Hours?: number
  overtime100Hours?: number
  overtimeAmount?: number
  // bkz. UI Standardizasyon turu (İK modülü Faz 1) - motor zaten hesaplıyordu, DTO'ya hiç
  // kopyalanmadığından buraya hiç ulaşmıyordu (canlı denetimde bulunan bulgu).
  mealAllowance?: number
  transportAllowance?: number
  sgkIncentiveAmount?: number
  // bkz. PROGRESS madde 237 FAZ 3 - Genelleştirilmiş Kazanç/Kesinti Kalemi sistemi.
  items?: PayrollLineItem[]
}

/** bkz. PROGRESS madde 237 FAZ 3 - "Bordro Kalem Tanımları" (Kurulum, /hr/setup/
 * payroll-item-definitions): yeni bir yardım/ikramiye/kesinti TİPİ koda dokunmadan tanımlanır. */
export interface PayrollItemDefinition {
  id?: number
  code: string
  name: string
  itemType: 'EARNING' | 'DEDUCTION'
  taxTreatment: 'TAXABLE' | 'FULLY_EXEMPT' | 'EXEMPT_WITH_DAILY_CAP'
  exemptDailyCapParamKey?: string | null
  // bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı": doluysa PayrollJournalBuilder bu
  // kalemi kendi hesabına yönlendirir, boşsa bordronun genel kovalarına gömülü kalmaya devam eder.
  accountCode?: string | null
  isActive?: boolean
  sortOrder?: number
}

/** bkz. PayrollItemDefinition - bir bordro satırına eklenmiş somut kalem. */
export interface PayrollLineItem {
  id?: number
  payrollLineId?: number
  itemDefinitionId: number
  itemDefinitionName?: string
  itemType?: 'EARNING' | 'DEDUCTION'
  amount: number
  taxableAmount?: number
  exemptAmount?: number
  note?: string | null
}

/** bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001]) - aylık puantaj günü. */
export interface PayrollAttendanceDay {
  id?: number
  payrollPeriodId?: number
  employeeId?: number
  workDay: string
  statusCode: string
  sgkAbsenceCode?: string | null
  normalHours: number
  ot50Hours: number
  ot100Hours: number
  nightHours: number
  note?: string | null
}

/** bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017]) - Kıdem/İhbar Tazminatı hesabı. */
export interface SeveranceCalc {
  id?: number
  employeeId: number
  employeeName?: string
  calcDate?: string
  hireDate?: string
  exitDate?: string
  exitReason?: string
  serviceYears?: number
  serviceMonths?: number
  serviceDays?: number
  grossWageBase?: number
  dailyWage?: number
  /** test.md IK-01 - çıplak brüt (NET sözleşmede net'ten brüte çıkılmış) + düzenli yardımlar = giydirilmiş brüt. */
  bareGrossWage?: number
  regularBenefitsMonthly?: number
  /** test.md IK-03 - ihbar/izin gelir vergisinin üstüne eklendiği yıl içi kümülatif GV matrahı. */
  cumulativeTaxBaseBefore?: number
  severanceCeiling?: number
  severanceGross?: number
  severanceStampTax?: number
  severanceNet?: number
  noticeWeeks?: number
  noticeGross?: number
  noticeIncomeTax?: number
  noticeStampTax?: number
  noticeNet?: number
  unusedLeaveDays?: number
  unusedLeaveGross?: number
  unusedLeaveNet?: number
  /** test.md IK-06 - izin ücreti SGK primine tabi: kesinti kırılımı (eski kayıtlarda boş). */
  unusedLeaveSgkEmployee?: number
  unusedLeaveUnemploymentEmployee?: number
  unusedLeaveIncomeTax?: number
  unusedLeaveStampTax?: number
  unusedLeaveSgkEmployer?: number
  unusedLeaveUnemploymentEmployer?: number
  totalNet?: number
  status?: 'DRAFT' | 'POSTED'
  postedJournalEntryId?: number
}

export interface PayrollPeriod {
  id?: number
  periodYear: number
  periodMonth: number
  status?: 'DRAFT' | 'POSTED_TO_FINANCE'
  postedJournalEntryId?: number
  postedAt?: string
  lines?: PayrollLine[]
}

/** bkz. PROGRESS madde 237 FAZ 4 - Kişi bazlı Bordro Fişi (/hr/operations/payroll/lines/:lineId/
 * payslip). `PayrollLineDto`'yu sarmalar + fiş başlığı için şirket/personel bilgilerini ekler. */
export interface PayrollPayslip {
  companyName?: string
  companyTaxNumber?: string
  companyTaxOffice?: string
  companyAddress?: string
  employeeFullName?: string
  employeeTckn?: string
  employeePersonnelNo?: string
  employeeDepartment?: string
  employeeJobTitle?: string
  employeeHireDate?: string
  employeeSgkRegistrationNo?: string
  periodYear: number
  periodMonth: number
  line: PayrollLine
}

/** bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" (/hr/setup/payroll-account-mappings):
 * kişi/departman bazlı bordro hesap eşleştirmesi (Cari/Stok Hesap Bağlantısı İLE AYNI aile). */
export interface PayrollAccountMapping {
  id?: number
  dimensionType: 'PERSONEL' | 'DEPARTMAN' | 'SIRKET'
  dimensionValueId: number
  dimensionValueLabel?: string
  baseCode: string
  baseCodeLabel?: string
  targetAccountCode: string
  targetAccountName?: string
  isActive?: boolean
}

/** bkz. PayrollAccountMapping - GET /api/hr/payroll/account-mappings/roles'ün döndürdüğü sabit
 * rol listesi (PayrollAccountRole.java Java record'unun JSON karşılığı). */
export interface PayrollAccountRole {
  code: string
  label: string
  side: 'DEBIT' | 'CREDIT'
  category: string
  defaultAccountCode: string | null
}

/** bkz. master prompt bölüm 3.D (Personel Maliyet & Departman Analizi). */
export interface HrDepartmentCostRow {
  department: string
  employeeCount: number
  totalNetSalary: number
  totalOvertimePrim: number
  totalSgkAndTax: number
  totalEmployerCost: number
  budgetSharePct: number
}

export interface HrMonthlyTrendRow {
  month: string
  totalEmployerCost: number
}

export interface HrCostAnalysisResponse {
  startDate: string
  endDate: string
  totalCost: number
  avgCostPerEmployee: number
  topDepartment?: string
  topDepartmentCost: number
  overtimeRatioPct: number
  departments: HrDepartmentCostRow[]
  monthlyTrend: HrMonthlyTrendRow[]
}

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt (madde 88, madde 87'nin
 * mimarisini genişletir). Artık `stock_counting_items`teki (append-only, çoklu-personel) TÜM
 * satırların {@link #productId} bazında KONSOLİDE (SUM) hâlidir - eskiden (madde 87) tek bir
 * satıra karşılık gelen `id` alanı kaldırıldı. "Dinamik Stok Görünürlüğü" - {@link
 * #systemQuantity} artık YALNIZCA "tamamlandıktan sonra dolu" DEĞİL: Kör Sayım'da hep boş,
 * Açık Sayım'da sayım sürerken CANLI depo bakiyesini, tamamlandıktan sonra dondurulmuş anlık
 * görüntüyü taşır (bkz. StockCountingService#resolveSystemQuantities). */
export interface StockCountingLine {
  productId: number
  stockCode?: string
  productName?: string
  unit?: string
  barcode?: string
  countedQuantity: number
  systemQuantity?: number
  unitCost?: number
}

/** bkz. GÖREV bölüm 3 "Personel Detayı" - hangi personelin hangi üründen kaç adet saydığı. */
export interface StockCountingParticipantItem {
  userId: number
  userName: string
  productId: number
  stockCode?: string
  productName?: string
  unit?: string
  quantity: number
}

export interface StockCounting {
  id: number
  countingNumber: string
  warehouseId: number
  warehouseName?: string
  responsibleName?: string
  description?: string
  isBlindCounting?: boolean
  /** bkz. GÖREV bölüm 1 "Durum" kolonu - CANCELLED madde 87'den beri var olan "İptal Et"
   * özelliği için (GÖREV'in tablosunda YOK ama kaldırılmadı). */
  status: 'SAYIMDA' | 'DURDURULDU' | 'ONAY_BEKLIYOR' | 'TAMAMLANDI' | 'CANCELLED'
  createdAt?: string
  completedAt?: string
  approvedAt?: string
  participantNames: string[]
  totalQuantity?: number
  lines: StockCountingLine[]
  participantBreakdown: StockCountingParticipantItem[]
}

/** bkz. GÖREV bölüm 1 (Sayfa 1 - Stok Sayım Fişleri Listesi) - `StockCounting`nin hafif
 * (ürün satırları/personel kırılımı OLMADAN) hâli. */
export interface StockCountingSummary {
  id: number
  countingNumber: string
  warehouseName?: string
  isBlindCounting?: boolean
  participantNames: string[]
  createdAt?: string
  status: StockCounting['status']
  totalQuantity?: number
}

/** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9 - com.serp.web.dto.UserDto ile birebir. */
export interface AppUser {
  id?: number
  companyId?: number
  username: string
  fullName?: string
  phone?: string
  title?: string
  department?: string
  avatarDataUrl?: string
  password?: string
  mustChangePassword?: boolean
  role?: string
  roleIds?: number[]
  roleNames?: string[]
  isActive?: boolean
  status?: 'ACTIVE' | 'INACTIVE' | 'INVITED' | 'LOCKED'
  totpEnabled?: boolean
  lastLoginAt?: string
  lastLoginIp?: string
  createdAt?: string
  /** {izin id (string) -> granted} - yalnızca rolden BAĞIMSIZ istisnalar. */
  permissionOverrides?: Record<string, boolean>
  /** bkz. madde 159 (V165) — normal (company_id bazlı) rol matrisinin DIŞINDA, "Şirketler" gibi
   * platform-geneli ekranlara erişim. */
  isPlatformAdmin?: boolean
}

export interface AppRole {
  id?: number
  code: string
  name: string
  description?: string
  isSystem?: boolean
  permissionKeys?: string[]
}

/** bkz. com.serp.web.dto.PermissionNodeDto - MODULE | PAGE | TAB | BUTTON 4 seviyeli ağaç. */
export interface PermissionNode {
  id: number
  parentId?: number
  level: 'MODULE' | 'PAGE' | 'TAB' | 'BUTTON'
  key: string
  label: string
  module?: string
  sortOrder?: number
}

export interface UserSessionInfo {
  id: number
  deviceLabel?: string
  ipAddress?: string
  createdAt?: string
  lastSeenAt?: string
  current: boolean
}

/** bkz. com.serp.web.dto.AuditLogDto. */
export interface AuditLogEntry {
  id: number
  severity: 'INFO' | 'WARNING' | 'CRITICAL'
  eventType: string
  message: string
  relatedEntity?: string
  relatedId?: number
  createdBy?: number
  createdByUsername?: string
  createdAt: string
  ipAddress?: string
  userAgent?: string
  actionType?: string
  module?: string
  page?: string
  entityBefore?: string
  entityAfter?: string
}

// ── PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) ──────────────────────
export interface OfferItem {
  id?: number
  productId?: number
  productName?: string
  quantity?: number
  unit?: string
  unitPrice?: number
  vatRate?: number
  discountRate?: number
  /** bkz. PROGRESS madde 131 (test.md GAP-02) - 2. kademe % iskonto + TL sabit iskonto. */
  discount2?: number
  discountAmount?: number
  lineTotal?: number
  // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY)
  discount3?: number
  lotNo?: string
  serialNo?: string
  expiryDate?: string
  lineNote?: string
  priceSource?: string
}

export interface Offer {
  id?: number
  offerNumber?: string
  customerId?: number
  supplierId?: number
  partyName?: string
  offerDate?: string
  validUntilDate?: string
  revisionNo?: number
  status?: string
  currency?: string
  paymentType?: string
  salesRepresentativeId?: number
  salesRepresentativeLabel?: string
  notes?: string
  terms?: string
  convertedOrderId?: number
  // bkz. PROGRESS madde 136 MODÜL 3
  requisitionId?: number
  requisitionNo?: string
  deliveryDays?: number
  netTotal?: number
  discountTotal?: number
  vatTotal?: number
  grandTotal?: number
  // bkz. PROGRESS madde 155 FAZ 1/6 - SİPARİŞ DURUMU süreç izleme
  totalQuantity?: number
  orderedQuantityTotal?: number
  items: OfferItem[]
  relatedDocuments?: RelatedDocument[]
}

// bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep). MALİ VERİSİZ.
export type PurchaseRequisitionStatus =
  | 'DRAFT'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'CONVERTED_TO_ORDER'

export interface PurchaseRequisitionItem {
  id?: number
  productId?: number
  productName?: string
  stockCode?: string
  description?: string
  quantity?: number
  unit?: string
  currentStock?: number
  availableStock?: number
  orderedQuantity?: number
  remainingOrderQuantity?: number
  shortClosed?: boolean
}

export interface PurchaseRequisition {
  id?: number
  requisitionNo?: string
  requestDate?: string
  requesterUserId?: number
  requesterUserName?: string
  requesterDept?: string
  warehouseId?: number
  warehouseName?: string
  neededByDate?: string
  priority?: 'NORMAL' | 'ACIL' | 'KRITIK'
  status?: PurchaseRequisitionStatus
  notes?: string
  rejectReason?: string
  convertedOrderId?: number
  convertedOrderNo?: string
  createdAt?: string
  items: PurchaseRequisitionItem[]
}

export interface OrderItem {
  id?: number
  productId?: number
  productName?: string
  stockCode?: string
  quantity?: number
  unit?: string
  unitPrice?: number
  vatRate?: number
  discountRate?: number
  /** bkz. PROGRESS madde 131 (test.md GAP-02) - 2. kademe % iskonto + TL sabit iskonto. */
  discount2?: number
  discountAmount?: number
  lineTotal?: number
  // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY)
  discount3?: number
  lotNo?: string
  serialNo?: string
  expiryDate?: string
  lineNote?: string
  priceSource?: string
  dispatchedQuantity?: number
  receivedQuantity?: number
  invoicedQuantity?: number
  remainingQuantity?: number
  currentStock?: number
  qtyReserved?: number
  availableStock?: number
  qtyOnWay?: number
  /** bkz. PROGRESS madde 157 - Satın Alma: İç Talep kalemi bağı. */
  sourceOfferItemId?: number
  sourceRequisitionItemId?: number
  sourceMaxQty?: number
  sourceDocLabel?: string
}

export interface Order {
  id?: number
  orderNumber?: string
  customerId?: number
  supplierId?: number
  partyName?: string
  warehouseId?: number
  orderDate?: string
  promisedDeliveryDate?: string
  expectedDeliveryDate?: string
  customerPoNumber?: string
  supplierReferenceNumber?: string
  /** bkz. Faz S / S1e - teslimat bilgisi (yazılabilir) */
  shipToName?: string
  shipToPhone?: string
  shipToAddress?: string
  shipToCity?: string
  shipToDistrict?: string
  shipToPostalCode?: string
  deliveryMethod?: 'SHIPMENT' | 'PICKUP' | ''
  shippingCarrier?: string
  /** bkz. Faz S / S1e - salt-okunur (sistem yönetir) */
  sourceChannel?: string
  channelOrderNo?: string
  shippingFee?: number
  paymentStatus?: string
  paymentMethod?: string
  paymentReference?: string
  priceLockedAt?: string
  currency?: string
  paymentType?: string
  salesRepresentativeId?: number
  salesRepresentativeLabel?: string
  status?: string
  notes?: string
  approvalRejectionReason?: string
  sourceOfferId?: number
  /** bkz. PROGRESS madde 157 - Satın Alma: Satın Alma Sorumlusu + belge (dip) iskontosu + İç Talep bağı. */
  purchaserUserId?: number
  purchaserLabel?: string
  documentDiscount?: number
  sourceRequisitionId?: number
  sourceRequisitionNo?: string
  netTotal?: number
  discountTotal?: number
  vatTotal?: number
  grandTotal?: number
  items: OrderItem[]
  linkedDeliveryNoteCount?: number
  linkedInvoiceCount?: number
  relatedDocuments?: RelatedDocument[]
  // bkz. PROGRESS madde 155 FAZ 1/6 - SEVK / FATURA DURUMU süreç izleme + Short-Close
  shortClosed?: boolean
  totalQuantity?: number
  dispatchedQuantityTotal?: number
  invoicedQuantityTotal?: number
}

// ── PROGRESS madde 117 (Plasiyer / Satış Temsilcisi) ─────────────────────────
export interface SalesRepresentative {
  id?: number
  code?: string
  firstName?: string
  lastName?: string
  fullName?: string
  nationalId?: string
  employmentType?: string
  phone?: string
  email?: string
  region?: string
  commissionRate?: number
  isActive?: boolean
}

// ── PROGRESS madde 118 (Bağlı Belgeler Drawer) ──────────────────────────────
export interface RelatedDocument {
  type: string
  id: number
  number?: string
  date?: string
  totalAmount?: number
  statusLabel?: string
  typeLabel?: string
  listRoute?: string
}

export interface DocumentChainNode {
  type: string
  typeLabel?: string
  id: number
  number?: string
  partyName?: string
  date?: string
  statusLabel?: string
  itemCount?: number
  netTotal?: number
  vatTotal?: number
  grandTotal?: number
  listRoute?: string
  stage: number
  current: boolean
  items: {
    productName?: string
    quantity?: number
    unit?: string
    unitPrice?: number
    vatRate?: number
    lineTotal?: number
  }[]
}

export interface DocumentChain {
  currentType: string
  currentId: number
  nodes: DocumentChainNode[]
}

// ── PROGRESS madde 125 bölüm 3 (Email Orchestrator & Template Studio) ─────────
export interface EmailTemplate {
  id?: number
  templateKey: string
  subject: string
  bodyHtml: string
  isActive?: boolean
  updatedAt?: string
}

export interface EmailLog {
  id: number
  sentAt: string
  toEmail: string
  templateKey?: string
  subject?: string
  documentNumber?: string
  status: string
  errorMessage?: string
}

export interface EmailOrchestratorStats {
  smtpConfigured: boolean
  smtpConnected: boolean
  smtpDetail: string
  sentThisMonth: number
  failedThisMonth: number
  activeTemplateCount: number
}

// ── PROGRESS madde 126 (Pricing & Contract Engine) ──────────────────────────
export interface PriceListItem {
  id?: number
  productId: number
  productName?: string
  stockCode?: string
  unit?: string | null
  minimumQuantity?: number
  maximumQuantity?: number | null
  unitPrice: number
  currency?: string
  /** bkz. PROGRESS madde 158 F6 - açık 0 fiyat = bedelsiz/FOC kalem. */
  isFoc?: boolean
}

export interface PriceList {
  id?: number
  code: string
  name: string
  priceType: 'SALES' | 'PURCHASE'
  currency?: string
  validFrom?: string
  validTo?: string | null
  status?: 'DRAFT' | 'ACTIVE' | 'PASSIVE' | 'EXPIRED'
  priority?: number
  isDefault?: boolean
  /** bkz. PROGRESS madde 158 F3 - sabit kur kilidi (boş = günlük TCMB kuru). */
  fixedExchangeRate?: number | null
  /** bkz. PROGRESS madde 158 F4 - liste birim fiyatları KDV dahil mi? */
  vatIncluded?: boolean
  itemCount?: number
  items?: PriceListItem[]
}

export interface AgreementRule {
  id?: number
  scopeType: 'ALL_PRODUCTS' | 'CATEGORY' | 'PRODUCT_GROUP' | 'PRODUCT'
  scopeId?: number | null
  scopeLabel?: string
  ruleType:
    | 'FIXED_PRICE' | 'DISCOUNT_PERCENT' | 'DISCOUNT_AMOUNT' | 'QUANTITY_TIER' | 'PROMOTIONAL_FREE'
    // bkz. Faz S / S1c - fiyat olmayan ticari kısıtlar
    | 'MIN_QUANTITY' | 'QUANTITY_STEP' | 'MIN_CART_AMOUNT' | 'CATALOG_VISIBLE' | 'CATALOG_HIDDEN'
  minimumQuantity?: number
  maximumQuantity?: number | null
  tierEvaluationScope?: 'LINE_LEVEL' | 'DOCUMENT_LEVEL'
  value?: number
  currency?: string | null
  calculationOrder?: number
  isActive?: boolean
  /** bkz. Faz S / S1c - virgülle ayrık kanallar (yalnız ticari kısıt kuralları); boş = tüm kanallar */
  validChannels?: string | null
}

/** bkz. PROGRESS madde 158 — CUSTOMER/SUPPLIER = tek cari anlaşması; *_GROUP = Grup Bazlı Anlaşma (partyId bir party group id'sidir). */
export type AgreementPartyType = 'CUSTOMER' | 'SUPPLIER' | 'CUSTOMER_GROUP' | 'SUPPLIER_GROUP'

export interface CommercialAgreement {
  id?: number
  agreementNo: string
  version?: number
  partyType: AgreementPartyType
  partyId: number
  partyName?: string
  priceListId?: number | null
  priceListName?: string
  currency?: string
  validFrom?: string
  validTo?: string
  priority?: number
  status?: 'DRAFT' | 'PENDING_APPROVAL' | 'ACTIVE' | 'SUSPENDED' | 'EXPIRED' | 'CANCELLED'
  notes?: string
  /** bkz. PROGRESS madde 158 F4 - FIXED_PRICE kural değerleri KDV dahil mi? */
  vatIncluded?: boolean
  approvedBy?: number
  approvedAt?: string
  rules?: AgreementRule[]
}

// ── PROGRESS madde 143 (Kampanya - "Fiyat ve İndirimler" ek katmanı) ────────
export interface CampaignCondition {
  id?: number
  minAmount?: number | null
  minQuantity?: number | null
  targetCustomerGroupId?: number | null
  targetCustomerGroupName?: string
  targetCategoryId?: number | null
  targetCategoryName?: string
  targetProductId?: number | null
  targetProductName?: string
  /** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Hedef Tipi "Müşteri" (belirli TEK müşteri). */
  targetCustomerId?: number | null
  targetCustomerName?: string
  /** bkz. madde 8 - Değerlendirme Tipi "Sepete Başka Ürün Eklenince Tetiklenen". */
  triggerByOtherLine?: boolean
}

export interface CampaignReward {
  id?: number
  discountRate?: number | null
  discountAmount?: number | null
  giftProductId?: number | null
  giftProductName?: string
  giftQuantity?: number | null
}

export interface Campaign {
  id?: number
  code: string
  name: string
  campaignType: 'PERCENTAGE' | 'AMOUNT' | 'TIERED' | 'PROMOTION' | 'BASKET'
  startDate?: string
  endDate?: string
  priority?: number
  isStackable?: boolean
  isActive?: boolean
  maxUsageLimit?: number | null
  currentUsageCount?: number
  /** bkz. Faz S / S1d - virgülle ayrık kanallar; boş = tüm kanallar */
  validChannels?: string | null
  /** bkz. Faz S / S1d - dolu = kampanya yalnız bu kod girilince uygulanır */
  couponCode?: string | null
  conditions?: CampaignCondition[]
  rewards?: CampaignReward[]
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Canlı Simülatör "sepet" (çoklu satır) desteği. */
export interface CampaignSimulationLine {
  productId: number
  quantity?: number
  unitPrice?: number | null
}

export interface CampaignSimulationLineResult {
  productId?: number
  productName?: string
  quantity?: number
  matched: boolean
  basePrice?: number
  finalPrice?: number
  unitDiscount?: number
  lineDiscount?: number
  giftProductName?: string
  giftQuantity?: number
  messages: string[]
}

export interface CampaignSimulationResult {
  matched: boolean
  basePrice?: number
  finalPrice?: number
  unitDiscount?: number
  lineDiscount?: number
  giftProductName?: string
  giftQuantity?: number
  messages: string[]
  lines: CampaignSimulationLineResult[]
}

export interface PricingLineResult {
  lineRef?: string
  productId?: number
  baseUnitPrice?: number
  rawUnitPrice?: number
  netUnitPrice?: number
  /** bkz. PROGRESS madde 155 FAZ 8 — anlaşma/liste YÜZDE iskontoları (İSK 1/2/3 %),
   *  birim fiyata gömülmez. baseUnitPrice liste fiyatı olarak kalır. */
  discountRate1?: number
  discountRate2?: number
  discountRate3?: number
  discountAmountPerUnit?: number
  currency?: string
  exchangeRate?: number
  priceSourceType?: string
  priceSourceId?: number
  priceRuleId?: number
  agreementId?: number
  agreementVersion?: number
  appliedRuleSummary?: string
  /** spec §5 - belge satırına kaydedilecek ham JSON snapshot. */
  pricingSnapshot?: string
  adjustments?: { type: string; rate?: number; amount?: number; order?: number }[]
  validationAction?: 'ALLOWED' | 'WARNING' | 'BLOCKED'
  validationMessages?: string[]
  badges?: { text: string; color: string; tooltip: string }[]
  /** bkz. PROGRESS madde 143 - CampaignEngine bu satıra bir kampanya uyguladıysa. */
  appliedCampaignId?: number
  /** bkz. PROGRESS madde 143 FAZ 4 - sentetik hediye (bedelsiz) satır. */
  isPromotionalGift?: boolean
  giftSourceLineRef?: string
  giftStockShort?: boolean
}

/** bkz. PROGRESS madde 126 FAZ 6 (spec §7) - manuel fiyat override iz kaydı. */
export interface PricingAuditLog {
  id: number
  documentType: string
  documentId?: number
  lineId?: number
  userId?: number
  userName?: string
  originalPrice?: number
  overriddenPrice?: number
  reason?: string
  createdAt?: string
}

/** POST /api/v1/pricing/calculate-batch istek gövdesi satırı (spec §9). */
export interface PricingLineInput {
  lineRef: string
  productId: number
  quantity: number
  unit?: string | null
  partyType?: 'CUSTOMER' | 'SUPPLIER'
  partyId?: number
  priceType: 'SALES' | 'PURCHASE'
  documentDate?: string
  targetCurrency?: string
  isFreeOfCharge?: boolean
  manualUnitPrice?: number
  overrideReason?: string
}

// ── PROGRESS madde 141 (WMS - Depo & Lojistik Yönetimi) ─────────────────────
export interface WmsInboundItem {
  id?: number
  productId: number
  productName?: string
  unit?: string
  expectedQty: number
  acceptedQty?: number
  targetLocationId?: number
  targetLocationCode?: string
  /** Yalnızca `/api/wms/inbound/putaway/pending` ucunda doldurulur. */
  warehouseId?: number
  warehouseName?: string
  /** bkz. PROGRESS madde 168 - kaynak belgeden taşınır veya depo görevlisi Mal Kabul ekranında
   * kabul miktarıyla birlikte girer; `trackingType` "NONE" değilse bu alanlardan ilgilisi
   * zorunludur (LOT/LOT_EXPIRY → lotNo, SERIAL → serialNo, LOT_EXPIRY → ayrıca expiryDate). */
  lotNo?: string
  serialNo?: string
  productionDate?: string
  expiryDate?: string
  supplierBatchRef?: string
  trackingType?: 'NONE' | 'LOT' | 'LOT_EXPIRY' | 'SERIAL'
  /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - yalnızca `/putaway/pending` ucunda doldurulur. */
  headerId?: number
  inboundNo?: string
  partyName?: string
}

/** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - Lokasyon Yerleştirme liste→detay akışının ÜST
 * (liste) seviyesi. */
export interface WmsPutawayHeader {
  headerId: number
  inboundNo?: string
  warehouseId: number
  warehouseName?: string
  partyName?: string
  status?: string
  completedAt?: string
  pendingItemCount: number
  pendingQtyTotal: number
}

export interface WmsInboundHeader {
  id?: number
  inboundNo?: string
  warehouseId: number
  warehouseName?: string
  partyType?: 'CUSTOMER' | 'SUPPLIER'
  partyId?: number
  partyName?: string
  status?: 'PENDING' | 'PARTIAL' | 'COMPLETED' | 'OVER_RECEIVED' | 'CANCELLED'
  entryType?: 'MANUAL' | 'BARCODE'
  notes?: string
  createdAt?: string
  completedAt?: string
  items: WmsInboundItem[]
  relatedDocuments?: RelatedDocument[]
  relatedDocumentType?: string
  relatedDocumentId?: number
}

export interface WmsOutboundItem {
  id?: number
  productId: number
  productName?: string
  unit?: string
  expectedQty: number
  shippedQty?: number
  pickedQty?: number
  packedQty?: number
  /** bkz. PROGRESS madde 168 - kullanıcı önceden belirtmişse taşınır (boşsa sevk tamamlanınca
   * FEFO ile seçilir); sevk sonrası fiilen tüketilen lotla üzerine yazılır. */
  lotNo?: string
  serialNo?: string
  expiryDate?: string
}

export interface WmsOutboundHeader {
  id?: number
  outboundNo?: string
  warehouseId: number
  warehouseName?: string
  partyType?: 'CUSTOMER' | 'SUPPLIER'
  partyId?: number
  partyName?: string
  driverId?: number
  driverName?: string
  vehiclePlate?: string
  status?: 'PENDING' | 'STAGED' | 'PICKING' | 'PICKED' | 'PACKED' | 'DISPATCHED' | 'CANCELLED'
  waveId?: number
  notes?: string
  createdAt?: string
  dispatchedAt?: string
  items: WmsOutboundItem[]
  relatedDocuments?: RelatedDocument[]
  relatedDocumentType?: string
  relatedDocumentId?: number
}

/** Muhasebe Hesap Tanımları: yevmiye motorunun bir "rolü" ve şirketin atadığı hesap (bkz. AccountRolesPage). */
export interface AccountRole {
  roleKey: string
  group: string
  title: string
  description: string
  usedIn: string
  /** null = TANIMSIZ. */
  accountCode?: string | null
  accountName?: string | null
  accountMissingInChart?: boolean
}
