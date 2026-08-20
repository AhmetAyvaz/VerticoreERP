import { MasterDataSection } from '../../components/MasterDataSection'
import { Tabs } from '../../components/Tabs'

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari > Fatura & Satis
 * Tanimlari" (/settings/invoicing-parameters). Fatura Senaryolari, Fatura
 * Tipleri, Odeme Tipleri ekranlari - Satis/Satin Alma Faturasi ve
 * Tahsilat/Odeme formlarindaki ilgili dropdown'lari besler.
 */
export function InvoicingParametersPage() {
  return (
    <div>
      <h2>Fatura &amp; Satis Tanimlari</h2>
      <p className="form-hint">
        Satis ve Satin Alma faturasi formlarindaki Fatura Senaryosu/Fatura Tipi ile Tahsilat/Odeme formundaki Odeme Tipi
        dropdown'larini besleyen tanimlar.
      </p>
      <Tabs
        tabs={[
          {
            key: 'invoice_profile',
            label: 'Fatura Senaryolari',
            content: <MasterDataSection category="INVOICE_PROFILE" itemLabel="Fatura Senaryosu" showCode codeLabel="Kod" />,
          },
          {
            key: 'invoice_type',
            label: 'Fatura Tipleri',
            content: <MasterDataSection category="INVOICE_TYPE" itemLabel="Fatura Tipi" showCode codeLabel="Kod" />,
          },
          {
            key: 'payment_type',
            label: 'Odeme Tipleri',
            content: <MasterDataSection category="PAYMENT_TYPE" itemLabel="Odeme Tipi" showCode codeLabel="Kod" />,
          },
        ]}
      />
    </div>
  )
}
