import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { ConsignmentBalanceLine, Customer, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { FileText, Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { formatMoney } from '../../utils/reportExport'
import { UnitText } from '../../hooks/useUnitLabel'

interface ConsignmentRow {
  productId: number
  productName?: string
  stockCode?: string
  unit?: string
  direction: 'OUT' | 'IN'
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  partyName?: string
  qtyOnHand: number
  memoValue?: number
}

/**
 * bkz. PROGRESS madde 173 - canlı bulgu (bug-hunting fork'u): konsinye ile müşteriye sevk edilen
 * mal ({@code StockVoucherService} CONSIGNMENT/OUT ile fiilen sevk anında depodan çıkar) daha
 * sonra faturalandırılmak istendiğinde eskiden TEK yol normal bir Satış Faturası kesmekti - bu
 * hem gerçek stoğu İKİNCİ KEZ düşürüyordu hem de konsinye bakiyesini hiç kapatmıyordu. Bu ekran,
 * müşteride bekleyen (faturalanmamış) konsinye kalemlerinden seçip, `isConsignmentSettlement`
 * işaretli önceden-doldurulmuş bir Fatura taslağına yönlendirir - DeliveryNoteListPage.tsx'in
 * "📄 Faturalaştır" prefill deseniyle AYNI mantık. Faturanın kendisi onaya kadar normal Satış
 * Faturası formundan (gözden geçirme/kalem ekleme YOK - kilitli değil ama backend onayda kalem
 * başına konsinye bakiyesini yeniden doğrular) geçer.
 *
 * <p>bkz. PROGRESS madde 194 - canlı bulgu (bug-hunting fork'u, 23. tur): tedarikçi konsinyesi
 * (CONSIGNMENT/IN ile fiilen depoya ALINMIŞ mal) tarafında bu akışın simetriği hiç yoktu - kullanıcı
 * "iki benzer ekran istemiyorum" ilkesine (madde 184'ten beri) uygun olarak, AYRI bir ekran yerine
 * bu component artık `direction` prop'uyla İKİ yönü de kapsar: OUT (Konsinye Sat, müşteri/Satış
 * Faturası) ve IN (Konsinye Al, tedarikçi/Satın Alma Faturası) - tablo başlıkları/API çağrıları/
 * yönlendirme hedefi yöne göre değişir, geri kalan mantık (bekleyen kalemleri listele, seç, taslak
 * oluştur) BİREBİR aynıdır.
 */
export function ConsignmentSettlementPage({ direction }: { direction: 'OUT' | 'IN' }) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const isOut = direction === 'OUT'
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [partyId, setPartyId] = useState<number | ''>('')
  const [lines, setLines] = useState<ConsignmentBalanceLine[]>([])
  const [loading, setLoading] = useState(false)
  const [open, setOpen] = useState(false)
  const [rows, setRows] = useState<ConsignmentRow[]>([])
  const [selected, setSelected] = useState<Record<number, { checked: boolean; qty: number; unitPrice: number; vatRate: number }>>({})

  useEffect(() => {
    if (isOut) {
      apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data))
    } else {
      apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data))
    }
  }, [isOut])

  useEffect(() => {
    apiClient.get<ConsignmentRow[]>('/api/inventory/consignment-balances/all').then((r) => setRows(r.data.filter((x) => x.direction === direction)))
  }, [direction])

  useEffect(() => {
    if (!partyId) {
      setLines([])
      setSelected({})
      return
    }
    setLoading(true)
    apiClient
      .get<ConsignmentBalanceLine[]>('/api/inventory/consignment-balances', {
        params: { partyId, partyType: isOut ? 'CUSTOMER' : 'SUPPLIER', direction },
      })
      .then((r) => {
        setLines(r.data)
        const next: typeof selected = {}
        r.data.forEach((l) => {
          next[l.productId] = {
            checked: false,
            qty: l.qtyOnHand,
            unitPrice: (isOut ? l.salesPrice : l.purchasePrice) ?? 0,
            vatRate: (isOut ? l.salesVatRate : l.purchaseVatRate) ?? 20,
          }
        })
        setSelected(next)
      })
      .finally(() => setLoading(false))
  }, [partyId, isOut, direction])

  const updateLine = (productId: number, patch: Partial<{ checked: boolean; qty: number; unitPrice: number; vatRate: number }>) => {
    setSelected((prev) => ({ ...prev, [productId]: { ...prev[productId], ...patch } }))
  }

  const checkedLines = lines.filter((l) => selected[l.productId]?.checked && selected[l.productId]?.qty > 0)
  const total = checkedLines.reduce((sum, l) => {
    const s = selected[l.productId]
    const net = s.qty * s.unitPrice
    return sum + net + (net * s.vatRate) / 100
  }, 0)

  const createDraft = () => {
    if (!partyId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: `Önce ${isOut ? 'müşteri' : 'tedarikçi'} seçin.` })
      return
    }
    if (checkedLines.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'En az bir konsinye kalemi seçilmeli.' })
      return
    }
    const overLimit = checkedLines.find((l) => selected[l.productId].qty > l.qtyOnHand)
    if (overLimit) {
      showNotification({
        type: 'error',
        title: 'Doğrulama Hatası',
        message: `${overLimit.productName ?? overLimit.productId}: kapatılan miktar mevcut konsinye bakiyesini (${overLimit.qtyOnHand}) aşamaz.`,
      })
      return
    }

    const items = checkedLines.map((l) => {
      const s = selected[l.productId]
      return {
        productId: l.productId,
        quantity: s.qty,
        unitPrice: s.unitPrice,
        vatRate: s.vatRate,
        isConsignmentSettlement: true,
      }
    })

    if (isOut) {
      const prefillInvoice: Partial<Invoice> = {
        customerId: partyId,
        invoiceDate: todayLocalDate(),
        paymentType: 'CREDIT',
        source: 'STANDARD' as never,
        items,
      }
      navigate('/sales/invoices/form', { state: { prefillInvoice } })
    } else {
      const prefillInvoice: Partial<PurchaseInvoice> = {
        supplierId: partyId,
        invoiceDate: todayLocalDate(),
        items,
      }
      navigate('/purchases/invoices/form', { state: { prefillInvoice } })
    }
  }


  const partyOptions = isOut ? customers : suppliers
  const partyLabel = isOut ? 'Müşteri' : 'Tedarikçi'
  const pendingLabel = isOut ? 'Müşteride Bekleyen' : 'Bizde Bekleyen'
  const actionLabel = isOut ? 'Konsinye Sat' : 'Konsinye Al'

  const openWizard = (id: number | '' = '') => {
    setPartyId(id)
    setOpen(true)
  }

  const columns: ColumnDef<ConsignmentRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode ?? '', filterType: 'text', width: '140px', render: (r) => (r.stockCode ? <span className="doc-number-badge">{r.stockCode}</span> : '-') },
    { key: 'productName', header: 'Ürün Adı', accessor: (r) => r.productName ?? `#${r.productId}`, filterType: 'text' },
    { key: 'partyName', header: partyLabel, accessor: (r) => r.partyName ?? `#${r.partyId}`, filterType: 'text' },
    {
      key: 'qtyOnHand',
      header: pendingLabel,
      accessor: (r) => r.qtyOnHand,
      filterType: 'numberRange',
      render: (r) => (
        <strong>
          {r.qtyOnHand.toLocaleString('tr-TR', { maximumFractionDigits: 3 })} <UnitText code={r.unit} />
        </strong>
      ),
    },
    { key: 'memoValue', header: 'Nazım Değer', accessor: (r) => r.memoValue ?? 0, filterType: 'numberRange', render: (r) => formatMoney(r.memoValue ?? 0) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', actionLabel]}
        title={actionLabel}
        badge={{ icon: Repeat, text: `${rows.length} açık bakiye` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => openWizard()}>
              + {actionLabel}
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.partyType}-${r.partyId}-${r.productId}`}
        searchPlaceholder="Stok kodu, ürün veya cari ara..."
        storageKey={`table_consignment_settlement_${direction}_v1`}
        emptyMessage={`Açık (faturalanmamış) ${isOut ? 'konsinye satış' : 'konsinye alış'} bakiyesi yok.`}
        renderRowActions={(r) => (
          <button type="button" title="Faturaya Çevir" onClick={() => openWizard(r.partyId)}>
            <FileText size={16} />
          </button>
        )}
      />

      {open && (
        <Modal title={`${actionLabel} - Faturaya Çevir`} onClose={() => setOpen(false)} wide>
          <div className="form-grid-3">
            <div>
              <label>{partyLabel}</label>
              <SearchableSelect
                options={partyOptions}
                getId={(p) => p.id!}
                getLabel={(p) => `${(isOut ? (p as Customer).customerCode : (p as Supplier).supplierCode) ?? ''} — ${p.companyName}`}
                value={partyId}
                onChange={(id) => setPartyId(id)}
                placeholder={`${partyLabel} ara...`}
              />
            </div>
          </div>

          {loading && <p className="form-hint">Yükleniyor...</p>}

          {!loading && partyId !== '' && lines.length === 0 && (
            <p className="form-hint">Bu {isOut ? 'müşteride' : 'tedarikçide'} bekleyen (faturalanmamış) konsinye kalemi yok.</p>
          )}

          {lines.length > 0 && (
            <>
              <p className="form-hint">
                {lines.length} kalem bekliyor - {checkedLines.length} kalem seçili
                {checkedLines.length > 0 && ` (${formatMoney(total)})`}
              </p>
              <table className="items-table">
                <thead>
                  <tr>
                    <th />
                    <th>Ürün</th>
                    <th style={{ textAlign: 'right' }}>{pendingLabel}</th>
                    <th style={{ textAlign: 'right' }}>Kapatılacak Miktar</th>
                    <th style={{ textAlign: 'right' }}>Birim Fiyat</th>
                    <th style={{ textAlign: 'right' }}>KDV %</th>
                  </tr>
                </thead>
                <tbody>
                  {lines.map((l) => {
                    const s = selected[l.productId]
                    if (!s) return null
                    return (
                      <tr key={l.productId}>
                        <td>
                          <input type="checkbox" checked={s.checked} onChange={(e) => updateLine(l.productId, { checked: e.target.checked })} />
                        </td>
                        <td>
                          {l.stockCode ? `${l.stockCode} — ` : ''}
                          {l.productName ?? `#${l.productId}`}
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          {l.qtyOnHand} <UnitText code={l.unit} />
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <input type="number" min={0} max={l.qtyOnHand} step="0.001" disabled={!s.checked} value={s.qty} onChange={(e) => updateLine(l.productId, { qty: Number(e.target.value) })} style={{ width: '7rem', textAlign: 'right' }} />
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <input type="number" min={0} step="0.01" disabled={!s.checked} value={s.unitPrice} onChange={(e) => updateLine(l.productId, { unitPrice: Number(e.target.value) })} style={{ width: '7rem', textAlign: 'right' }} />
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <input type="number" min={0} max={100} step="1" disabled={!s.checked} value={s.vatRate} onChange={(e) => updateLine(l.productId, { vatRate: Number(e.target.value) })} style={{ width: '5rem', textAlign: 'right' }} />
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </>
          )}

          <div className="card-actions" style={{ justifyContent: 'space-between' }}>
            <strong>Toplam (KDV Dahil): {formatMoney(total)}</strong>
            <span style={{ display: 'flex', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
              <button type="button" className="btn btn-primary" onClick={createDraft}>Fatura Taslağı Oluştur</button>
            </span>
          </div>
        </Modal>
      )}
    </div>
  )
}
