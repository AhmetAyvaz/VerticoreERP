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
  CHECK_NOTE_COLLECTED: 'Çek/Senet Tahsil Edildiğinde',
  HR_PAYROLL_POSTED: 'Bordro Tahakkuk Ettirildiğinde',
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
  CHECK_NOTE_COLLECTED: '🧾',
  HR_PAYROLL_POSTED: '👥',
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
