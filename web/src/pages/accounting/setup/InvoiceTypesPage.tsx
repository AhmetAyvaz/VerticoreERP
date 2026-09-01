import { Files } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; Fatura Tipleri, /accounting/setup/invoice-types) -
 * eskiden "Sistem Tanimlamalari &gt; Fatura &amp; Satis Tanimlari" sekmesiydi. Satis/Satin Alma
 * Faturasi formundaki "Fatura Tipi" dropdown'unu besler. */
export function InvoiceTypesPage() {
  return <MasterDataSetupPage category="INVOICE_TYPE" excelEntityKey="MD_INVOICE_TYPE" title="Fatura Tipleri" itemLabel="Fatura Tipi" icon={Files} showCode codeLabel="Kod" />
}
