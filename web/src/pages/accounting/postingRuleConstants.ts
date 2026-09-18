/**
 * bkz. "YEV MİYE OTOMASYONU" MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)" master promptu -
 * PostingRulesPage.tsx (kart görünümü) ve PostingRuleModal.tsx (oluşturma/düzenleme) AYNI
 * etiket/seçenek sözlüklerini paylaşır - tek bir yerde tanımlı, hem kart rozetlerinde hem
 * modal dropdown'larında kullanılır (GÖREV'in kendi PAYMENT_RECEIVED/POS_SALE_COMPLETED gibi
 * KURGUSAL örnekleri DEĞİL, bu projenin GERÇEK `PostingEventType`/`AmountBasis`/extraFields
 * enum'ları - bkz. backend'deki PostingEventType.java/AmountBasis.java/SalesInvoiceService.java).
 */

export const EVENT_TYPE_LABELS: Record<string, string> = {
  SALES_INVOICE_APPROVED: 'Satış Faturası Onaylandığında',
  PURCHASE_INVOICE_APPROVED: 'Alış Faturası Onaylandığında',
  SALES_RETURN_APPROVED: 'Satış İadesi Onaylandığında',
  PURCHASE_RETURN_APPROVED: 'Satın Alma İadesi Onaylandığında',
  SALES_INVOICE_CANCELLED: 'Satış Faturası İptal Edildiğinde',
  PURCHASE_INVOICE_CANCELLED: 'Alış Faturası İptal Edildiğinde',
  FISCAL_YEAR_CLOSED: 'Mali Yıl Kapatıldığında',
  FINANCE_PAYMENT_POSTED: 'Tahsilat/Ödeme Kaydedildiğinde',
  CHECK_NOTE_ACCEPTED: 'Çek/Senet Kabul Edildiğinde',
  CHECK_NOTE_COLLECTED: 'Çek/Senet Tahsil Edildiğinde',
  CHECK_NOTE_REVERSED: 'Çek/Senet Karşılıksız/İade Edildiğinde',
  HR_PAYROLL_POSTED: 'Bordro Tahakkuk Ettirildiğinde',
  STOCK_COUNT_ADJUSTED: 'Stok Sayım Farkı Onaylandığında',
  INTERNAL_TRANSFER_POSTED: 'Kasa/Banka İç Transfer (Virman) Yapıldığında',
  // bkz. PROGRESS madde 114 bölüm 3/4 - Cari Bakiyeden Fatura Kapama (Mahsup).
  CUSTOMER_BALANCE_OFFSET: 'Cari Bakiyeden Fatura Kapatıldığında',
}

export const EVENT_TYPE_ICONS: Record<string, string> = {
  SALES_INVOICE_APPROVED: '🎯',
  PURCHASE_INVOICE_APPROVED: '🎯',
  SALES_RETURN_APPROVED: '↩️',
  PURCHASE_RETURN_APPROVED: '↩️',
  SALES_INVOICE_CANCELLED: '⛔',
  PURCHASE_INVOICE_CANCELLED: '⛔',
  FISCAL_YEAR_CLOSED: '📅',
  FINANCE_PAYMENT_POSTED: '💰',
  CHECK_NOTE_ACCEPTED: '🧾',
  CHECK_NOTE_COLLECTED: '🧾',
  CHECK_NOTE_REVERSED: '↩️',
  HR_PAYROLL_POSTED: '👥',
  STOCK_COUNT_ADJUSTED: '📦',
  INTERNAL_TRANSFER_POSTED: '🔀',
  CUSTOMER_BALANCE_OFFSET: '🔁',
}

export type ConditionFieldType = 'enum' | 'number'

export interface ConditionFieldDef {
  label: string
  type: ConditionFieldType
  options?: { value: string; label: string }[]
}

/** bkz. backend PostingContext.java `getField()` - "bilinen" alanlar (source/net_total/
 * vat_total/grand_total/cost_total) + tek gerçek `extraFields` girişi (payment_type, bkz.
 * SalesInvoiceService.java - SADECE satış faturalarında doldurulur, alışta YOK). */
