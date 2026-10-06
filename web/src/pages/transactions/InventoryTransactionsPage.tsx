import {
  ArrowDownLeft,
  ArrowUpRight,
  ClipboardList,
  FileText,
  Link2,
  MinusCircle,
  PlusCircle,
  Receipt,
  RefreshCw,
  TrendingDown,
  TrendingUp,
  Truck,
  Undo2,
  XCircle,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { StockMovement } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { LinkedDocumentsModal, type TraceStep } from '../../components/LinkedDocumentsModal'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { exportRowsAsCsv, formatDateTR, formatMoney } from '../../utils/reportExport'
import { UnitText } from '../../hooks/useUnitLabel'

type Bucket = 'Giris' | 'Cikis' | 'Transfer' | 'SayimEksigi' | 'SayimFazlasi'

/** bkz. GÖREV bölüm 2.C "Hareket Tipleri". `StockMovementType` enum'unun HER değerinin yönünü
 * (Giriş mi Çıkış mı) tek tek eşlemek yerine (FATURA_IPTAL gibi türler HEM giriş HEM çıkış
 * yönünde kullanılabildiğinden, bkz. PROGRESS.md madde 89) satırın KENDİ `quantityIn`/
 * `quantityOut` alanı (bu kod tabanının madde 87/88'den beri kurulu, yön belirleyici tek gerçek
 * kaynağı) okunur - yalnızca SAYIM (Eksik/Fazla ayrımı) ve TRANSFER özel durumlar. */
const CHANNEL_LABELS: Record<string, string> = { SALES_ORDER: 'ERP Siparişi', POS: 'POS', B2B: 'B2B Portal', B2C: 'B2C Mağaza' }

function bucketOf(m: StockMovement): Bucket {
  const qtyOut = m.quantityOut ?? 0
  if (m.movementType === 'SAYIM') return qtyOut > 0 ? 'SayimEksigi' : 'SayimFazlasi'
  if (m.movementType === 'TRANSFER') return 'Transfer'
  return qtyOut > 0 ? 'Cikis' : 'Giris'
}

const BUCKET_META: Record<Bucket, { label: string; icon: LucideIcon; colorClass: string }> = {
  Giris: { label: 'Giriş', icon: ArrowDownLeft, colorClass: 'kpi-card-icon-green' },
  Cikis: { label: 'Çıkış', icon: ArrowUpRight, colorClass: 'kpi-card-icon-red' },
  Transfer: { label: 'Transfer', icon: RefreshCw, colorClass: 'kpi-card-icon-blue' },
  SayimEksigi: { label: 'Sayım Eksiği', icon: MinusCircle, colorClass: 'kpi-card-icon-maroon' },
  SayimFazlasi: { label: 'Sayım Fazlası', icon: PlusCircle, colorClass: 'kpi-card-icon-emerald' },
}

function money(n: number): string {
  return `${formatMoney(n)} TRY`
}

function signedQuantity(m: StockMovement, bucket: Bucket): number {
  const outward = bucket === 'Cikis' || bucket === 'SayimEksigi'
  return outward ? -(m.quantityOut ?? 0) : (m.quantityIn ?? 0)
}

function sourceTargetLabel(m: StockMovement, bucket: Bucket): string {
  const wh = m.warehouseName ?? '-'
  if (!m.partyName) return wh
  const outward = bucket === 'Cikis' || bucket === 'SayimEksigi'
  return outward ? `${wh} → ${m.partyName}` : `${m.partyName} → ${wh}`
}

/** bkz. GÖREV bölüm 1 "İlişkili Evrak Modalı" - stok hareketi zinciri burada iki adımlıdır:
 * kaynak evrak (varsa, `relatedDocumentNumber`) -> bu stok hareketi. Kaynak evrak türü
 * movementType önekinden çözülür (bkz. StockMovementController#resolveRelatedDocument'in AYNI
 * aile ayrımı). */
function sourceDocMeta(movementType: string): { label: string; icon: LucideIcon; colorClass: string } {
  if (movementType.startsWith('FATURA')) return { label: 'Fatura', icon: FileText, colorClass: 'kpi-card-icon-blue' }
  if (movementType.startsWith('IRSALIYE') || movementType === 'KISMI_KABUL_KARANTINA') return { label: 'İrsaliye', icon: Truck, colorClass: 'kpi-card-icon-orange' }
  if (movementType.startsWith('IADE')) return { label: 'İade', icon: Undo2, colorClass: 'kpi-card-icon-purple' }
  if (movementType === 'SAYIM') return { label: 'Sayım Fişi', icon: ClipboardList, colorClass: 'kpi-card-icon-yellow' }
  if (movementType.startsWith('POS_')) return { label: 'POS Fişi', icon: Receipt, colorClass: 'kpi-card-icon-emerald' }
  return { label: 'Evrak', icon: FileText, colorClass: 'kpi-card-icon-blue' }
}

function buildTraceSteps(m: StockMovement, bucket: Bucket): TraceStep[] {
  const meta = BUCKET_META[bucket]
  const amount = Math.abs(signedQuantity(m, bucket)) * (m.unitCost ?? 0)
  const current: TraceStep = {
    key: 'mv',
    icon: meta.icon,
    colorClass: meta.colorClass,
    typeLabel: `Stok Hareketi (${meta.label})`,
    number: m.productStockCode ?? m.productName ?? `#${m.id}`,
    date: m.movementDate,
    amount,
    current: true,
  }
  if (!m.relatedDocumentNumber) return [current]
  const src = sourceDocMeta(m.movementType)
  return [{ key: 'src', icon: src.icon, colorClass: src.colorClass, typeLabel: src.label, number: m.relatedDocumentNumber }, current]
}

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri) ve docs/ui-patterns.md SS3/SS4. "KONSOLİDE HAREKET
 * MODÜLLERİ REFACTORING" master prompt bölüm 1/2.C - KPI Header Grid, filtre barı, "Bağlı
 * Evraklar" modalı ve GÖREV'in tam 5'li Hareket Tipi ikon şeması (Giriş/Çıkış/Transfer/Sayım
 * Eksiği/Sayım Fazlası) eklendi. "Stok Kodu & Ürün Adı"/"Kaynak-Hedef Depo-Cari"/"İlgili Belge
 * No" kolonları backend'in (bkz. StockMovementController) YENİ çözümlenmiş alanlarını kullanır.
 *
 * <p>bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master prompt bölüm
 * 1 - rota `/inventory/transactions`'tan `/inventory/reports/movements`'a taşındı (RAPORLAR
 * akordiyonuna). Bölüm 2-3'ün Belge No/Tip/Evrak Tipi/Evrak Durumu sütun spesifikasyonu bu
 * sayfaya UYGULANMADI - o bölümlerin durum sözlüğü (Taslak/Gönderime Hazır/Kesinleşti vb.)
 * Fatura/İrsaliye evrak modeline özgüdür, bu sayfanın satırları (Hareket Tipi: Giriş/Çıkış/
 * Transfer/Sayım Eksiği/Sayım Fazlası) TAMAMEN farklı bir kavram kümesidir - kendi, madde
 * 89'da zaten kurulan kolon mimarisi korundu, yalnızca Bağlı Evraklar modalı (bölüm 4, tarih/
 * tutar zenginleştirmesi) ve rota taşınması (bölüm 1) uygulandı.
 *
 * GÖREV'in ortak KPI 4'lüsü (Aktif/Açık İşlem Sayısı, Tamamlanan/Faturalanan Tutar) bir stok
 * hareket DEFTERİ (append-only ledger, iş-akışı durumu OLMAYAN değişmez kayıtlar) için birebir
 * uygulanamaz - en yakın anlamlı karşılıklarına uyarlandı (bkz. PROGRESS.md madde 89): KPI2 ->
 * "Depoya Giren Hareket Sayısı" (quantityIn>0 satır sayısı), KPI3 -> "Depodan Çıkan Hareket
 * Tutarı" (Σ quantityOut*unitCost). KPI4 ("İptal/Red Sayısı") tek istisna - bu deftere GERÇEKTEN
 * ait FATURA_IPTAL/IRSALIYE_IPTAL hareket türleriyle DOĞRUDAN, uyarlamasız eşleşir. */
