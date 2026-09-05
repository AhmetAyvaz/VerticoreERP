import { Building2 } from 'lucide-react'
import { PartyGroupListPage } from '../../components/PartyGroupListPage'

/** bkz. GÖREV bölüm 2 (SATIN ALMA &gt; Kurulum &gt; Tedarikçi Grup Listesi). */
export function SupplierGroupListPage() {
  return (
    <PartyGroupListPage
      apiBase="/api/supplier-groups"
      breadcrumbModule="Satın Alma Yönetimi"
      title="Tedarikçi Grup Listesi"
      itemLabel="Tedarikci Grubu"
      icon={Building2}
      excelEntityKey="SUPPLIER_GROUPS"
    />
  )
}
