import { Building2 } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1/2.A (İnsan Kaynaklari &gt; Kurulum &gt; Departman Listesi,
 * /hr/setup/departments) - Personel Ekle/Duzenle modalindaki "Departman" alanini besler
 * (bkz. PersonnelListPage.tsx). */
export function DepartmentsPage() {
  return (
    <MasterDataSetupPage
      category="HR_DEPARTMENT" excelEntityKey="MD_HR_DEPARTMENT"
      title="Departman Listesi"
      itemLabel="Departman"
      icon={Building2}
      showCode
      codeLabel="Departman Kodu"
      breadcrumbModule="Insan Kaynaklari"
    />
  )
}
