import { Percent, Receipt } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, SpecialTaxDefinition } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PageHeader } from '../../components/PageHeader'
import { masterDataValue, useMasterData } from '../../hooks/useMasterData'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 3 (Bölüm C) - KDV + ÖTV/ÖİV'in muhasebe hesap
 * bağlantılarını TEK sayfada toplar.
 *
 * <p>KDV bölümü SALT-OKUNUR: hedef hesap (600.xx) admin'in seçtiği bir kayıt DEĞİL, oran
 * üzerinden {@code VatSubAccounts.account(baseCode, rate)} formülüyle otomatik hesaplanır (bkz.
 * backend `com.serp.engine.VatSubAccounts`) - burada yalnızca bilgi amaçlı gösterilir, gerçek
 * yönlendirme kuralı Otomatik Yevmiye Kuralları ekranından yönetilir.
 *
 * <p>ÖTV/ÖİV bölümü DÜZENLENEBİLİR: `SpecialTaxDefinitionController`'daki
 * (`/api/accounting/special-taxes`) AYNI `accountCode` alanı, AYNI uç - buradan yapılan
 * değişiklik Özel Vergi Listesi ekranında OTOMATİK görünür (aynı satır).
 */
export function TaxAccountMappingsPage() {
  const [taxDefs, setTaxDefs] = useState<SpecialTaxDefinition[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const { items: vatRates } = useMasterData('VAT_RATE')
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<SpecialTaxDefinition[]>('/api/accounting/special-taxes').then((res) => setTaxDefs(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const saveAccountCode = async (def: SpecialTaxDefinition, accountCode: string) => {
    try {
      await apiClient.put(`/api/accounting/special-taxes/${def.id}`, { ...def, accountCode: accountCode || undefined })
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${def.name} güncellendi.` })
      load()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap kodu kaydedilemedi',
      })
    }
  }

  // bkz. sınıf yorumu - "600." + 2 haneli oran eki (VatSubAccounts.suffix ile AYNI formül).
  const vatRows = vatRates
    .map((it) => {
      const rate = Math.round(Number(masterDataValue(it)) || 0)
      return { rate, account: `600.${String(Math.max(rate, 0)).padStart(2, '0')}`, name: it.name }
    })
    .sort((a, b) => a.rate - b.rate)

  const taxColumns: ColumnDef<SpecialTaxDefinition>[] = [
    { key: 'code', header: 'Kod', accessor: (t) => t.code, filterType: 'text', width: '120px' },
    { key: 'name', header: 'Vergi Adı', accessor: (t) => t.name, filterType: 'text' },
    {
      key: 'accountCode',
      header: 'Muhasebe Hesap Kodu',
      accessor: (t) => t.accountCode ?? '-',
      filterType: 'text',
      width: '300px',
      render: (t) => (
        <AccountOrTokenPicker
          accounts={accounts}
          tokens={[]}
          value={t.accountCode ?? ''}
          onChange={(code) => saveAccountCode(t, code)}
          placeholder="Boş = varsayılan 360.05..."
        />
      ),
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (t) => (t.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '100px',
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Vergi Hesap Bağlantısı']}
        title="Vergi Hesap Bağlantısı"
        badge={{ icon: Receipt, text: `${taxDefs.length} Özel Vergi Tanımı` }}
      />

      <FormSectionCard
        icon={Percent}
        title="KDV (salt-okunur referans)"
        description="KDV hesabı admin'in seçtiği bir kayıt değil, oran üzerinden otomatik hesaplanır - burada yalnızca bilgi amaçlı gösterilir. Değiştirmek için Muhasebe > Kurulum > Otomatik Yevmiye Kuralları'na gidin."
      >
        <table className="items-table">
          <thead>
            <tr>
              <th>KDV Oranı</th>
              <th>Hedef Hesap (Satış)</th>
            </tr>
          </thead>
          <tbody>
            {vatRows.map((r) => (
              <tr key={r.rate}>
                <td>%{r.rate}</td>
                <td>{r.account}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </FormSectionCard>

      <h3>ÖTV/ÖİV Tanımları</h3>
      <p className="form-hint" style={{ marginTop: 0 }}>
        Boş bırakılan tanımlar varsayılan 360.05 hesabına yazılmaya devam eder - burada yapılan
        değişiklik Muhasebe &gt; Tanımlamalar &gt; Özel Vergi Listesi'nde de aynen görünür.
      </p>
      <DataTable
        rows={taxDefs}
        columns={taxColumns}
        getRowId={(t) => t.id!}
        searchPlaceholder="Özel vergi tanımı ara..."
        storageKey="table_tax_account_mappings_v1"
      />
    </div>
  )
}
