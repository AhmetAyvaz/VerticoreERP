import { IdCard } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1/2.B (İnsan Kaynaklari &gt; Kurulum &gt; Unvan Listesi, /hr/setup/titles) -
 * Personel Ekle/Duzenle modalindaki "Unvan" alanini besler (bkz. PersonnelListPage.tsx). */
export function TitlesPage() {
  return (
    <MasterDataSetupPage
      category="HR_JOB_TITLE" excelEntityKey="MD_HR_JOB_TITLE"
      title="Unvan Listesi"
      itemLabel="Unvan"
      icon={IdCard}
      showCode
      codeLabel="Unvan Kodu"
      extraLabel="Yabanci Dil Karsiligi"
      breadcrumbModule="Insan Kaynaklari"
    />
  )
}
