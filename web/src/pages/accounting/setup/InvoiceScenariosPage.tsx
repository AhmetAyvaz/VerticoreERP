import { ClipboardList } from 'lucide-react'
import { MasterDataSetupPage } from '../../../components/MasterDataSetupPage'

/** bkz. GÖREV bölüm 1 (Muhasebe &gt; Kurulum &gt; Fatura Senaryolari,
 * /accounting/setup/invoice-scenarios) - eskiden "Sistem Tanimlamalari &gt; Fatura &amp; Satis
 * Tanimlari" sekmesiydi. Satis/Satin Alma Faturasi formundaki "Fatura Senaryosu" dropdown'unu
 * besler (bkz. TEMEL_FATURA/TICARI_FATURA/EARSIV - PERSONEL FORMU VE FATURA YÖNETİMİ HATA
 * DÜZELTME master promptunda Fatura Listesi'nde bu KODLARIN etiketleri bu tablodan okunur). */
export function InvoiceScenariosPage() {
  return <MasterDataSetupPage category="INVOICE_PROFILE" excelEntityKey="MD_INVOICE_PROFILE" title="Fatura Senaryoları" itemLabel="Fatura Senaryosu" icon={ClipboardList} showCode codeLabel="Kod" />
}
