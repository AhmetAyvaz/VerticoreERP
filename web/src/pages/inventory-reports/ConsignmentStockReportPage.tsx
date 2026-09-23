import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { UnitText } from '../../hooks/useUnitLabel'

interface ConsignmentStockRow {
  productId: number
  productName?: string
  stockCode?: string
  unit?: string
  direction: 'OUT' | 'IN'
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  partyName?: string
  qtyOnHand: number
  /** test.md STK-05 - nazım hesaptaki (maliyet) değer. */
  memoValue?: number
}

/**
 * bkz. UI/UX yeniden tasarım paketi madde 1 - "Konsinye Stok Durumu" raporu: hem "Konsinye Sat"
 * (OUT, malımız müşteride) hem "Konsinye Al" (IN, tedarikçinin malı bizde) yöndeki TÜM açık
 * (faturalanmamış) konsinye bakiyelerini ürün × parti kırılımında, tek bir tabloda listeler.
 * Ürün listesindeki "Konsinye" rozetinden `?productId=` ile filtrelenmiş gelinebilir.
 */
export function ConsignmentStockReportPage() {
  const [searchParams] = useSearchParams()
  const [rows, setRows] = useState<ConsignmentStockRow[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    setLoading(true)
    apiClient
      .get<ConsignmentStockRow[]>('/api/inventory/consignment-balances/all')
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }, [])

  const productIdFilter = searchParams.get('productId')
  const filteredRows = useMemo(() => {
    if (!productIdFilter) return rows
    return rows.filter((r) => String(r.productId) === productIdFilter)
  }, [rows, productIdFilter])

  const columns: ColumnDef<ConsignmentStockRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', width: '140px' },
    { key: 'productName', header: 'Ürün Adı', accessor: (r) => r.productName ?? `#${r.productId}`, filterType: 'text' },
    {
      key: 'direction',
      header: 'Yön',
      accessor: (r) => (r.direction === 'OUT' ? 'Konsinye Sat (bizde çıkış)' : 'Konsinye Al (bizde giriş)'),
      filterType: 'enum',
      enumOptions: ['Konsinye Sat (bizde çıkış)', 'Konsinye Al (bizde giriş)'],
      width: '200px',
    },
    {
      key: 'partyName',
      header: 'Cari',
      accessor: (r) => r.partyName ?? `#${r.partyId}`,
      filterType: 'text',
    },
    {
      key: 'qtyOnHand',
      header: 'Bekleyen Miktar',
      accessor: (r) => r.qtyOnHand,
      filterType: 'numberRange',
      width: '150px',
      render: (r) => (
        <strong>
          {r.qtyOnHand.toLocaleString('tr-TR', { maximumFractionDigits: 3 })} <UnitText code={r.unit} />
        </strong>
      ),
    },
    {
      key: 'memoValue',
      header: 'Nazım Değer',
      accessor: (r) => r.memoValue ?? 0,
      filterType: 'numberRange',
      width: '150px',
      render: (r) => formatMoney(r.memoValue ?? 0),
    },
  ]

  const exportCsv = () =>
    exportRowsAsCsv(
      `konsinye_stok_durumu_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Stok Kodu', 'Ürün Adı', 'Yön', 'Cari', 'Bekleyen Miktar', 'Nazım Değer'],
      filteredRows.map((r) => [
        r.stockCode ?? '',
        r.productName ?? '',
        r.direction === 'OUT' ? 'Konsinye Sat' : 'Konsinye Al',
        r.partyName ?? '',
        r.qtyOnHand,
        r.memoValue ?? 0,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Konsinye Stok Durumu']}
        title="Konsinye Stok Durumu"
        badge={{ icon: Repeat, text: 'Rapor' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
          </div>
        }
      />
      {loading && <p className="form-hint">Yükleniyor...</p>}
      <DataTable
        rows={filteredRows}
        columns={columns}
        getRowId={(r) => `${r.direction}-${r.partyType}-${r.partyId}-${r.productId}`}
        searchPlaceholder="Stok kodu veya ürün adı ara…"
        storageKey="table_consignment_stock_v1"
        emptyMessage="Açık (faturalanmamış) konsinye bakiyesi bulunamadı."
      />
    </div>
  )
}
