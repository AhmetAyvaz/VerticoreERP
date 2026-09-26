import { confirmDialog } from '../../components/ConfirmDialog'
import { Ban, ChevronDown, CheckCircle2, FileScan, FileSpreadsheet, Pencil, Printer, ReceiptText, Search, Send } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { ProfessionalReceipt } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { EDocumentViewerModal } from '../../components/EDocumentViewerModal'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { IfPageAction } from '../../components/PermissionGuard'

const STATUS_LABEL: Record<string, string> = { DRAFT: 'TASLAK', POSTED: 'ONAYLANDI', CANCELLED: 'İPTAL EDİLDİ' }

/** bkz. "Tüm e-Dönüşüm Modülleri" 2.A - status (iş/muhasebe) + edocumentStatus (e-belge) → 7 statü. */
function lifecycle(r: ProfessionalReceipt): { label: string; cls: string } {
  const st = r.status ?? 'DRAFT'
  const ed = r.edocumentStatus ?? 'NONE'
  if (st === 'CANCELLED' || ed === 'CANCELLED') return { label: 'İPTAL EDİLDİ', cls: 'status-badge-gray' }
  if (ed === 'REJECTED') return { label: 'REDDEDİLDİ / HATA', cls: 'status-rejected' }
  if (ed === 'CONFIRMED') return { label: 'KESİNLEŞTİ', cls: 'status-approved' }
  if (ed === 'PENDING') return { label: 'CEVAP BEKLENİYOR', cls: 'status-badge-blue' }
  if (st === 'POSTED') return { label: 'ONAYLANDI', cls: 'status-approved' }
  return { label: 'TASLAK', cls: 'status-badge-amber' }
}

const TYPE_LABEL: Record<string, string> = { SMM: 'e-SMM', MUSTAHSIL: 'e-Müstahsil' }
// bkz. PROGRESS madde 144/3 - Yevmiye Fiş Listesi'ndeki FİŞ TİPİ kolonu gibi renkli oval etiket.
const TYPE_BADGE: Record<string, string> = { SMM: 'status-badge-green', MUSTAHSIL: 'status-badge-purple' }

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-Serbest Meslek Makbuzu + e-Müstahsil Makbuzu.
 * bkz. PROGRESS madde 140 - oluşturma tam-sayfa (`ProfessionalReceiptFormPage.tsx`); bu sayfa
 * yalnızca liste + durum bazlı aksiyonlar.
 * bkz. PROGRESS madde 144/3 - tablo Yevmiye Fiş Listesi standardına taşındı: DataTable + filtre
 * çubuğu (arama + Makbuz Türü + Durum + Diğer Filtreler), "İşlemler ▾" (Excel/PDF), Belge No
 * en başta tıklanabilir rounded-badge, Makbuz Türü renkli tip-rozeti, ikon aksiyon grupları.
 */
