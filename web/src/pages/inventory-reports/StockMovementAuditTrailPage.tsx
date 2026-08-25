import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { StockMovementLogRow } from '../../api/types'
import { History } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 1 (Ekran 3 - Stok Hareket Logu, kapsamı
 * "kendi tasarımımla tamamla" kararıyla bu görevde tasarlanmıştır - bkz. PROGRESS.md).
 *
 * Mevcut İşlemler > Stok Hareketleri (`InventoryTransactionsPage.tsx`) ekranından FARKI: (a)
 * ürün bazında kronolojik "Bakiye" (running balance) kolonu, (b) sunucu tarafında tarih
 * aralığı filtresi, (c) "Raporlar" altında salt-okunur bir denetim izi (audit trail) olarak
 * konumlandırılması. `stock_movements` tablosu DB seviyesinde DEĞİŞTİRİLEMEZ (bkz. V46
 * migration trigger) - bu ekranın gösterdiği veri KALICI bir kayıttır, hiçbir düzenleme/silme
 * aksiyonu YOKTUR (bilinçli tasarım - salt görüntüleme).
 */
export function StockMovementAuditTrailPage() {
  const [rows, setRows] = useState<StockMovementLogRow[]>([])
  const [dateFrom, setDateFrom] = useState('')
  const [dateTo, setDateTo] = useState('')

  const load = (from = dateFrom, to = dateTo) => {
    apiClient
      .get<StockMovementLogRow[]>('/api/inventory/reports/audit-trail', {
        params: { dateFrom: from || undefined, dateTo: to || undefined },
      })
      .then((res) => setRows(res.data))
  }

  useEffect(() => load(), []) // eslint-disable-line react-hooks/exhaustive-deps

  const qty = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 0, maximumFractionDigits: 3 })
  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: ColumnDef<StockMovementLogRow>[] = [
    {
      key: 'movementDate',
      header: 'Tarih',
      accessor: (r) => r.movementDate?.replace('T', ' ').slice(0, 19) ?? '',
      filterType: 'text',
      width: '160px',
    },
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '-', filterType: 'text', width: '110px' },
    { key: 'productName', header: 'Urun', accessor: (r) => r.productName, filterType: 'text', width: '220px' },
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'text', width: '140px' },
    { key: 'movementType', header: 'Hareket Tipi', accessor: (r) => r.movementType, filterType: 'enum', width: '160px' },
    {
      key: 'sourceDocumentId',
      header: 'Kaynak Belge No',
      accessor: (r) => r.sourceDocumentId ?? '-',
      filterType: 'text',
      width: '120px',
    },
    {
      key: 'quantityIn',
      header: 'Giris',
      accessor: (r) => r.quantityIn ?? 0,
      filterType: 'numberRange',
      width: '100px',
      render: (r) => (r.quantityIn && r.quantityIn > 0 ? <span style={{ color: 'var(--color-success)' }}>+{qty(r.quantityIn)}</span> : '-'),
    },
    {
      key: 'quantityOut',
      header: 'Cikis',
      accessor: (r) => r.quantityOut ?? 0,
      filterType: 'numberRange',
      width: '100px',
      render: (r) => (r.quantityOut && r.quantityOut > 0 ? <span style={{ color: 'var(--color-danger)' }}>-{qty(r.quantityOut)}</span> : '-'),
    },
    {
      key: 'unitCost',
      header: 'Birim Maliyet',
      accessor: (r) => r.unitCost ?? 0,
      filterType: 'numberRange',
      width: '120px',
      render: (r) => (r.unitCost != null ? money(r.unitCost) : '-'),
    },
    {
      key: 'runningBalance',
      header: 'Bakiye',
      accessor: (r) => r.runningBalance,
      filterType: 'numberRange',
      width: '120px',
      render: (r) => <strong style={{ color: r.runningBalance < 0 ? 'var(--color-danger)' : undefined }}>{qty(r.runningBalance)}</strong>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'Stok Hareket Logu']}
        title="Stok Hareket Logu"
        badge={{ icon: History, text: `${rows.length} Hareket` }}
      />
      <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end', marginBottom: '0.75rem' }}>
        <label>
          Baslangic Tarihi
          <input type="date" value={dateFrom} onChange={(e) => setDateFrom(e.target.value)} />
        </label>
        <label>
          Bitis Tarihi
          <input type="date" value={dateTo} onChange={(e) => setDateTo(e.target.value)} />
        </label>
        <button type="button" className="btn btn-secondary" onClick={() => load()}>
          Filtrele
        </button>
        {(dateFrom || dateTo) && (
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => {
              setDateFrom('')
              setDateTo('')
              load('', '')
            }}
          >
            Temizle
          </button>
        )}
      </div>
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} searchPlaceholder="Hareket ara..." />
    </div>
  )
}
