/**
 * bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6.B - `TcknValidator.java` (backend) ile BİREBİR AYNI
 * MOD11 algoritması. Yalnızca TAM 11 haneli, ilk hanesi 0 olmayan sayısal girdiler için
 * anlamlıdır - yabancı uyruklu pasaport numaraları bu kontrolün DIŞINDADIR.
 */
export function isValidTcknMod11(rawTckn: string): boolean {
  const tckn = (rawTckn ?? '').trim()
  if (!/^\d{11}$/.test(tckn) || tckn[0] === '0') return false
  const d = tckn.split('').map(Number)
  const oddSum = d[0] + d[2] + d[4] + d[6] + d[8]
  const evenSum = d[1] + d[3] + d[5] + d[7]
  let digit10 = (oddSum * 7 - evenSum) % 10
  if (digit10 < 0) digit10 += 10
  if (digit10 !== d[9]) return false
  const sumFirst10 = d.slice(0, 10).reduce((a, b) => a + b, 0)
  return sumFirst10 % 10 === d[10]
}

/** bkz. DriverService#sanitizePlate (backend) ile AYNI. */
export function sanitizePlate(rawPlate: string): string {
  return (rawPlate ?? '').toUpperCase().replace(/[^A-ZÇĞİÖŞÜ0-9]/g, '')
}