export const CONDITION_FIELDS: Record<string, ConditionFieldDef> = {
  payment_type: {
    label: 'Ödeme Yöntemi',
    type: 'enum',
    options: [
      { value: 'CASH', label: 'Nakit' },
      { value: 'CREDIT', label: 'Kredi / Vadeli' },
    ],
  },
  // bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme (FINANCE_PAYMENT_POSTED) kural motoru
  // koşul alanları; PaymentController PostingContext.extraFields'a yazar.
  payment_direction: {
    label: 'İşlem Yönü',
    type: 'enum',
    options: [
      { value: 'TAHSILAT', label: 'Tahsilat' },
      { value: 'ODEME', label: 'Ödeme' },
    ],
  },
  account_type: {
    label: 'Hesap Türü (Kasa/Banka/POS)',
    type: 'enum',
    options: [
      { value: 'KASA', label: 'Kasa' },
      { value: 'BANKA', label: 'Banka' },
      { value: 'POS', label: 'POS' },
    ],
  },
  has_bank_fee: {
    label: 'Banka Masrafı Var mı?',
    type: 'enum',
    options: [
      { value: 'true', label: 'Evet' },
      { value: 'false', label: 'Hayır' },
    ],
  },
  payment_method: {
    label: 'Ödeme Aracı',
    type: 'enum',
    options: [
      { value: 'NAKIT', label: 'Nakit' },
      { value: 'HAVALE_EFT', label: 'Havale / EFT' },
      { value: 'KREDI_KARTI', label: 'Kredi Kartı' },
      { value: 'SANAL_POS', label: 'Sanal POS' },
    ],
  },
  source: {
    label: 'Kaynak',
    type: 'enum',
    options: [
      { value: 'STANDARD', label: 'Standart' },
      { value: 'POS', label: 'POS' },
      { value: 'VAN_SALES', label: 'Sıcak Satış' },
    ],
  },
  // bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" - POS_RECEIPT_POSTED'ın bileşen (kasa)
  // hesabı artık Java'da gizli bir parametreyle DEĞİL, bu koşula göre AYRI kurallarla seçiliyor
  // (bkz. PosReceiptService.java - extraFields.pos_leg_method). `payment_method` alanıyla
  // İSİM ÇAKIŞMASI olmasın diye BİLEREK farklı bir key (Tahsilat/Ödeme'nin kendi enum'u DEĞİL).
  pos_leg_method: {
    label: 'Ödeme Aracı (POS Bileşeni)',
    type: 'enum',
    options: [
      { value: 'NAKIT', label: 'Nakit' },
      { value: 'KREDI_KARTI', label: 'Kredi Kartı' },
      { value: 'YEMEK_CEKI', label: 'Yemek Çeki' },
      { value: 'HEDIYE_CEKI', label: 'Hediye Çeki' },
      { value: 'HAVALE', label: 'Havale' },
    ],
  },
  net_total: { label: 'Net Tutar', type: 'number' },
  vat_total: { label: 'KDV Tutarı', type: 'number' },
  grand_total: { label: 'Genel Toplam', type: 'number' },
  cost_total: { label: 'Maliyet Tutarı', type: 'number' },
  // bkz. backend PostingContext#getField - hesaplanmış (extraFields'tan DEĞİL) alan;
  // withholdingVatTotal > 0 ise "true". Var olan tevkifatlı kurallar (madde 132) bu şart
  // üzerine kuruluydu ama alan bu sözlükte HİÇ TANIMLI DEĞİLDİ - modal düzenlerken şart
  // satırı boş/kırık görünüyordu (kullanıcı bu koşulu göremiyor/değiştiremiyordu).
  withholding_present: {
    label: 'Tevkifat Var mı?',
    type: 'enum',
    options: [
      { value: 'true', label: 'Evet' },
      { value: 'false', label: 'Hayır' },
    ],
  },
  // bkz. FxRevaluationService.java - extraFields.fx_result (GAIN|LOSS), "Kur Değerleme"
  // kurallarının şartı; withholding_present İLE AYNI eksiklik - burada TANIMLI değildi.
  fx_result: {
    label: 'Kur Değerleme Sonucu',
    type: 'enum',
    options: [
      { value: 'GAIN', label: 'Kambiyo Karı' },
      { value: 'LOSS', label: 'Kambiyo Zararı' },
    ],
  },
  // bkz. Invoice.invoiceType - serbest metin ama Kurulum > Sistem Tanımlamaları'ndaki
  // INVOICE_TYPE master verisinden besleniyor (şirketten şirkete FARKLI değerler
  // olabilir - bkz. SalesInvoiceFormPage.tsx `useMasterData('INVOICE_TYPE')`). Burada statik
  // bir başlangıç listesi (bugün gerçekten kullanılan değerler) veriliyor; PostingRuleModal
  // bunu şirketin GERÇEK master verisiyle çalışma zamanında birleştirir (bkz. orada
  // `invoiceTypeOptions`) - yeni bir tip eklense bile kod değişikliği GEREKMEZ.
  invoice_type: {
    label: 'Fatura Tipi',
    type: 'enum',
    options: [
      { value: 'SATIS', label: 'Satış' },
      { value: 'IADE', label: 'İade' },
      { value: 'ISTISNA', label: 'İstisna' },
      { value: 'IHRACAT', label: 'İhracat' },
      { value: 'KUR_FARKI', label: 'Kur Farkı' },
    ],
  },
}

