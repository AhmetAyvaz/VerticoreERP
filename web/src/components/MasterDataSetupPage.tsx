import { type LucideIcon } from 'lucide-react'
import { MasterDataSection } from './MasterDataSection'
import { PageHeader } from './PageHeader'

/**
 * bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN KALDIRILMASI"
 * master prompt bölüm 1/2 - eskiden `FinanceParametersPage.tsx`/`InvoicingParametersPage.tsx`
 * altında sekme (Tabs) olarak duran 6 parametre ekranının (Vergi Daireleri/Para Birimleri/KDV
 * Oranları/Fatura Senaryoları/Fatura Tipleri/Ödeme Tipleri) HER BİRİ artık Muhasebe > Kurulum
 * altında bağımsız bir sayfadır. `PartyGroupListPage.tsx`nin (Müşteri/Tedarikçi Grup Listesi)
 * KULLANDIĞI "ince sarmalayıcı + ortak bileşen" deseninin AYNISI: iş mantığı (liste/CRUD, salt
 * Aktif/Pasif - fiziksel silme YOK) zaten var olan {@link MasterDataSection}'da tek yerde durur,
 * bu bileşen yalnızca standart `PageHeader` (breadcrumb/başlık/rozet) ekler - 6 ayrı sayfa
 * dosyası bu bileşenin ince birer çağrısıdır (bkz. `pages/accounting/setup/*.tsx`).
 */
export function MasterDataSetupPage({
  category,
  title,
  itemLabel,
  icon: Icon,
  showCode,
  codeLabel,
  extraLabel,
}: {
  category: string
  title: string
  /** Tekil isim - "Yeni Vergi Dairesi Ekle" gibi başlıklarda kullanılır (bkz. MasterDataSection). */
  itemLabel: string
  icon: LucideIcon
  showCode?: boolean
  codeLabel?: string
  extraLabel?: string
}) {
  return (
    <div>
      <PageHeader breadcrumb={['Muhasebe Yonetimi', 'Kurulum', title]} title={title} badge={{ icon: Icon, text: 'Kurulum' }} />
      <div className="card">
        <MasterDataSection category={category} itemLabel={itemLabel} showCode={showCode} codeLabel={codeLabel} extraLabel={extraLabel} />
      </div>
    </div>
  )
}
