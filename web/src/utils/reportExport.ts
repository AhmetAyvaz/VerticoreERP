/**
 * bkz. PROGRESS.md madde 69 (GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET
 * YENİ RAPOR EKRANININ EKLENMESİ" - her 3 rapor sayfasının [Excel]/[PDF]/[Yazdır] butonları).
 * Bilinçli kapsam kararı: projede henüz bir xlsx/pdf üretim kütüphanesi (xlsx, jspdf vb.)
 * YOK; [Excel] bu yüzden Excel'in doğrudan açabildiği bir CSV indirmesi olarak, [PDF]/[Yazdır]
 * ise InvoiceListPage.tsx'teki (bkz. o dosyadaki "Yazdır / PDF" butonu) AYNI, kod tabanında
 * zaten kurulu `window.print()` deseniyle (tarayıcının "PDF olarak kaydet" seçeneği)
 * uygulanmıştır - yeni bir bağımlılık EKLENMEMİŞTİR.
 */
export function exportRowsAsCsv(filename: string, headers: string[], rows: (string | number | null | undefined)[][]) {
  const escape = (v: string | number | null | undefined) => {
    // Türkçe Excel ondalık ayracı virgül bekler; nokta ile yazılan sayılar metin olarak açılıyordu.
    let s = v === null || v === undefined ? '' : typeof v === 'number' ? String(v).replace('.', ',') : String(v)
    // CSV/formül enjeksiyonu: metin hücre = + - @ ile başlıyorsa Excel formül sanmasın diye başına kesme işareti konur (sayılar etkilenmez).
    if (typeof v === 'string' && /^[=+\-@\t\r]/.test(s) && !/^[+-]?[\d.,\s]+$/.test(s)) s = `'${s}`
    return /[";\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
  }
  const lines = [headers.map(escape).join(';'), ...rows.map((r) => r.map(escape).join(';'))]
  // bkz. Excel'in Türkçe yerelde ";" ayracı beklemesi ve BOM olmadan Türkçe karakterleri
  // bozması - UTF-8 BOM eklenir.
  const blob = new Blob(['﻿' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}

export function formatMoney(n: number | null | undefined): string {
  return (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 1 "Formatlama" - Tarihler
 * `tr-TR` formatında gösterilir. Yalnızca tarih (saat yoksa) veya tarih+saat (ISO string'de 'T'
 * varsa) ayrımı otomatik yapılır. */
export function formatDateTR(value: string | null | undefined): string {
  if (!value) return '-'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return value.includes('T')
    ? date.toLocaleString('tr-TR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' })
    : date.toLocaleDateString('tr-TR')
}
