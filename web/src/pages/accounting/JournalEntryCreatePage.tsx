import { ArrowLeft } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { JournalEntryForm } from './JournalEntryForm'

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 6 - Yevmiye Fiş Listesi'ndeki "+ Yeni Fiş Ekle" butonunun açtığı yandan kayar
 * Drawer/Modal KALDIRILDI; işlem artık Fatura Ekleme ekranı mimarisinde tam sayfa bir form
 * (`/accounting/journal-entries/create`) - `JournalEntryDetailPage.tsx`nin DÜZENLEME modunda
 * `JournalEntryForm`ı AYNI `.form-page` kabuğuyla sardığı desenin BİREBİR aynısı (bkz. o
 * dosya), tutarlılık için tekrarlanır.
 */
export function JournalEntryCreatePage() {
  const navigate = useNavigate()
  const onSaved = () => navigate('/accounting/journal-entries')

  return (
    <div className="form-page">
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/accounting/journal-entries')}>
            <ArrowLeft size={16} /> Yevmiye Fiş Listesine Dön
          </button>
          <h2 className="form-page-title">Yeni Yevmiye Fişi</h2>
        </div>
      </div>
      <div className="form-page-body">
        <JournalEntryForm onSaved={onSaved} />
      </div>
    </div>
  )
}
