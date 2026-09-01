import { Landmark } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; Vergi Daireleri, /accounting/setup/tax-offices) -
 * eskiden "Sistem Tanimlamalari &gt; Finans &amp; Vergi Tanimlari" sekmesiydi. Vergi Dairesi GIB
 * kodu e-Fatura uyumu icin, Musteri/Tedarikci formlarindaki "Vergi Dairesi" dropdown'unu besler. */
export function TaxOfficesPage() {
  return <MasterDataSetupPage category="TAX_OFFICE" excelEntityKey="MD_TAX_OFFICE" title="Vergi Daireleri" itemLabel="Vergi Dairesi" icon={Landmark} showCode codeLabel="GIB Kodu" extraLabel="Il" />
}
