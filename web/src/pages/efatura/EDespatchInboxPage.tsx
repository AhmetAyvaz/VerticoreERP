import { DeliveryNoteListPage } from '../delivery-notes/DeliveryNoteListPage'

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 14 - "E-Dönüşüm > e-İrsaliye > Gelen İrsaliyeler". SATIN ALMA yönündeki, GİB'e
 * fiilen gönderilmiş irsaliyelerin filtrelenmiş görünümü - bkz. EDespatchOutboxPage.tsx'teki
 * AYNI açıklama.
 */
export function EDespatchInboxPage() {
  return <DeliveryNoteListPage direction="PURCHASE" mode="sent" />
}
