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
  net_total: { label: 'Net Tutar', type: 'number' },
  vat_total: { label: 'KDV Tutarı', type: 'number' },
  grand_total: { label: 'Genel Toplam', type: 'number' },
  cost_total: { label: 'Maliyet Tutarı', type: 'number' },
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

/** bkz. backend AccountCodeResolver.java'nın GERÇEKTEN desteklediği 2 token (bkz.
 * DefaultCashAccountTokenStrategy/DefaultPaymentAccountTokenStrategy) - başka bir değişken
 * İCAT EDİLMEDİ, motor SADECE bu ikisini çözümleyebiliyor. */
export const ACCOUNT_TOKENS: { code: string; label: string }[] = [
  { code: '{DEFAULT_CASH_ACCOUNT}', label: '{DEFAULT_CASH_ACCOUNT} - Varsayılan Kasa/Banka (Satış)' },
  { code: '{DEFAULT_PAYMENT_ACCOUNT}', label: '{DEFAULT_PAYMENT_ACCOUNT} - Varsayılan Ödeme Hesabı (Alış)' },
  // bkz. PROGRESS madde 114 bölüm 4 - işleme özgü (kullanıcının SEÇTİĞİ kart) hesap token'ları.
  { code: '{PARTY_ACCOUNT}', label: '{PARTY_ACCOUNT} - Cari Hesabı (120.01 / 320.01)' },
  // bkz. "Hesap Eşleştirme Kuralları" Faz 1 - {PARTY_ACCOUNT} ile İSİM ÇAKIŞMASI olmaması için
  // farklı isimlendirildi (o token extraFields'tan sabit bir değer okur, bunlar Hesap Eşleştirme
  // Kuralları ekranındaki Cari/Cari Grubu tanımına göre GERÇEKTEN cariye özel hesaba yönlendirir).
  { code: '{PARTY_OVERRIDE_ACCOUNT_120}', label: '{PARTY_OVERRIDE_ACCOUNT_120} - Cari/Cari Grubu Eşleştirmesi (Alıcılar, varsayılan 120.01)' },
  { code: '{PARTY_OVERRIDE_ACCOUNT_320}', label: '{PARTY_OVERRIDE_ACCOUNT_320} - Cari/Cari Grubu Eşleştirmesi (Satıcılar, varsayılan 320.01)' },
  { code: '{SELECTED_CASH_ACCOUNT}', label: '{SELECTED_CASH_ACCOUNT} - Seçilen Kasa/Banka/POS Kartı' },
  { code: '{SELECTED_COMMISSION_EXPENSE_ACCOUNT}', label: '{SELECTED_COMMISSION_EXPENSE_ACCOUNT} - POS Komisyon Gideri' },
  { code: '{SELECTED_COMMISSION_VAT_ACCOUNT}', label: '{SELECTED_COMMISSION_VAT_ACCOUNT} - POS Komisyon KDV' },
  { code: '{BANK_FEE_EXPENSE_ACCOUNT}', label: '{BANK_FEE_EXPENSE_ACCOUNT} - Banka Masrafı Gideri (770.03)' },
  { code: '{BANK_FEE_VAT_ACCOUNT}', label: '{BANK_FEE_VAT_ACCOUNT} - Banka Masrafı KDV (191.xx)' },
  // bkz. PROGRESS madde 115 QA (FINDING-26) - Dinamik KDV alt-hesap yönlendirmesi: belgenin
  // kalemlerindeki KDV oranına göre (.00/.01/.10/.20) motor otomatik böler. Kırılım yoksa
  // güvenli fallback ".01". Çok-oranlı fatura → matris matrah/KDV kaydı.
  { code: '{VAT_SUBACCOUNT_600}', label: '{VAT_SUBACCOUNT_600} - Yurtiçi Satışlar (KDV oranına göre 600.xx)' },
  { code: '{VAT_SUBACCOUNT_391}', label: '{VAT_SUBACCOUNT_391} - Hesaplanan KDV (oranına göre 391.xx)' },
  { code: '{VAT_SUBACCOUNT_153}', label: '{VAT_SUBACCOUNT_153} - Ticari Mallar (KDV oranına göre 153.xx)' },
  { code: '{VAT_SUBACCOUNT_191}', label: '{VAT_SUBACCOUNT_191} - İndirilecek KDV (oranına göre 191.xx)' },
  { code: '{VAT_SUBACCOUNT_610}', label: '{VAT_SUBACCOUNT_610} - Satıştan İadeler (KDV oranına göre 610.xx)' },
  { code: '{SPECIAL_TAX_SUBACCOUNT_360}', label: '{SPECIAL_TAX_SUBACCOUNT_360} - ÖTV/ÖİV Karşılığı Borçlar (tanıma göre 360.xx, varsayılan 360.05)' },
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
