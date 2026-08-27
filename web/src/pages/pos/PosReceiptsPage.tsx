import { AlertTriangle, Ban, CreditCard, Eye, FileText, Moon, ReceiptText, Wallet } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Customer, PosReceipt, Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { formatDateTR, formatMoney } from '../../utils/reportExport'
import { PosReceiptPrintModal } from './PosTerminalPage'

const RETAIL_CUSTOMER_TAX_NUMBER = '11111111111'

const money = (n?: number) => `${formatMoney(n ?? 0)} TRY`

function isToday(dateStr?: string): boolean {
  if (!dateStr) return false
  return dateStr.slice(0, 10) === new Date().toISOString().slice(0, 10)
}

const PAYMENT_LABEL: Record<string, string> = { NAKIT: 'Nakit', KREDI_KARTI: 'Kredi Kartı', PARCALI: 'Parçalı' }
const PAYMENT_COLOR: Record<string, string> = { NAKIT: 'status-badge-green', KREDI_KARTI: 'status-badge-blue', PARCALI: 'status-badge-amber' }

/**
 * bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt bölüm
 * 3 - "Sıcak Satış ve POS Kasa Fişleri" yönetim ekranı.
 *
 * <p>"Faturaya Dönüştür"/"Gün Sonu" akışlarının Fatura oluşturma kısmı BİLİNÇLİ olarak mevcut
 * `POST /api/sales/invoices` + `/approve`i (numaralandırma/KDV/muhasebe kaydı ZATEN doğrulanmış)
 * doğrudan çağırır - bkz. PosReceiptService'in sınıf yorumu, AYNI gerekçe (ikinci bir kopya iş
 * mantığı YAZILMADI).
 */
