import { Palmtree } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1/2.D (İnsan Kaynaklari &gt; Kurulum &gt; Izin Turu Listesi,
 * /hr/setup/leave-types) - Izin Talebi Ekle modalindaki "Izin Turu" alanini besler (bkz.
 * LeaveRequestsPage.tsx). "Ucret Durumu" (Ucretli/Ucretsiz) `extraOptions` ile sabit secenekli
 * bir select'tir (bkz. MasterDataSection.tsx) - SALT bilgilendiricidir, PayrollService'in
 * eksik gun kesintisi mantigi (UCRETSIZ/HASTALIK_RAPORU KODLARINA gore calisir, bu alana
 * DEGIL - bkz. o servisin yorumu) bundan ETKILENMEZ. Kod degerleri (V49 seed'i) BILINCLI
 * olarak eski LeaveType enum adlarinin AYNISI. */
export function LeaveTypesPage() {
  return (
    <MasterDataSetupPage
      category="HR_LEAVE_TYPE" excelEntityKey="MD_HR_LEAVE_TYPE"
      title="Izin Turu Listesi"
      itemLabel="Izin Turu"
      icon={Palmtree}
      showCode
      codeLabel="Izin Turu Kodu"
      extraLabel="Ucret Durumu"
      extraOptions={['Ucretli', 'Ucretsiz']}
      breadcrumbModule="Insan Kaynaklari"
    />
  )
}
