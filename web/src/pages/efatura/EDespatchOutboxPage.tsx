import { DeliveryNoteListPage } from '../delivery-notes/DeliveryNoteListPage'

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 14 - "E-Dönüşüm > e-İrsaliye > Giden İrsaliyeler". SATIŞ yönündeki, GİB'e
 * fiilen gönderilmiş (state artık TASLAK/ONAY_BEKLIYOR/GONDERIME_HAZIR değil) irsaliyelerin
 * filtrelenmiş görünümü -
 * `DeliveryNoteListPage.tsx`nin KENDİSİDİR (kod tekrarı yok), yalnızca `mode="sent"` ile
 * daraltılır (bkz. o dosyanın sınıf yorumu).
 */
export function EDespatchOutboxPage() {
  return <DeliveryNoteListPage direction="SALES" mode="sent" />
}
