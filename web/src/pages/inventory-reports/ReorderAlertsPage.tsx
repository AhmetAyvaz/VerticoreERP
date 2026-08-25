import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { ReorderAlertRow } from '../../api/types'
import { AlertTriangle } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 1/4 (Ekran 2 - Kritik Stok Alarmı). Sunucu
 * zaten yalnızca `qtyAvailable <= minLimit AND minLimit > 0` olan (bkz.
 * InventoryAnalyticsService#reorderAlerts) satırları döner - bu ekran ekstra bir filtre
 * UYGULAMAZ, doğrudan alarmda olan ürünleri listeler.
 */
export function ReorderAlertsPage() {
  const [rows, setRows] = useState<ReorderAlertRow[]>([])

  useEffect(() => {
    apiClient.get<ReorderAlertRow[]>('/api/inventory/reports/reorder-alerts').then((res) => setRows(res.data))
  }, [])

  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })

  const columns: ColumnDef<ReorderAlertRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', width: '120px' },
    { key: 'productName', header: 'Urun Adi', accessor: (r) => r.productName, filterType: 'text', width: '240px' },
    { key: 'unit', header: 'Birim', accessor: (r) => r.unit ?? '-', filterType: 'text', width: '90px' },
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
      render: (r) => <strong style={{ color: 'var(--color-danger)' }}>{qty(r.qtyAvailable)}</strong>,
    },
    {
      key: 'minLimit',
      header: 'Kritik Limit',
      accessor: (r) => r.minLimit,
      filterType: 'numberRange',
      width: '120px',
      render: (r) => qty(r.minLimit),
    },
    {
      key: 'qtyOnWay',
      header: 'Yolda (Acik Siparis)',
      accessor: (r) => r.qtyOnWay,
      filterType: 'numberRange',
      width: '150px',
      render: (r) =>
        r.qtyOnWay > 0 ? (
          <span className="status-badge status-approved">{qty(r.qtyOnWay)}</span>
        ) : (
          <span className="status-badge status-cancelled">Yolda Degil</span>
        ),
    },
    {
      key: 'shortageQty',
      header: 'Eksik Miktar',
      accessor: (r) => r.shortageQty,
      filterType: 'numberRange',
      width: '130px',
      render: (r) => <span className="status-badge status-cancelled">{qty(r.shortageQty)}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'Kritik Stok Alarmi']}
        title="Kritik Stok Alarmi"
        badge={{ icon: AlertTriangle, text: `${rows.length} Urun Kritik Seviyede` }}
      />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.productId} searchPlaceholder="Urun ara..." />
    </div>
  )
}
