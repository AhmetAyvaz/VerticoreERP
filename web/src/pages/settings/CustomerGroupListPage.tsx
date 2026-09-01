import { Users } from 'lucide-react'
import { PartyGroupListPage } from '../../components/PartyGroupListPage'

/** bkz. GÖREV bölüm 2 (SATIŞ &gt; Kurulum &gt; Müşteri Grup Listesi). */
export function CustomerGroupListPage() {
  return (
    <PartyGroupListPage
      apiBase="/api/customer-groups"
      breadcrumbModule="Satis Yonetimi"
      title="Musteri Grup Listesi"
      itemLabel="Musteri Grubu"
      icon={Users}
      excelEntityKey="CUSTOMER_GROUPS"
    />
  )
}
