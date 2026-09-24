/**
 * `new Date().toISOString()` UTC'ye cevirir, yerel tarihi degil - gece
 * yarisina yakin saatlerde (orn. UTC+3'te 00:00-03:00 arasi) bir gun
 * geriye kayan hatali "bugun" degeri uretir. Formlardaki varsayilan
 * tarih alanlari icin bunun yerine bu fonksiyon kullanilmali.
 */
export function todayLocalDate(): string {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/**
 * bkz. kullanıcının "cari kartındaki vade bilgisi" talimatı - `yyyy-MM-dd` bir tarihe N gün
 * ekler (saat/UTC bileşeni olmadan, salt takvim günü aritmetiği - yukarıdaki timezone
 * tuzağının aynısına düşmemek için manuel Date bileşenleriyle hesaplanır, ISO string parse/
 * toISOString roundtrip'i KULLANILMAZ).
 */
export function addDaysIso(isoDate: string, days: number): string {
  const [y, m, d] = isoDate.split('-').map(Number)
  const dt = new Date(y, (m ?? 1) - 1, d ?? 1)
  dt.setDate(dt.getDate() + days)
  const year = dt.getFullYear()
  const month = String(dt.getMonth() + 1).padStart(2, '0')
  const day = String(dt.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

const ISO_DATE_TIME = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2})(?::\d{2}(?:\.\d+)?)?)?$/

/** `yyyy-MM-dd` / `yyyy-MM-ddTHH:mm[:ss]` metnini `dd.MM.yyyy` / `dd.MM.yyyy HH:mm` yapar; tarih
 * olmayan metni olduğu gibi döndürür (Date parse edilmez → saat dilimi kayması olmaz). */
export function displayCellText(text: string): string {
  const m = ISO_DATE_TIME.exec(text)
  if (!m) return text
  const date = `${m[3]}.${m[2]}.${m[1]}`
  return m[4] ? `${date} ${m[4]}:${m[5]}` : date
}
