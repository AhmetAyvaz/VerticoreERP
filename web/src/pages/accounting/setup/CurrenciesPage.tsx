import { Coins } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; Para Birimleri, /accounting/setup/currencies) -
 * eskiden "Sistem Tanimlamalari &gt; Finans &amp; Vergi Tanimlari" sekmesiydi. Para Birimi ISO
 * kodu, Musteri/Tedarikci/Fatura formlarindaki "Para Birimi" dropdown'unu besler. */
export function CurrenciesPage() {
  return <MasterDataSetupPage category="CURRENCY" excelEntityKey="MD_CURRENCY" title="Para Birimleri" itemLabel="Para Birimi" icon={Coins} showCode codeLabel="ISO Kodu" extraLabel="Sembol" />
}
