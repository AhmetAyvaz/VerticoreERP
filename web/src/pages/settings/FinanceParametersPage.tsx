import { MasterDataSection } from '../../components/MasterDataSection'
import { Tabs } from '../../components/Tabs'

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari > Finans & Vergi
 * Tanimlari" (/settings/finance-parameters). Vergi Daireleri, Para
 * Birimleri, KDV Oranlari ekranlari - Musteri/Tedarikci "Vergi Dairesi"/
 * "Para Birimi" ve Fatura kalemlerindeki "KDV %" alanlari buradan beslenir.
 */
export function FinanceParametersPage() {
  return (
    <div>
      <h2>Finans &amp; Vergi Tanimlari</h2>
      <p className="form-hint">
        Vergi Dairesi GIB kodu e-Fatura uyumu icin gereklidir. Para Birimi ISO kodu ve KDV Orani, Musteri/Tedarikci/Fatura
        formlarindaki ilgili dropdown'lari besler.
      </p>
      <Tabs
        tabs={[
          {
            key: 'tax_office',
            label: 'Vergi Daireleri',
            content: <MasterDataSection category="TAX_OFFICE" itemLabel="Vergi Dairesi" showCode codeLabel="GIB Kodu" extraLabel="Il" />,
          },
          {
            key: 'currency',
            label: 'Para Birimleri',
            content: <MasterDataSection category="CURRENCY" itemLabel="Para Birimi" showCode codeLabel="ISO Kodu" extraLabel="Sembol" />,
          },
          {
            key: 'vat_rate',
            label: 'KDV Oranlari',
            content: <MasterDataSection category="VAT_RATE" itemLabel="KDV Orani" showCode codeLabel="Oran (%)" />,
          },
        ]}
      />
    </div>
  )
}
