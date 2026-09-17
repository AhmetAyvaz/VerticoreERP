import { useEffect, useState } from 'react'
import { GitBranch } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { LookupField } from '../../components/LookupField'
import { productLookupColumns, productDisplayLabel, productSearchText } from '../../components/lookupColumns'
import { exportRowsAsCsv } from '../../utils/reportExport'

interface Node {
  lotNo?: string
  sourceType: string
  sourceNumber?: string
  movementDate?: string
  partyName?: string
  quantity: number
  direction: 'IN' | 'OUT'
}

interface OnHand {
  lotNo?: string
  serialNo?: string
  warehouseId?: number
  expiryDate?: string
  quantity: number
  status: string
  supplierBatchRef?: string
}

interface Matrix {
  productId: number
  stockCode?: string
  productName?: string
  lotNo?: string
  inbound: Node[]
  outbound: Node[]
  onHand: OnHand[]
  totalIn: number
  totalOut: number
  totalOnHand: number
}

const SOURCE_LABEL: Record<string, string> = {
  PURCHASE_INVOICE: 'Alış Faturası',
  PURCHASE_DELIVERY_NOTE: 'Alış İrsaliyesi',
  SALES_INVOICE: 'Satış Faturası',
  SALES_DELIVERY_NOTE: 'Satış İrsaliyesi',
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - Seri/Lot İzlenebilirlik Matrisi.
 * Bir lot: hangi tedarikçiden / hangi alış belgesiyle girdi → depoda kalan → hangi müşteriye /
 * satış belgesiyle çıktı (geri çağırma / şikâyet kök-neden analizi).
 */
export function TraceabilityMatrixPage() {
  const [products, setProducts] = useState<Product[]>([])
  const [productId, setProductId] = useState<number | ''>('')
  const [lotNo, setLotNo] = useState('')
  const [matrix, setMatrix] = useState<Matrix | null>(null)
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
  }, [])

  const run = () => {
    if (!productId) return
    setLoading(true)
    apiClient
      .get<Matrix>('/api/inventory/traceability', { params: { productId, lotNo: lotNo || undefined } })
      .then((r) => setMatrix(r.data))
      .finally(() => setLoading(false))
  }

  const exportCsv = () => {
    if (!matrix) return
    const all = [...matrix.inbound, ...matrix.outbound]
    exportRowsAsCsv(
      'lot_izlenebilirlik.csv',
      ['Yön', 'Lot No', 'Belge Tipi', 'Belge No', 'Tarih', 'Cari', 'Miktar'],
      all.map((n) => [
        n.direction === 'IN' ? 'GİRİŞ' : 'ÇIKIŞ',
        n.lotNo ?? '',
        SOURCE_LABEL[n.sourceType] ?? n.sourceType,
        n.sourceNumber ?? '',
        n.movementDate ?? '',
        n.partyName ?? '',
        n.quantity,
      ]),
    )
  }

  const renderNodes = (nodes: Node[], emptyText: string) => (
    <div className="report-table-scroll">
      <table className="items-table">
        <thead>
          <tr>
            <th>Lot No</th>
            <th>Belge Tipi</th>
            <th>Belge No</th>
            <th>Tarih</th>
            <th>Cari</th>
            <th style={{ textAlign: 'right' }}>Miktar</th>
          </tr>
        </thead>
        <tbody>
          {nodes.length === 0 && (
            <tr>
              <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                {emptyText}
              </td>
            </tr>
          )}
          {nodes.map((n, i) => (
            <tr key={i}>
              <td>{n.lotNo || '-'}</td>
              <td>{SOURCE_LABEL[n.sourceType] ?? n.sourceType}</td>
              <td>{n.sourceNumber}</td>
              <td>{n.movementDate}</td>
              <td>{n.partyName}</td>
              <td style={{ textAlign: 'right' }}>{n.quantity}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Seri/Lot İzlenebilirlik Matrisi']}
        title="Seri/Lot İzlenebilirlik Matrisi"
        badge={{ icon: GitBranch, text: 'Lot → Tedarikçi → Müşteri' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label style={{ minWidth: '18rem' }}>
            Ürün
            <LookupField
              value={productId}
              onChange={(id) => setProductId(id)}
              options={products}
              getId={(p) => p.id ?? 0}
              columns={productLookupColumns}
              getDisplayLabel={productDisplayLabel}
              searchText={productSearchText}
              placeholder="Ürün seçiniz…"
            />
          </label>
          <label>
            Lot / Parti No (opsiyonel)
            <input value={lotNo} onChange={(e) => setLotNo(e.target.value)} placeholder="Boşsa tüm lotlar" />
          </label>
          <button type="button" className="btn btn-primary" onClick={run} disabled={loading || !productId}>
            {loading ? 'Yükleniyor…' : 'İzini Sür'}
          </button>
          {matrix && (
            <div className="report-toolbar-actions">
              <button type="button" className="btn btn-secondary" onClick={exportCsv}>
                Excel (CSV)
              </button>
            </div>
          )}
        </div>

        {matrix && (
          <>
            <div className="kpi-grid">
              <div className="kpi-card">
                <div className="kpi-card-label">Toplam Giriş</div>
                <div className="kpi-card-value">{matrix.totalIn}</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-card-label">Toplam Çıkış</div>
                <div className="kpi-card-value">{matrix.totalOut}</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-card-label">Depoda Kalan</div>
                <div className="kpi-card-value">{matrix.totalOnHand}</div>
              </div>
            </div>

            <h4>Giriş (Tedarikçi → Lot)</h4>
            {renderNodes(matrix.inbound, 'Bu ürün/lot için lot bilgili alış belgesi bulunamadı.')}

            <h4 style={{ marginTop: 'var(--space-4)' }}>Depoda Kalan Partiler</h4>
            <div className="report-table-scroll">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Lot No</th>
                    <th>Seri No</th>
                    <th>SKT</th>
                    <th>Durum</th>
                    <th>Tedarikçi Parti Ref.</th>
                    <th style={{ textAlign: 'right' }}>Miktar</th>
                  </tr>
                </thead>
                <tbody>
                  {matrix.onHand.length === 0 && (
                    <tr>
                      <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                        Depoda bu ürün/lot için kalan parti yok.
                      </td>
                    </tr>
                  )}
                  {matrix.onHand.map((o, i) => (
                    <tr key={i}>
                      <td>{o.lotNo || '-'}</td>
                      <td>{o.serialNo || '-'}</td>
                      <td>{o.expiryDate || '-'}</td>
                      <td>{o.status}</td>
                      <td>{o.supplierBatchRef || '-'}</td>
                      <td style={{ textAlign: 'right' }}>{o.quantity}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <h4 style={{ marginTop: 'var(--space-4)' }}>Çıkış (Lot → Müşteri)</h4>
            {renderNodes(matrix.outbound, 'Bu ürün/lot için lot bilgili satış belgesi bulunamadı.')}

            <p style={{ color: 'var(--color-text-muted)', fontSize: '0.85rem', marginTop: 'var(--space-3)' }}>
              Not: Bir satış birden çok lotu FEFO ile tükettiğinde belge kalemine yalnız ilk lot yazılır; matris
              o kalemi ilk lota atfeder.
            </p>
          </>
        )}
      </div>
    </div>
  )
}