export function ProfessionalReceiptsPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ProfessionalReceipt[]>([])
  const [busyId, setBusyId] = useState<number | null>(null)
  const [eBelge, setEBelge] = useState<ProfessionalReceipt | null>(null)
  const [actionsOpen, setActionsOpen] = useState(false)
  const actionsRef = useRef<HTMLButtonElement>(null)

  const load = () => apiClient.get<ProfessionalReceipt[]>('/api/accounting/professional-receipts').then((r) => setRows(r.data))
  useEffect(() => {
    load()
  }, [])

  const approve = async (id: number) => {
    setBusyId(id)
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/approve`)
      showNotification({ type: 'success', title: 'Onaylandı', message: 'Makbuz onaylandı: yevmiye + stopaj işlendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Onaylanamadı', message: e.response?.data?.message ?? 'Makbuz onaylanamadı' })
    } finally {
      setBusyId(null)
    }
  }

  const gibAction = async (id: number, action: 'send-to-gib' | 'sorgula', okMsg: string) => {
    setBusyId(id)
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/${action}`)
      showNotification({ type: 'success', title: 'Tamam', message: okMsg })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: e.response?.data?.message ?? 'Hata' })
    } finally {
      setBusyId(null)
    }
  }

  const cancel = async (id: number) => {
    if (!await confirmDialog('Bu makbuz ters kayıtla iptal edilsin mi?')) return
    setBusyId(id)
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/cancel`)
      showNotification({ type: 'success', title: 'İptal Edildi', message: 'Ters yevmiye oluşturuldu.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İptal Edilemedi', message: e.response?.data?.message ?? 'İptal edilemedi' })
    } finally {
      setBusyId(null)
    }
  }

  const exportCsv = () =>
    exportRowsAsCsv(
      `smm_mustahsil_makbuzlari_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Belge No', 'Makbuz Türü', 'Tarih', 'Taraf', 'Brüt Tutar', 'Stopaj', 'KDV', 'Net Ödenen', 'Durum'],
      rows.map((r) => [
        r.receiptNumber ?? '',
        TYPE_LABEL[r.receiptType] ?? r.receiptType,
        r.receiptDate,
        r.partyName,
        r.grossAmount,
        r.withholdingAmount ?? 0,
        r.vatAmount ?? 0,
        r.netPayable ?? 0,
        STATUS_LABEL[r.status ?? 'DRAFT'],
      ]),
    )

  const money = (n?: number) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(n ?? 0)}</span>

  const columns: ColumnDef<ProfessionalReceipt>[] = [
    {
      key: 'receiptNumber',
      header: 'Belge No',
      accessor: (r) => r.receiptNumber ?? '',
      filterType: 'text',
      width: '190px',
      render: (r) => (
        <button type="button" className="doc-number-badge" onClick={() => navigate(`/accounting/operations/professional-receipts/edit/${r.id}`)}>
          {r.receiptNumber ?? '-'}
        </button>
      ),
    },
    {
      key: 'receiptType',
      header: 'Makbuz Türü',
      accessor: (r) => TYPE_LABEL[r.receiptType] ?? r.receiptType,
      filterType: 'enum',
      enumOptions: Object.values(TYPE_LABEL),
      width: '140px',
      render: (r) => <span className={`status-badge ${TYPE_BADGE[r.receiptType] ?? 'status-badge-gray'}`}>{TYPE_LABEL[r.receiptType] ?? r.receiptType}</span>,
    },
    { key: 'receiptDate', header: 'Tarih', accessor: (r) => r.receiptDate, width: '120px' },
    { key: 'partyName', header: 'Taraf', accessor: (r) => r.partyName, filterType: 'text' },
    { key: 'grossAmount', header: 'Brüt Tutar', accessor: (r) => r.grossAmount, filterType: 'numberRange', width: '130px', render: (r) => money(r.grossAmount) },
    {
      key: 'withholdingAmount',
      header: 'Stopaj',
      accessor: (r) => r.withholdingAmount ?? 0,
      width: '140px',
      render: (r) => (
        <span style={{ display: 'block', textAlign: 'right' }}>
          {formatMoney(r.withholdingAmount ?? 0)} <span style={{ color: 'var(--color-text-muted)' }}>(%{r.withholdingRate ?? 0})</span>
        </span>
      ),
    },
    { key: 'vatAmount', header: 'KDV', accessor: (r) => r.vatAmount ?? 0, width: '120px', render: (r) => money(r.vatAmount) },
    { key: 'netPayable', header: 'Net Ödenen', accessor: (r) => r.netPayable ?? 0, width: '130px', render: (r) => money(r.netPayable) },
    // bkz. PROGRESS madde 153 - kullanıcı isteği: GİB Belge No + ETTN (Uyumsoft e-SMM/e-Müstahsil
    // entegrasyonu tamamlanınca otomatik dolar; şimdilik çoğu satırda "-").
    { key: 'gibDocumentNumber', header: 'GİB Belge No', accessor: (r) => r.gibDocumentNumber ?? '-', filterType: 'text' },
    {
      key: 'ettn',
      header: 'ETTN',
      accessor: (r) => r.ettn ?? '-',
      filterType: 'text',
      render: (r) => <span style={{ fontFamily: 'monospace', fontSize: '0.8em' }}>{r.ettn ?? '-'}</span>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => lifecycle(r).label,
      filterType: 'enum',
      enumOptions: ['TASLAK', 'ONAYLANDI', 'CEVAP BEKLENİYOR', 'KESİNLEŞTİ', 'REDDEDİLDİ / HATA', 'İPTAL EDİLDİ'],
      width: '150px',
      render: (r) => {
        const lc = lifecycle(r)
        return <span className={`status-badge ${lc.cls}`}>{lc.label}</span>
      },
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'e-SMM / e-Müstahsil Makbuzu']}
        title="e-SMM / e-Müstahsil Makbuzu"
        badge={{ icon: ReceiptText, text: 'GVK 94 Stopajı' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem' }}>
            <button ref={actionsRef} type="button" className="btn btn-secondary" onClick={() => setActionsOpen((v) => !v)}>
              İşlemler <ChevronDown size={14} />
            </button>
            <PortalMenu open={actionsOpen} anchorRef={actionsRef} onClose={() => setActionsOpen(false)} align="right" minWidth={200}>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); exportCsv() }}>
                <FileSpreadsheet size={14} /> Excel Export
              </button>
              <button type="button" className="dropdown-item" onClick={() => { setActionsOpen(false); window.print() }}>
                <Printer size={14} /> PDF Çıktısı Al
              </button>
            </PortalMenu>
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/accounting/operations/professional-receipts/new')}>
                + Yeni Makbuz
              </button>
            </IfPageAction>
          </div>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        searchPlaceholder="Belge no / taraf ara..."
        storageKey="table_professional_receipts_v1"
        emptyMessage="Henüz makbuz yok."
        actionsWidth="120px"
        renderRowActions={(r) => {
          const ed = r.edocumentStatus ?? 'NONE'
          return (
            <div style={{ display: 'flex', gap: '0.15rem', alignItems: 'center', justifyContent: 'flex-end' }}>
              {r.status === 'DRAFT' && (
                <>
                  <button type="button" className="icon-btn icon-btn-edit" title="Düzenle" onClick={() => navigate(`/accounting/operations/professional-receipts/edit/${r.id}`)}>
                    <Pencil size={15} />
                  </button>
                  <button type="button" className="icon-btn icon-btn-success" title="Onayla" disabled={busyId === r.id} onClick={() => approve(r.id!)}>
                    <CheckCircle2 size={15} />
                  </button>
                </>
              )}
              {r.status === 'POSTED' && (ed === 'NONE' || ed === 'REJECTED') && (
                <button type="button" className="icon-btn" title={ed === 'REJECTED' ? "Tekrar GİB'e Gönder" : "GİB'e Gönder"} disabled={busyId === r.id}
                  onClick={() => gibAction(r.id!, 'send-to-gib', "Makbuz GİB'e gönderildi, yanıt bekleniyor.")}>
                  <Send size={15} />
                </button>
              )}
              {ed === 'PENDING' && (
                <button type="button" className="icon-btn" title="Durum Sorgula" disabled={busyId === r.id}
                  onClick={() => gibAction(r.id!, 'sorgula', 'Makbuz durumu güncellendi.')}>
                  <Search size={15} />
                </button>
              )}
              {ed === 'CONFIRMED' && (
                <button type="button" className="icon-btn" title="e-Belge Gör" onClick={() => setEBelge(r)}>
                  <FileScan size={15} />
                </button>
              )}
              {r.status === 'POSTED' && (
                <button type="button" className="icon-btn icon-btn-danger" title="İptal" disabled={busyId === r.id} onClick={() => cancel(r.id!)}>
                  <Ban size={15} />
                </button>
              )}
            </div>
          )
        }}
      />

      {eBelge && eBelge.id != null && (
        <EDocumentViewerModal
          documentType={eBelge.receiptType === 'SMM' ? 'E_SMM' : 'E_MUSTAHSIL'}
          documentId={eBelge.id}
          title={`${TYPE_LABEL[eBelge.receiptType] ?? eBelge.receiptType} ${eBelge.receiptNumber}`}
          onClose={() => setEBelge(null)}
          fallback={
            <div style={{ padding: 'var(--space-4)', color: 'var(--color-text-muted)' }}>
              Bu makbuz için entegratörden resmi çıktı henüz alınmadı. "UBL XML" sekmesinden giden belgeyi görebilirsiniz.
            </div>
          }
        />
      )}
    </div>
  )
}
