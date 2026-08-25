import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CurrentStockStatusRow } from '../../api/types'
import { Gauge } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 1/3 (Ekran 1 - Anlık Stok Durumu). Eski,
 * ham `<table>` tabanlı InventoryReportsPage.tsx'in YERİNE geçen 3 rapordan biri - ortak
 * PageHeader/DataTable tasarım diliyle.
 *
 * `qtyReserved`/`qtyAvailable`nin bu ERP'deki gerçek karşılığı için bkz.
 * InventoryAnalyticsService.java sınıf yorumu (bu projede ayrı bir Sipariş modülü yok -
 * rezervasyon, DRAFT/PENDING_APPROVAL durumundaki Satış Faturalarından canlı hesaplanır).
 */
export function CurrentStockStatusPage() {
  const [rows, setRows] = useState<CurrentStockStatusRow[]>([])

  useEffect(() => {
    apiClient.get<CurrentStockStatusRow[]>('/api/inventory/reports/current-status').then((res) => setRows(res.data))
  }, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })

  const totalValue = rows.reduce((sum, r) => sum + (r.totalValue ?? 0), 0)

  const columns: ColumnDef<CurrentStockStatusRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', width: '120px' },
    { key: 'productName', header: 'Urun Adi', accessor: (r) => r.productName, filterType: 'text', width: '240px' },
    { key: 'unit', header: 'Birim', accessor: (r) => r.unit ?? '-', filterType: 'text', width: '90px' },
    { key: 'warehouseName', header: 'Varsayilan Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'text', width: '160px' },
    {
      key: 'qtyPhysical',
      header: 'Fiziki Miktar',
      accessor: (r) => r.qtyPhysical,
      filterType: 'numberRange',
      width: '130px',
      render: (r) => qty(r.qtyPhysical),
    },
    {
      key: 'qtyReserved',
      header: 'Rezerve',
      accessor: (r) => r.qtyReserved,
      filterType: 'numberRange',
      width: '110px',
      render: (r) => qty(r.qtyReserved),
    },
    {
      key: 'qtyAvailable',
      header: 'Kullanilabilir Stok',
      accessor: (r) => r.qtyAvailable,
      filterType: 'numberRange',
      width: '150px',
      render: (r) => (
        <strong style={{ color: r.qtyAvailable < 0 ? 'var(--color-danger)' : undefined }}>{qty(r.qtyAvailable)}</strong>
      ),
    },
    {
      key: 'costAvg',
      header: 'Ort. Maliyet',
      accessor: (r) => r.costAvg,
      filterType: 'numberRange',
      width: '120px',
      render: (r) => money(r.costAvg),
    },
    {
      key: 'totalValue',
      header: 'Toplam Deger',
      accessor: (r) => r.totalValue,
      filterType: 'numberRange',
      width: '140px',
      render: (r) => money(r.totalValue),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'Anlik Stok Durumu']}
        title="Anlik Stok Durumu"
        badge={{ icon: Gauge, text: `${rows.length} Urun / Toplam Deger ${money(totalValue)} TL` }}
      />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.productId} searchPlaceholder="Urun ara..." />
    </div>
  )
}
