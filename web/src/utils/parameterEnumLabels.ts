/** Kontrol Paneli seçim (ENUM) parametre değerlerinin kullanıcıya gösterilen Türkçe karşılıkları; saklanan değer değişmez. */
const LABELS: Record<string, string> = {
  ALLOW: 'İzin ver',
  WARN: 'Uyar',
  WARN_AND_ALLOW: 'Uyar ve izin ver',
  BLOCK: 'Engelle',
  BLOCK_NEW_DN: 'Yeni irsaliyeyi engelle',
  ALLOW_PARTIAL: 'Kısmi izin ver',
  REQUIRE_PIN: 'PIN iste',
  OFF: 'Kapalı',
  NONE: 'Hiçbiri',
  AUDIT_LOG: 'Denetim izine yaz',
  CORPORATE: 'Kurumsal',
  INDIVIDUAL: 'Bireysel',
  DRAFT_DELETE_ONLY: 'Yalnızca taslak silinebilir',
  REVERSAL_ENTRY: 'Ters kayıtla düzeltilir',
  BOTH_ALLOWED: 'İkisi de serbest',
  FEFO: 'FEFO (son kullanma tarihi önce)',
  FIFO: 'FIFO (ilk giren ilk çıkar)',
  LIFO: 'LIFO (son giren ilk çıkar)',
  WEIGHTED_AVERAGE: 'Hareketli ağırlıklı ortalama',
  LAST_PURCHASE_PRICE: 'Son alış fiyatı',
  DIGER: 'Diğer',
  HEADER_APIVENDOR: 'Başlıkta API anahtarı (özel sağlayıcı)',
  ON_SAVE: 'Kayıtta',
  ON_APPROVE: 'Onayda',
  ON_CONFIRM: 'GİB Onayında',
  ON_DELIVERY_NOTE: 'İrsaliyede',
  OPEN_DELIVERY_NOTE: 'Açık irsaliye',
  DIRECT_INVOICE: 'Doğrudan fatura',
  SAME_DAY: 'Aynı gün',
  PREVIOUS_DAY_FIXED: 'Önceki gün sabit',
  VUK: 'VUK (yıllık, mali yıl)',
  TFRS: 'TFRS (aylık kıst)',
}

export function parameterEnumLabel(value: string): string {
  return LABELS[value] ?? value
}
