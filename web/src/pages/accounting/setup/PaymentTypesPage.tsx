import { CreditCard } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; Odeme Tipleri, /accounting/setup/payment-types) -
 * eskiden "Sistem Tanimlamalari &gt; Fatura &amp; Satis Tanimlari" sekmesiydi. Tahsilat/Odeme
 * formundaki "Odeme Tipi" dropdown'unu besler. */
export function PaymentTypesPage() {
  return <MasterDataSetupPage category="PAYMENT_TYPE" excelEntityKey="MD_PAYMENT_TYPE" title="Odeme Tipleri" itemLabel="Odeme Tipi" icon={CreditCard} showCode codeLabel="Kod" />
}
