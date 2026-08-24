/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 6 - IBAN
 * Validation Execution Sequence: (1) boşluk/özel karakter temizliği, (2) TR IBAN için 26
 * karakter uzunluk kontrolü, (3) ülke kodu sona taşınıp harfler sayısal karşılıklarına
 * çevrildikten sonra `BigInt` tabanlı gerçek zamanlı MOD97 (ISO 7064) doğrulaması.
 *
 * <p>bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
 * prompt bölüm 3 - GEÇİCİ SÜREÇ KARARI: MOD97 doğrulaması (algoritma KORUNDU, kolayca geri
 * açılabilsin diye SİLİNMEDİ) bu bayrakla devre dışı bırakıldı - {@link ibanValidationMessage}
 * artık HER ZAMAN `null` döner, kullanıcı hiçbir metin/rakam girse de kayıt engellenmez.
 * "Strict Data Sanitization" ise KALICI ve HER ZAMAN aktif: {@link sanitizeIban} artık yalnızca
 * boşluk/tire değil, alfa-nümerik OLMAYAN TÜM karakterleri (`nokta, alt çizgi vb.`) temizler
 * (`iban.replace(/[^A-Z0-9]/g, '')`), veritabanına kirli veri KAYDEDİLMEZ.
 */
const IBAN_MOD97_VALIDATION_ENABLED = false

export function sanitizeIban(raw: string): string {
  return raw.toUpperCase().replace(/[^A-Z0-9]/g, '')
}

/** ISO 13616 MOD97-10 - harfler A=10..Z=35, sayı olarak ardışık yazılır, `BigInt % 97n === 1n`. */
export function isValidIbanMod97(rawIban: string): boolean {
  const iban = sanitizeIban(rawIban)
  if (!/^[A-Z]{2}[A-Z0-9]{10,32}$/.test(iban)) return false
  if (iban.startsWith('TR') && iban.length !== 26) return false

  const rearranged = iban.slice(4) + iban.slice(0, 4)
  let numeric = ''
  for (const ch of rearranged) {
    if (ch >= '0' && ch <= '9') {
      numeric += ch
    } else if (ch >= 'A' && ch <= 'Z') {
      numeric += String(ch.charCodeAt(0) - 55) // A=10 .. Z=35
    } else {
      return false
    }
  }
  try {
    return BigInt(numeric) % 97n === 1n
  } catch {
    return false
  }
}

export function ibanValidationMessage(rawIban: string): string | null {
  // bkz. dosya üstü yorumu - "Geçici Süreç Kararı": MOD97/uzunluk kontrolü tamamen devre dışı.
  if (!IBAN_MOD97_VALIDATION_ENABLED) {
    return null
  }
  const iban = sanitizeIban(rawIban)
  if (!iban) return null
  if (iban.startsWith('TR') && iban.length !== 26) {
    return `TR IBAN 26 karakter olmalıdır (girilen: ${iban.length})`
  }
  if (!isValidIbanMod97(iban)) {
    return 'Geçersiz IBAN (MOD97 doğrulaması başarısız)'
  }
  return null
}
