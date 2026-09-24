import { HelpButton } from '../../help/HelpButton'
import { ArrowLeft } from 'lucide-react'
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
      <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--space-3)', marginBottom: 'var(--space-3)' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/accounting/journal-entries')}>
          <ArrowLeft size={16} /> Yevmiye Fiş Listesine Dön
        </button>
        <h2 style={{ margin: 0 }}>Yeni Yevmiye Fişi</h2><HelpButton />
      </div>
      <JournalEntryForm onSaved={onSaved} />
    </div>
  )
}
