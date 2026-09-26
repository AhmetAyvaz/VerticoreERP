import { FormPageHeader } from '../../components/FormPageHeader'
import { useNavigate } from 'react-router-dom'
import { JournalEntryForm } from './JournalEntryForm'

/**
 * bkz. "SERP Yevmiye Fişi UI Revizyonu, Otomatik Açıklama Temizliği, e-İrsaliye State Machine
 * ve e-Dönüşüm Aksiyon Yönetimi Refactoring" master prompt bölüm 1 - "Yevmiye Ekle" formu
 * artık Fatura Ekleme Formu'nun (bkz. SalesInvoiceFormPage.tsx) genişlik/padding/kart düzeni
 * ile BİREBİR AYNI mimariyi kullanır: sabit `max-width:960px` + sticky header taşıyan eski
 * `.form-page`/`.form-page-header` kabuğu (bkz. önceki sürüm, madde 63) TAMAMEN kaldırıldı -
 * yerine Fatura'daki gibi düz bir üst "← Listeye Dön" satırı + `.card` sarmalayıcısı geldi
 * (kart genişliği artık sayfanın geri kalanıyla AYNI, dar/sıkışmış görünüm ortadan kalkar).
 * Gerçek `.card` sarmalayıcısı `JournalEntryForm.tsx`nin İÇİNE taşındı (bkz. o dosya) - böylece
 * `JournalEntryDetailPage.tsx`nin DÜZENLEME modunda da AYNI kart görünümünü otomatik alır.
 */
export function JournalEntryCreatePage() {
  const navigate = useNavigate()
  const onSaved = () => navigate('/accounting/journal-entries')

  return (
    <div>
      <FormPageHeader backRoute="/accounting/journal-entries" backLabel="Yevmiye Fiş Listesine Dön" title="Yeni Yevmiye Fişi" hideActions />
      <JournalEntryForm onSaved={onSaved} />
    </div>
  )
}
