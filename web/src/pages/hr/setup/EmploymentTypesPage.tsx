import { Clock } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1/2.C (İnsan Kaynaklari &gt; Kurulum &gt; Calisma Turu Listesi,
 * /hr/setup/employment-types) - Personel Ekle/Duzenle modalindaki "Calisma Turu" alanini
 * besler (bkz. PersonnelListPage.tsx). Kod degerleri (V49 seed'i) BILINCLI olarak eski
 * EmploymentType enum adlarinin (TAM_ZAMANLI/YARI_ZAMANLI/STAJYER) AYNISI - mevcut kayitlar
 * veri tasima olmadan calismaya devam eder (bkz. Employee.java javadoc). */
export function EmploymentTypesPage() {
  return (
    <MasterDataSetupPage
      category="HR_EMPLOYMENT_TYPE" excelEntityKey="MD_HR_EMPLOYMENT_TYPE"
      title="Çalışma Türü Listesi"
      itemLabel="Çalışma Türü"
      icon={Clock}
      showCode
      codeLabel="Çalışma Türü Kodu"
      breadcrumbModule="İnsan Kaynakları"
    />
  )
}
