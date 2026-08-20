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
