import { Percent } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; KDV Oranlari, /accounting/setup/vat-rates) -
 * eskiden "Sistem Tanimlamalari &gt; Finans &amp; Vergi Tanimlari" sekmesiydi. Fatura
 * kalemlerindeki "KDV %" alanini besler. */
export function VatRatesPage() {
  return <MasterDataSetupPage category="VAT_RATE" excelEntityKey="MD_VAT_RATE" title="KDV Oranları" itemLabel="KDV Oranı" icon={Percent} showCode codeLabel="Oran (%)" />
}
