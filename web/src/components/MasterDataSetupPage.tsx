import { type LucideIcon } from 'lucide-react'
import { useRef, useState } from 'react'
import { ExcelDataOperationsDropdown } from './ExcelDataOperationsDropdown'
import { MasterDataSection, type MasterDataSectionHandle } from './MasterDataSection'
import { PageHeader } from './PageHeader'
import { IfPageAction } from './PermissionGuard'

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
 *
 * bkz. PROGRESS madde 140 - "+ Yeni ... Ekle" butonu artık tablonun üstünde ayrı bir satırda
 * DEĞİL, üst sağ aksiyon alanında "İşlemler ▾" (Excel) dropdown'ının SAĞINDA (İK Kurulum
 * sayfaları standardizasyonu - bu bileşeni paylaşan Muhasebe Kurulum sayfalarına da otomatik
 * yayılır). `MasterDataSection`'a `ref` ile bağlanıp `openNew()`'i tetikler.
 */
export function MasterDataSetupPage({
  category,
  title,
  itemLabel,
  icon: Icon,
  showCode,
  codeLabel,
  extraLabel,
  extraOptions,
  breadcrumbModule,
  excelEntityKey,
}: {
  category: string
  title: string
  /** bkz. PROGRESS madde 120 bölüm 3 - verilirse "İşlemler" (Excel) dropdown'ı gösterilir. */
  excelEntityKey?: string
  /** Tekil isim - "Yeni Vergi Dairesi Ekle" gibi başlıklarda kullanılır (bkz. MasterDataSection). */
  itemLabel: string
  icon: LucideIcon
  showCode?: boolean
  codeLabel?: string
  extraLabel?: string
  /** bkz. MasterDataSection.tsx - "İNSAN KAYNAKLARI KURULUM MODÜLÜ..." master prompt bölüm 2.D. */
  extraOptions?: string[]
  /** bkz. GÖREV bölüm 1 (madde 85) - bu bileşen artık Muhasebe DIŞINDA (İnsan Kaynakları)
   * modüllerden de çağrıldığından breadcrumb'ın modül kısmı parametrik hale getirildi;
   * verilmezse eski davranış (Muhasebe Yonetimi) KORUNUR (geriye dönük uyumlu varsayılan). */
  breadcrumbModule?: string
}) {
  // bkz. PROGRESS madde 120 - Excel import sonrası MasterDataSection'ı remount ederek yeniler.
  const [reloadKey, setReloadKey] = useState(0)
  const sectionRef = useRef<MasterDataSectionHandle>(null)
  return (
    <div>
      <PageHeader
        breadcrumb={[breadcrumbModule ?? 'Muhasebe Yönetimi', 'Kurulum', title]}
        title={title}
        badge={{ icon: Icon, text: 'Kurulum' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            {excelEntityKey && (
              <ExcelDataOperationsDropdown
                entityKey={excelEntityKey}
                entityLabel={itemLabel}
                onImported={() => setReloadKey((k) => k + 1)}
              />
            )}
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => sectionRef.current?.openNew()}>
                + Yeni {itemLabel} Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />
      <div className="card">
        <MasterDataSection
          key={reloadKey}
          ref={sectionRef}
          category={category}
          itemLabel={itemLabel}
          showCode={showCode}
          codeLabel={codeLabel}
          extraLabel={extraLabel}
          extraOptions={extraOptions}
        />
      </div>
    </div>
  )
}