export const OPERATOR_LABELS: Record<string, string> = {
  EQUALS: '=',
  NOT_EQUALS: '≠',
  IN: 'İçinde (herhangi biri)',
  GREATER_THAN: '>',
  LESS_THAN: '<',
}

export const ENUM_OPERATORS = ['EQUALS', 'NOT_EQUALS', 'IN']
export const NUMBER_OPERATORS = ['EQUALS', 'NOT_EQUALS', 'GREATER_THAN', 'LESS_THAN']

export const AMOUNT_BASIS_LABELS: Record<string, string> = {
  NET_TOTAL: 'Net Tutar',
  VAT_TOTAL: 'KDV Tutarı',
  GRAND_TOTAL: 'Genel Toplam',
  COST_TOTAL: 'Maliyet Tutarı',
  // bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme kural motoru tutar bazları.
  GROSS_AMOUNT: 'Brüt Tutar (Cari)',
  NET_CASH_AMOUNT: 'Net Kasa/Banka Tutarı',
  COMMISSION_AMOUNT: 'Komisyon Tutarı',
  COMMISSION_VAT_AMOUNT: 'Komisyon KDV',
  BANK_FEE_AMOUNT: 'Banka Masrafı',
  BANK_FEE_VAT_AMOUNT: 'Banka Masrafı KDV',
  OFFSET_AMOUNT: 'Mahsup Tutarı',
}

export const SIDE_LABELS: Record<string, string> = {
  DEBIT: 'Borç',
  CREDIT: 'Alacak',
}

/** bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" - bu liste Yevmiye Otomasyonu ekranında
 * "Hesap Kodu" seçilirken gösteriliyor; bu ekranı kullanan bir MUHASEBECİ, yazılımcı değil - bu
 * yüzden `label` alanlarında artık `{TOKEN}` kod adı GÖSTERİLMİYOR, yalnızca düz Türkçe açıklama
 * var (`code` alanı DEĞİŞMEDİ - kural satırına yazılan gerçek değer hâlâ bu). Her satırın hangi
 * "Hesap Bağlantısı" ekranından ayarlandığı açıkça belirtilir - kullanıcı bir hesabı sabit bir
 * değere çevirmek isterse nereye bakacağını bilir. */