export function InventoryTransactionsPage() {
  const [movements, setMovements] = useState<StockMovement[]>([])
  const [traceRow, setTraceRow] = useState<StockMovement | null>(null)
  // bkz. "UI/UX Standardizasyonu" yönergesi madde 1.2 - özet kartları varsayılan gizli.
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)

  const exportCsv = () =>
    exportRowsAsCsv(
      `stok_hareketleri_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Hareket Tipi', 'Tarih', 'Stok Kodu', 'Ürün', 'Kaynak/Hedef', 'Miktar', 'Birim', 'Birim Fiyat', 'Toplam Tutar', 'Bakiye', 'İlgili Belge'],
      movements.map((m) => {
        const b = bucketOf(m)
        const q = signedQuantity(m, b)
        return [
          BUCKET_META[b].label, m.movementDate ?? '', m.productStockCode ?? '', m.productName ?? '',
          sourceTargetLabel(m, b), q, m.unit ?? '', m.unitCost ?? 0,
          Math.abs(q) * (m.unitCost ?? 0), m.runningBalance ?? 0, m.relatedDocumentNumber ?? '',
        ]
      }),
    )

  useEffect(() => {
    apiClient.get<StockMovement[]>('/api/inventory/stock-movements').then((res) => setMovements(res.data))
  }, [])

  const kpi = useMemo(() => {
    const totalVolume = movements.reduce((sum, m) => sum + ((m.quantityIn ?? 0) + (m.quantityOut ?? 0)) * (m.unitCost ?? 0), 0)
    const inboundCount = movements.filter((m) => (m.quantityIn ?? 0) > 0).length
    const outboundAmount = movements.reduce((sum, m) => sum + (m.quantityOut ?? 0) * (m.unitCost ?? 0), 0)
    const cancelledCount = movements.filter((m) => m.movementType === 'FATURA_IPTAL' || m.movementType === 'IRSALIYE_IPTAL').length
    return { totalVolume, inboundCount, outboundAmount, cancelledCount }
  }, [movements])

  const columns: ColumnDef<StockMovement>[] = [
    {
      key: 'sourceChannel',
      header: 'Kaynak',
      accessor: (m) => CHANNEL_LABELS[m.sourceChannel ?? ''] ?? '—',
      filterType: 'enum',
      enumOptions: ['—', ...Object.values(CHANNEL_LABELS)],
      width: '120px',
    },
    {
      key: 'bucket',
      header: 'Hareket Tipi',
      accessor: (m) => BUCKET_META[bucketOf(m)].label,
      filterType: 'enum',
      enumOptions: Object.values(BUCKET_META).map((b) => b.label),
      width: '150px',
      render: (m) => {
        const bucket = bucketOf(m)
        const meta = BUCKET_META[bucket]
        const Icon = meta.icon
        return (
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
            <span className={`kpi-card-icon ${meta.colorClass}`}>
              <Icon size={14} />
            </span>
            {meta.label}
          </span>
        )
      },
    },
    {
      key: 'movementDate',
      header: 'Tarih & Saat',
      accessor: (m) => m.movementDate ?? '',
      filterType: 'dateRange',
      // bkz. PROGRESS madde 139 - eski "Stok Hareket Logu" ekranı saniye hassasiyetinde zaman
      // damgası gösteriyordu; bu sayfaya (formatDateTR dakika hassasiyetinde) tam ISO değer
      // title tooltip'i olarak korunur.
      render: (m) => <span title={m.movementDate?.replace('T', ' ').slice(0, 19)}>{formatDateTR(m.movementDate)}</span>,
    },
    {
      key: 'product',
      header: 'Stok Kodu & Ürün Adı',
      accessor: (m) => `${m.productStockCode ?? ''} ${m.productName ?? ''}`,
      filterType: 'text',
      render: (m) => (
        <span>
          <strong>{m.productStockCode ?? '-'}</strong>
          <br />
          <span className="form-hint">{m.productName ?? '-'}</span>
        </span>
      ),
    },
    {
      key: 'sourceTarget',
      header: 'Kaynak / Hedef Depo-Cari',
      accessor: (m) => sourceTargetLabel(m, bucketOf(m)),
      filterType: 'text',
    },
    {
      key: 'quantity',
      header: 'Miktar & Birim',
      accessor: (m) => signedQuantity(m, bucketOf(m)),
      filterType: 'numberRange',
      render: (m) => {
        const qty = signedQuantity(m, bucketOf(m))
        return (
          <span className={qty < 0 ? 'cell-danger' : undefined}>
            {qty > 0 ? `+${qty}` : qty} <UnitText code={m.unit} />
          </span>
        )
      },
    },
    { key: 'unitCost', header: 'Birim Fiyat', accessor: (m) => m.unitCost ?? 0, filterType: 'numberRange', render: (m) => money(m.unitCost ?? 0) },
    {
      key: 'totalAmount',
      header: 'Toplam Tutar',
      accessor: (m) => Math.abs(signedQuantity(m, bucketOf(m))) * (m.unitCost ?? 0),
      filterType: 'numberRange',
      render: (m) => money(Math.abs(signedQuantity(m, bucketOf(m))) * (m.unitCost ?? 0)),
    },
    {
      // bkz. PROGRESS madde 139 - eski "Stok Hareket Logu" (audit-trail) ekranı silindi;
      // ürün bazında biriken "Bakiye" kolonu buraya taşındı.
      key: 'runningBalance',
      header: 'Bakiye',
      accessor: (m) => m.runningBalance ?? 0,
      filterType: 'numberRange',
      width: '110px',
      render: (m) => (
        <span className={(m.runningBalance ?? 0) < 0 ? 'cell-danger' : undefined} style={{ textAlign: 'right', display: 'block' }}>
          <strong>{(m.runningBalance ?? 0).toLocaleString('tr-TR', { maximumFractionDigits: 3 })}</strong>
        </span>
      ),
    },
    {
      key: 'relatedDocumentNumber',
      header: 'İlgili Belge No',
      accessor: (m) => m.relatedDocumentNumber ?? '-',
      filterType: 'text',
      width: '150px',
      // bkz. PROGRESS madde 119 bölüm 1 - belge numarası ortak MAVİ rozet (stok hareketinin
      // kaynak evrakı çok-tipli olduğundan tıklanabilir yönlendirme yok, yalnızca görsel).
      render: (m) =>
        m.relatedDocumentNumber ? (
          <span className="doc-number-badge" style={{ cursor: 'default' }}>
            {m.relatedDocumentNumber}
          </span>
        ) : (
          '-'
        ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Stok Hareketleri']}
        title="Stok Hareketleri"
        badge={{ icon: RefreshCw, text: `Toplam: ${movements.length} Hareket` }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      {!summaryCollapsed && (
      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue">
              <TrendingUp size={18} />
            </span>
            Toplam İşlem Hacmi
          </div>
          <div className="kpi-card-value">{money(kpi.totalVolume)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green">
              <ArrowDownLeft size={18} />
            </span>
            Depoya Giren Hareket Sayısı
          </div>
          <div className="kpi-card-value">{kpi.inboundCount}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-orange">
              <TrendingDown size={18} />
            </span>
            Depodan Çıkan Hareket Tutarı
          </div>
          <div className="kpi-card-value">{money(kpi.outboundAmount)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-red">
              <XCircle size={18} />
            </span>
            İptal/Red Sayısı
          </div>
          <div className="kpi-card-value">{kpi.cancelledCount}</div>
        </div>
      </div>
      )}

      <DataTable
        rows={movements}
        columns={columns}
        getRowId={(m) => m.id!}
        searchPlaceholder="Evrak No, Ürün Adı veya Cari Unvanı ile ara..."
        renderRowActions={(m) => (
          <button type="button" className="icon-btn" title="Bağlı Evraklar" onClick={() => setTraceRow(m)}>
            <Link2 size={15} />
          </button>
        )}
      />

      {traceRow && <LinkedDocumentsModal steps={buildTraceSteps(traceRow, bucketOf(traceRow))} onClose={() => setTraceRow(null)} />}
    </div>
  )
}
