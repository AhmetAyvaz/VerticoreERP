import { MasterDataSection } from '../../components/MasterDataSection'
import { Tabs } from '../../components/Tabs'

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari > Cari Tanimlari"
 * (/settings/crm-parameters). Musteri Gruplari ve Tedarikci Gruplari
 * ekranlari - CustomerForm/SupplierForm'daki "Musteri Grubu"/"Kategori /
 * Sektor" alanlari buradan (useMasterData ile) beslenir.
 */
export function CrmParametersPage() {
  return (
    <div>
      <h2>Cari Tanimlari</h2>
      <p className="form-hint">
        Musteri ve Tedarikci formlarindaki grup/kategori dropdown'larini besleyen tanimlar. Pasife alinan bir grup, yeni
        kayitlarda gizlenir ama gecmis carilerdeki degerini etkilemez.
      </p>
      <Tabs
        tabs={[
          { key: 'customer_group', label: 'Musteri Gruplari', content: <MasterDataSection category="CUSTOMER_GROUP" itemLabel="Musteri Grubu" /> },
          {
            key: 'supplier_group',
            label: 'Tedarikci Gruplari',
            content: <MasterDataSection category="SUPPLIER_GROUP" itemLabel="Tedarikci Grubu" />,
          },
        ]}
      />
    </div>
  )
}