export function PosReceiptsPage() {
  const [receipts, setReceipts] = useState<PosReceipt[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [detailReceipt, setDetailReceipt] = useState<PosReceipt | null>(null)
  const [convertReceipt, setConvertReceipt] = useState<PosReceipt | null>(null)
  const [showZReport, setShowZReport] = useState(false)
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<PosReceipt[]>('/api/sales/pos-receipts').then((res) => setReceipts(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }, [])

  const kpi = useMemo(() => {
    const todaySold = receipts.filter((r) => r.status === 'SATILDI' && isToday(r.saleDatetime))
    const totalSales = todaySold.reduce((s, r) => s + (r.grandTotal ?? 0), 0)
    const cashTotal = todaySold.reduce((s, r) => s + (r.cashAmount ?? 0), 0)
    const cardTotal = todaySold.reduce((s, r) => s + (r.cardAmount ?? 0), 0)
    const pendingCount = receipts.filter((r) => r.status === 'SATILDI' && r.invoiceStatus === 'FATURALANMADI').length
    return { totalSales, cashTotal, cardTotal, pendingCount }
  }, [receipts])

  const cancelReceipt = async (r: PosReceipt) => {
    if (!window.confirm(`${r.receiptNumber} numaralı fiş iptal edilsin mi? Stok geri eklenecek ve tahsilat ters kayıtla düşülecektir.`)) return
    try {
      await apiClient.post(`/api/sales/pos-receipts/${r.id}/cancel`)
      if (r.cashPaymentId) await apiClient.post(`/api/finance/payments/${r.cashPaymentId}/cancel`)
      if (r.cardPaymentId) await apiClient.post(`/api/finance/payments/${r.cardPaymentId}/cancel`)
      showNotification({ type: 'success', title: 'Fiş İptal Edildi', message: `${r.receiptNumber} numaralı fiş iptal edildi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fiş İptal Edilemedi', message: err.response?.data?.message ?? 'Fiş iptal edilemedi' })
    }
  }

  const columns: ColumnDef<PosReceipt>[] = [
    { key: 'receiptNumber', header: 'Fiş No', accessor: (r) => r.receiptNumber ?? '-', filterType: 'text', width: '140px' },
    {
      key: 'saleDatetime',
      header: 'Tarih / Saat',
      accessor: (r) => r.saleDatetime ?? '',
      filterType: 'dateRange',
      render: (r) => formatDateTR(r.saleDatetime),
    },
    { key: 'customerName', header: 'Cari Unvanı', accessor: (r) => r.customerName ?? '-', filterType: 'text' },
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'enum', enumOptions: warehouses.map((w) => w.warehouseName), width: '130px' },
    {
      key: 'paymentType',
      header: 'Ödeme Yöntemi',
      accessor: (r) => PAYMENT_LABEL[r.paymentType] ?? r.paymentType,
      filterType: 'enum',
      enumOptions: ['Nakit', 'Kredi Kartı', 'Parçalı'],
      width: '120px',
      render: (r) => <span className={`status-badge ${PAYMENT_COLOR[r.paymentType] ?? 'status-badge-gray'}`}>{PAYMENT_LABEL[r.paymentType] ?? r.paymentType}</span>,
    },
    { key: 'netTotal', header: 'Net Tutar', accessor: (r) => r.netTotal ?? 0, filterType: 'numberRange', render: (r) => money(r.netTotal) },
    { key: 'vatTotal', header: 'KDV', accessor: (r) => r.vatTotal ?? 0, filterType: 'numberRange', render: (r) => money(r.vatTotal) },
    { key: 'grandTotal', header: 'Genel Toplam', accessor: (r) => r.grandTotal ?? 0, filterType: 'numberRange', render: (r) => money(r.grandTotal) },
    {
      key: 'invoiceStatus',
      header: 'Fatura Durumu',
      accessor: (r) => (r.status === 'IPTAL' ? 'İptal' : r.invoiceStatus === 'FATURALANDI' ? 'Faturalandı' : 'Faturalanmadı'),
      filterType: 'enum',
      enumOptions: ['Faturalandı', 'Faturalanmadı', 'İptal'],
      width: '120px',
      render: (r) =>
        r.status === 'IPTAL' ? (
          <span className="status-badge status-badge-red">İptal</span>
        ) : (
          <span className={`status-badge ${r.invoiceStatus === 'FATURALANDI' ? 'status-badge-green' : 'status-badge-amber'}`}>
            {r.invoiceStatus === 'FATURALANDI' ? 'Faturalandı' : 'Faturalanmadı'}
          </span>
        ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satış Yönetimi', 'İşlemler', 'Sıcak Satış ve POS Kasa Fişleri']}
        title="Sıcak Satış ve POS Kasa Fişleri"
        badge={{ icon: ReceiptText, text: `Toplam: ${receipts.length} Fiş` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setShowZReport(true)}>
            <Moon size={14} /> Gün Sonu Yap ve Faturalandır
          </button>
        }
      />

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue">
              <ReceiptText size={18} />
            </span>
            Bugünkü Toplam POS Satışı
          </div>
          <div className="kpi-card-value">{money(kpi.totalSales)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green">
              <Wallet size={18} />
            </span>
            Nakit Toplamı
          </div>
          <div className="kpi-card-value">{money(kpi.cashTotal)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-purple">
              <CreditCard size={18} />
            </span>
            Kredi Kartı Toplamı
          </div>
          <div className="kpi-card-value">{money(kpi.cardTotal)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-orange">
              <AlertTriangle size={18} />
            </span>
            Faturalanmamış Bekleyen Fiş
          </div>
          <div className="kpi-card-value">{kpi.pendingCount}</div>
        </div>
      </div>

      <DataTable
        rows={receipts}
        columns={columns}
        getRowId={(r) => r.id!}
        searchPlaceholder="Fiş No veya Cari Unvanı ile ara..."
        renderRowActions={(r) => (
          <>
            <button type="button" className="icon-btn" title="Fiş Detayı" onClick={() => setDetailReceipt(r)}>
              <Eye size={15} />
            </button>
            {r.status === 'SATILDI' && r.invoiceStatus === 'FATURALANMADI' && (
              <>
                <button type="button" className="icon-btn icon-btn-edit" title="Faturaya Dönüştür" onClick={() => setConvertReceipt(r)}>
                  <FileText size={15} />
                </button>
                <button type="button" className="icon-btn icon-btn-danger" title="Fiş İptal" onClick={() => cancelReceipt(r)}>
                  <Ban size={15} />
                </button>
              </>
            )}
          </>
        )}
      />

      {detailReceipt && <PosReceiptPrintModal receipt={detailReceipt} onClose={() => setDetailReceipt(null)} />}
      {convertReceipt && (
        <ConvertToInvoiceModal
          receipt={convertReceipt}
          customers={customers}
          onClose={() => setConvertReceipt(null)}
          onDone={() => {
            setConvertReceipt(null)
            load()
          }}
        />
      )}
      {showZReport && (
        <ZReportModal
          warehouses={warehouses}
          customers={customers}
          onClose={() => setShowZReport(false)}
          onDone={() => {
            setShowZReport(false)
            load()
          }}
        />
      )}
    </div>
  )
}

/** bkz. GÖREV bölüm 3.B "Faturaya Dönüştür" - Müşteri Unvanı/TCKN-VKN/Adres modalı. */
function ConvertToInvoiceModal({
  receipt,
  customers,
  onClose,
  onDone,
}: {
  receipt: PosReceipt
  customers: Customer[]
  onClose: () => void
  onDone: () => void
}) {
  const [companyName, setCompanyName] = useState(receipt.customerName ?? '')
  const [taxNumber, setTaxNumber] = useState('')
  const [taxOffice, setTaxOffice] = useState('')
  const [address, setAddress] = useState('')
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()

  const submit = async () => {
    if (!companyName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Müşteri Unvanı zorunludur' })
      return
    }
    setSaving(true)
    try {
      // bkz. GÖREV bölüm 3.B - Invoice her zaman gerçek bir Customer FK'sine ihtiyaç duyar
      // (customerTaxNumber/customerTaxOffice sunucu tarafında Customer'dan TÜRETİLİR, bkz.
      // InvoiceDto - bu yüzden "find or create" gerekir).
      let customerId = customers.find((c) => taxNumber && c.taxNumber === taxNumber)?.id
      if (!customerId) {
        const created = await apiClient.post<Customer>('/api/sales/customers', {
          companyName: companyName.trim(),
          taxNumber: taxNumber.trim() || undefined,
          // bkz. PosTerminalPage.tsx'in AYNI notu - "Risk Limiti" bu şirkette zorunlu.
          riskLimit: 0,
        })
        customerId = created.data.id
      }
      const invoiceRes = await apiClient.post('/api/sales/invoices', {
        customerId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        paymentType: 'CASH',
        source: 'POS',
        // bkz. "Fatura Senaryosu"/"Fatura Tipi" alanları bu şirkette zorunlu (deney ile
        // bulundu, aynı PosTerminalPage.tsx'in riskLimit notu) - GÖREV'in kendi "e-Arşiv
        // Satış Faturası" ifadesiyle BİREBİR eşleşen master-data kodları kullanıldı.
        invoiceProfile: 'EARSIV',
        invoiceType: 'SATIS',
        notes: address.trim() || undefined,
        items: receipt.items.map((it) => ({
          productId: it.productId,
          quantity: it.quantity,
          unitPrice: (it.netAmount ?? 0) / it.quantity,
          vatRate: it.vatRate,
        })),
      })
      await apiClient.post(`/api/sales/invoices/${invoiceRes.data.id}/approve`)
      await apiClient.post(`/api/sales/pos-receipts/${receipt.id}/link-invoice`, { invoiceId: invoiceRes.data.id })
      showNotification({ type: 'success', title: 'Fatura Oluşturuldu', message: `${receipt.receiptNumber} numaralı fiş faturalandırıldı.` })
      onDone()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fatura Oluşturulamadı', message: err.response?.data?.message ?? 'Fatura oluşturulamadı' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title={`Faturaya Dönüştür - ${receipt.receiptNumber}`} onClose={onClose}>
      <div className="card-field-grid">
        <label>
          Müşteri Unvanı *
          <input value={companyName} onChange={(e) => setCompanyName(e.target.value)} required />
        </label>
        <label>
          TCKN / VKN
          <input value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} />
        </label>
        <label>
          Vergi Dairesi
          <input value={taxOffice} onChange={(e) => setTaxOffice(e.target.value)} />
        </label>
        <label>
          Adres
          <textarea value={address} onChange={(e) => setAddress(e.target.value)} rows={2} />
        </label>
      </div>
      <p className="form-hint">Tutar: {money(receipt.grandTotal)}</p>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" disabled={saving} onClick={submit}>
          {saving ? 'Oluşturuluyor...' : 'e-Arşiv Faturası Oluştur'}
        </button>
      </div>
    </Modal>
  )
}

/** bkz. GÖREV bölüm 3.C "Gün Sonu (Z-Raporu) İş Akışı". */
function ZReportModal({
  warehouses,
  customers,
  onClose,
  onDone,
}: {
  warehouses: Warehouse[]
  customers: Customer[]
  onClose: () => void
  onDone: () => void
}) {
  const [date, setDate] = useState(() => new Date().toISOString().slice(0, 10))
  const [warehouseId, setWarehouseId] = useState<number | ''>(warehouses[0]?.id ?? '')
  const [pending, setPending] = useState<PosReceipt[] | null>(null)
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()
  const [result, setResult] = useState<{ count: number; total: number; cash: number; card: number; vat: number; invoiceNumber?: string } | null>(null)

  useEffect(() => {
    setPending(null)
    setResult(null)
    if (!warehouseId) return
    apiClient.get<PosReceipt[]>('/api/sales/pos-receipts/pending', { params: { warehouseId, date } }).then((res) => setPending(res.data))
  }, [warehouseId, date])

  const summary = useMemo(() => {
    const list = pending ?? []
    return {
      count: list.length,
      total: list.reduce((s, r) => s + (r.grandTotal ?? 0), 0),
      cash: list.reduce((s, r) => s + (r.cashAmount ?? 0), 0),
      card: list.reduce((s, r) => s + (r.cardAmount ?? 0), 0),
      vat: list.reduce((s, r) => s + (r.vatTotal ?? 0), 0),
    }
  }, [pending])

  const runZReport = async () => {
    if (!pending || pending.length === 0) return
    setSaving(true)
    try {
      // bkz. GÖREV bölüm 3.C.2/3 - "sistem durum Faturalanmadı olan tüm perakende fişleri TEK bir
      // sepette birleştirir" + "Nihai Tüketici adına TEK BİR Toplu e-Arşiv Satış Faturası keser".
      const retailCustomer = customers.find((c) => c.taxNumber === RETAIL_CUSTOMER_TAX_NUMBER)
      if (!retailCustomer?.id) {
        throw new Error('Nihai Tüketici (Perakende Müşteri) bulunamadı. Lütfen önce POS Terminali sayfasını bir kez açın.')
      }
      const byProduct = new Map<string, { productId: number; quantity: number; unitPrice: number; vatRate: number }>()
      for (const r of pending) {
        for (const it of r.items) {
          const effectiveUnitPrice = (it.netAmount ?? 0) / it.quantity
          const key = `${it.productId}-${effectiveUnitPrice.toFixed(2)}-${it.vatRate}`
          const existing = byProduct.get(key)
          if (existing) existing.quantity += it.quantity
          else byProduct.set(key, { productId: it.productId, quantity: it.quantity, unitPrice: effectiveUnitPrice, vatRate: it.vatRate })
        }
      }
      const invoiceRes = await apiClient.post('/api/sales/invoices', {
        customerId: retailCustomer.id,
        invoiceDate: date,
        paymentType: 'CASH',
        source: 'POS',
        invoiceProfile: 'EARSIV',
        invoiceType: 'SATIS',
        notes: `Gün Sonu (Z-Raporu) - ${date} - ${pending.length} fiş`,
        items: [...byProduct.values()],
      })
      await apiClient.post(`/api/sales/invoices/${invoiceRes.data.id}/approve`)
      await apiClient.post('/api/sales/pos-receipts/batch-link-invoice', {
        receiptIds: pending.map((r) => r.id),
        invoiceId: invoiceRes.data.id,
      })
      setResult({ ...summary, invoiceNumber: invoiceRes.data.invoiceNumber })
      showNotification({ type: 'success', title: 'Gün Sonu Tamamlandı', message: `${pending.length} fiş faturalandırıldı (${invoiceRes.data.invoiceNumber}).` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Gün Sonu İşlemi Tamamlanamadı', message: err.response?.data?.message ?? err.message ?? 'Gün sonu işlemi tamamlanamadı' })
    } finally {
      setSaving(false)
    }
  }

  if (result) {
    return (
      <Modal title="Z-Raporu Özeti" onClose={onDone}>
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Fiş</div>
            <div className="kpi-card-value">{result.count}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Nakit</div>
            <div className="kpi-card-value">{money(result.cash)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Kredi Kartı</div>
            <div className="kpi-card-value">{money(result.card)}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">KDV</div>
            <div className="kpi-card-value">{money(result.vat)}</div>
          </div>
        </div>
        <p className="saved-hint" style={{ marginTop: 'var(--space-3)' }}>
          Toplu e-Arşiv Faturası oluşturuldu: <strong>{result.invoiceNumber}</strong> - Genel Toplam: {money(result.total)}
        </p>
        <div className="card-actions">
          <button type="button" className="btn btn-primary" onClick={onDone}>
            Kapat
          </button>
        </div>
      </Modal>
    )
  }

  return (
    <Modal title="Gün Sonu Yap ve Faturalandır" onClose={onClose}>
      <div className="card-field-grid">
        <label>
          Tarih
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label>
          Depo
          <select value={warehouseId} onChange={(e) => setWarehouseId(Number(e.target.value))}>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>
                {w.warehouseName}
              </option>
            ))}
          </select>
        </label>
      </div>
      {pending == null ? (
        <p className="form-hint">Yükleniyor...</p>
      ) : pending.length === 0 ? (
        <p className="form-hint">Bu tarih/depo için faturalanmamış fiş bulunamadı.</p>
      ) : (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Fiş Sayısı</div>
            <div className="kpi-card-value">{summary.count}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Tutar</div>
            <div className="kpi-card-value">{money(summary.total)}</div>
          </div>
        </div>
      )}
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" disabled={saving || !pending || pending.length === 0} onClick={runZReport}>
          {saving ? 'İşleniyor...' : 'Onayla ve Faturalandır'}
        </button>
      </div>
    </Modal>
  )
}