export const ACCOUNT_TOKENS: { code: string; label: string }[] = [
  { code: '{DEFAULT_CASH_ACCOUNT}', label: 'Varsayılan Kasa/Banka (Satış) — Parametreler\'den ayarlanır, satış kanalına göre değişir' },
  { code: '{DEFAULT_PAYMENT_ACCOUNT}', label: 'Varsayılan Ödeme Hesabı (Alış) — Parametreler\'den ayarlanır' },
  // bkz. PROGRESS madde 114 bölüm 4 - işleme özgü (kullanıcının SEÇTİĞİ kart) hesap token'ları.
  { code: '{PARTY_ACCOUNT}', label: 'Cari Hesabı — Otomatik, Cari Hesap Bağlantısı\'ndan her müşteri/tedarikçiye göre ayarlanır' },
  // bkz. "Hesap Eşleştirme Kuralları" Faz 1 - {PARTY_ACCOUNT} ile İSİM ÇAKIŞMASI olmaması için
  // farklı isimlendirildi (o token extraFields'tan sabit bir değer okur, bunlar Hesap Eşleştirme
  // Kuralları ekranındaki Cari/Cari Grubu tanımına göre GERÇEKTEN cariye özel hesaba yönlendirir).
  { code: '{PARTY_OVERRIDE_ACCOUNT_120}', label: 'Cari Hesabı (Alıcılar) — Otomatik, Cari Hesap Bağlantısı\'ndan ayarlanır, varsayılan 120.01' },
  { code: '{PARTY_OVERRIDE_ACCOUNT_320}', label: 'Cari Hesabı (Satıcılar) — Otomatik, Cari Hesap Bağlantısı\'ndan ayarlanır, varsayılan 320.01' },
  { code: '{SELECTED_CASH_ACCOUNT}', label: 'Seçilen Kasa/Banka/POS Kartının Hesabı — işlem anında kullanıcının seçtiği kart' },
  // bkz. SourceAccountTokenStrategy/TargetAccountTokenStrategy - Kasa/Banka İç Transfer (Virman)
  // işleminde kullanıcının o an seçtiği Çıkış/Giriş kartı; tanımlama ekranına ihtiyaç yok, her
  // işlemde yeniden sorulur - ama Yevmiye Otomasyonu KART görünümünde `{}` yazmasın diye burada
  // da düz Türkçe bir açıklaması olmalı (bkz. "canlı doğrulama sırasında bulunan gerçek eksik").
  { code: '{SOURCE_ACCOUNT}', label: 'Çıkış Hesabı — işlem anında kullanıcının seçtiği Kasa/Banka kartı' },
  { code: '{TARGET_ACCOUNT}', label: 'Giriş Hesabı — işlem anında kullanıcının seçtiği Kasa/Banka kartı' },
  { code: '{SELECTED_COMMISSION_EXPENSE_ACCOUNT}', label: 'POS Komisyon Gideri — seçilen POS kartının Banka/Kasa Hesap Bağlantısı\'ndaki komisyon gider kodu' },
  { code: '{SELECTED_COMMISSION_VAT_ACCOUNT}', label: 'POS Komisyon KDV\'si — seçilen POS kartının Banka/Kasa Hesap Bağlantısı\'ndaki komisyon KDV kodu' },
  { code: '{BANK_FEE_VAT_ACCOUNT}', label: 'Banka Masrafı KDV\'si — Otomatik, Vergi Hesap Bağlantısı\'ndaki 191 oranına göre ayarlanır' },
  // bkz. PROGRESS madde 115 QA (FINDING-26) - Dinamik KDV alt-hesap yönlendirmesi: belgenin
  // kalemlerindeki KDV oranına göre (.00/.01/.10/.20) motor otomatik böler. Kırılım yoksa
  // güvenli fallback ".01". Çok-oranlı fatura → matris matrah/KDV kaydı.
  { code: '{VAT_SUBACCOUNT_600}', label: 'Yurtiçi Satışlar KDV\'si — Otomatik, Vergi Hesap Bağlantısı\'ndan orana göre ayarlanır (600.xx)' },
  { code: '{VAT_SUBACCOUNT_391}', label: 'Hesaplanan KDV — Otomatik, Vergi Hesap Bağlantısı\'ndan orana göre ayarlanır (391.xx)' },
  { code: '{VAT_SUBACCOUNT_153}', label: 'Ticari Mallar KDV\'si — Otomatik, Vergi Hesap Bağlantısı\'ndan orana göre ayarlanır (153.xx)' },
  { code: '{VAT_SUBACCOUNT_191}', label: 'İndirilecek KDV — Otomatik, Vergi Hesap Bağlantısı\'ndan orana göre ayarlanır (191.xx)' },
  { code: '{VAT_SUBACCOUNT_610}', label: 'Satıştan İadeler KDV\'si — Otomatik, Vergi Hesap Bağlantısı\'ndan orana göre ayarlanır (610.xx)' },
  { code: '{SPECIAL_TAX_SUBACCOUNT_360}', label: 'ÖTV/ÖİV Karşılığı Borçlar — Otomatik, Vergi Hesap Bağlantısı\'ndaki ÖTV tanımına göre ayarlanır, varsayılan 360.05' },
  // bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı": belgenin kalemlerindeki ürün/ürün
  // kategorisine göre motor otomatik böler (tanımlı override yoksa KDV oranına göre yukarıdaki
  // {VAT_SUBACCOUNT_*} formülüne/override'ına düşer - davranış AYNI kalır).
  { code: '{PRODUCT_SUBACCOUNT_600}', label: 'Yurtiçi Satışlar — Otomatik, Stok Hesap Bağlantısı\'ndan ürün/kategoriye göre ayarlanır (yoksa KDV oranına göre 600.xx)' },
  { code: '{PRODUCT_SUBACCOUNT_621}', label: 'Satılan Ticari Mallar Maliyeti (STMM) — Otomatik, Stok Hesap Bağlantısı\'ndan ürün/kategoriye göre ayarlanır' },
  { code: '{PRODUCT_SUBACCOUNT_153}', label: 'Ticari Mallar — Otomatik, Stok Hesap Bağlantısı\'ndan ürün/kategoriye göre ayarlanır (yoksa KDV oranına göre 153.xx)' },
]

