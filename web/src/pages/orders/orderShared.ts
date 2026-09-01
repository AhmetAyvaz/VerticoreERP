// bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) bölüm 3 - durum rozetleri.
// Fatura/İrsaliyeye ait GİB/e-belge durumları teklif/sipariş durumlarıyla KARIŞTIRILMAZ.
// bkz. PROGRESS madde 118 bölüm 2 - "Gönder/Gönderildi" statüsü hiyerarşik olarak hatalıydı;
// SENT ve PENDING_APPROVAL artık kullanıcıya "Kaydedildi" olarak gösterilir (nötr gri badge).
// Backend enum değerleri (SENT / PENDING_APPROVAL) DEĞİŞMEDİ - yalnızca sunum.

export type ModuleKind = 'SALES' | 'PURCHASE'

export const OFFER_STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Taslak',
  SENT: 'Kaydedildi',
  ACCEPTED: 'Kabul Edildi',
  REJECTED: 'Reddedildi',
  EXPIRED: 'Süresi Doldu',
  CONVERTED_TO_ORDER: 'Siparişe Dönüştü',
  CANCELLED: 'İptal Edildi',
}

export const ORDER_STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Taslak',
  PENDING_APPROVAL: 'Kaydedildi',
  APPROVED: 'Onaylı',
  PARTIALLY_FULFILLED: 'Kısmen Sevk Edildi',
  PARTIALLY_RECEIVED: 'Kısmen Mal Kabul',
  FULFILLED: 'Tamamlandı',
  CANCELLED: 'İptal Edildi',
}

/** İlgili `index.css` .status-* renk sınıfına eşler (yoksa .status-default gri). */
export function statusBadgeClass(status?: string): string {
  switch (status) {
    case 'DRAFT':
      return 'status-badge status-draft'
    case 'SENT':
    case 'PENDING_APPROVAL':
      // bkz. madde 118 bölüm 2 - "Kaydedildi" nötr gri (Fatura taslak badge'i gibi).
      return 'status-badge status-default'
    case 'ACCEPTED':
    case 'APPROVED':
    case 'FULFILLED':
      return 'status-badge status-approved'
    case 'PARTIALLY_FULFILLED':
    case 'PARTIALLY_RECEIVED':
      return 'status-badge status-pending'
    case 'CONVERTED_TO_ORDER':
      return 'status-badge status-invoiced'
    case 'REJECTED':
    case 'CANCELLED':
    case 'EXPIRED':
      return 'status-badge status-cancelled'
    default:
      return 'status-badge status-default'
  }
}

export const money = (n?: number) =>
  (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export const qty = (n?: number) =>
  (n ?? 0).toLocaleString('tr-TR', { maximumFractionDigits: 3 })