/** bkz. GÖREV bölüm 3.D "Bakiye Dengesi ve Matematiksel Doğrulama" - her `AmountBasis`in
 * GERÇEKTE hangi temel bileşenlerden (net/vat/cost) oluştuğunu bilen simgesel bir "ağırlık
 * vektörü" - GRAND_TOTAL = NET_TOTAL + VAT_TOTAL (bu projenin değişmez muhasebe özdeşliği,
 * bkz. Invoice hesaplama mantığı) olduğundan Borç[GRAND_TOTAL] ile Alacak[NET_TOTAL+VAT_TOTAL]
 * bu vektör karşılaştırmasında EŞİT çıkar. Backend'deki `PostingRuleController#basisWeight`
 * ile AYNI mantık - orası SADECE bir tekrar/güvenlik ağı, TEK kaynak burasıdır (kullanıcı
 * hatayı KAYDETMEDEN, modal içinde canlı görür).
 */
const BASIS_WEIGHT: Record<string, Record<string, number>> = {
  NET_TOTAL: { net: 1 },
  VAT_TOTAL: { vat: 1 },
  GRAND_TOTAL: { net: 1, vat: 1 },
  COST_TOTAL: { cost: 1 },
}

export interface BalanceCheckResult {
  balanced: boolean
  message?: string
}

export function checkBalance(lines: { side: string; amountBasis: string }[]): BalanceCheckResult {
  const debit: Record<string, number> = {}
  const credit: Record<string, number> = {}
  let hasDebit = false
  let hasCredit = false
  for (const line of lines) {
    if (!line.amountBasis) continue
    const weight = BASIS_WEIGHT[line.amountBasis] ?? {}
    const target = line.side === 'DEBIT' ? debit : credit
    if (line.side === 'DEBIT') hasDebit = true
    else if (line.side === 'CREDIT') hasCredit = true
    for (const [k, v] of Object.entries(weight)) {
      target[k] = (target[k] ?? 0) + v
    }
  }
  if (!hasDebit || !hasCredit) {
    return { balanced: false, message: 'Kural en az bir Borç ve en az bir Alacak satırı içermelidir.' }
  }
  const keys = new Set([...Object.keys(debit), ...Object.keys(credit)])
  const missing: string[] = []
  for (const k of keys) {
    if ((debit[k] ?? 0) !== (credit[k] ?? 0)) {
      const basisLabel = k === 'net' ? 'NET_TOTAL' : k === 'vat' ? 'VAT_TOTAL' : 'COST_TOTAL'
      missing.push(basisLabel)
    }
  }
  if (missing.length > 0) {
    return { balanced: false, message: `⚠️ Borç ve Alacak tutar bazları eşit değil! Eksik/Fazla Tutar Bazı: ${missing.join(', ')}` }
  }
  return { balanced: true }
}
