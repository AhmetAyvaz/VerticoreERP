import { confirmDialog } from '../../components/ConfirmDialog'
import { CheckCircle2, ChevronDown, Clock, Plus, Repeat, RotateCcw, ShieldCheck, Wallet, XCircle } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CashBankAccount, CheckNote, Customer, Payment, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { LookupField } from '../../components/LookupField'
import { cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

const CHECK_STATUS_LABELS: Record<string, string> = {
  PORTFOYDE: 'Portföyde',
  TAHSILDE: 'Tahsilde',
  TEMINATA_VERILDI: 'Teminata Verildi',
  TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi',
  KARSILIKSIZ: 'Karşılıksız',
  IADE_EDILDI: 'İade Edildi',
}

/** bkz. sınıf yorumu (checkNoteToPaymentRow) - Çek/Senet istasyon geçişleri (bkz. eski
 * CheckNoteListPage.tsx `NEXT_STATUSES`) BİREBİR - yalnızca ikon+tooltip biçimine çevrildi
 * (bkz. GÖREV bölüm 4.D). */
const NEXT_STATUSES: Record<string, string[]> = {
  PORTFOYDE: ['TAHSILDE', 'TEMINATA_VERILDI', 'CIRO_EDILDI', 'IADE_EDILDI'],
  TAHSILDE: ['TAHSIL_EDILDI', 'KARSILIKSIZ'],
  TEMINATA_VERILDI: ['PORTFOYDE', 'TAHSILDE'],
  TAHSIL_EDILDI: [],
  CIRO_EDILDI: [],
  KARSILIKSIZ: ['TAHSILDE'],
  IADE_EDILDI: [],
}

const STATUS_ICON: Record<string, typeof Wallet> = {
  PORTFOYDE: Wallet,
  TAHSILDE: Clock,
  TEMINATA_VERILDI: ShieldCheck,
  TAHSIL_EDILDI: CheckCircle2,
  CIRO_EDILDI: Repeat,
  KARSILIKSIZ: XCircle,
  IADE_EDILDI: RotateCcw,
}

/** bkz. sınıf yorumu (checkNoteToPaymentRow) - bu sayfanın satır tipi, gerçek `Payment`
 * kayıtlarıyla adapte edilmiş Çek/Senet kayıtlarını AYNI tabloda birleştirmek için `status`u
 * (Payment'ın kendi dar 'ACTIVE'|'CANCELLED' birleşiminden) genişletir ve `checkNoteId` taşır -
 * bkz. InvoiceListPage.tsx'teki `creditNoteToInvoiceRow`/`isReturnRow` ile AYNI, bu projede
 * zaten yerleşik "negatif id ile adapte satır" deseni. */
interface PaymentRow extends Omit<Payment, 'status'> {
  status?: string
}

function isCheckRow(p: PaymentRow): boolean {
  return (p.id ?? 0) < 0
}
function realCheckNoteId(p: PaymentRow): number {
  return -(p.id ?? 0)
}

function checkNoteToPaymentRow(c: CheckNote): PaymentRow {
  return {
    id: c.id ? -c.id : undefined,
    paymentType: c.direction === 'ALINAN' ? 'TAHSILAT' : 'ODEME',
    paymentMethod: 'CEK_SENET',
    partyType: c.partyType,
    partyId: c.partyId,
    cashBankAccountId: c.cashBankAccountId,
    amount: c.amount,
    paymentDate: c.dueDate,
    status: c.status,
    journalEntryId: c.journalEntryId,
    journalEntryNumber: c.journalEntryNumber,
  }
}

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 4 -
 * "Tahsilat / Ödeme ve Çek-Senet Modül Birleştirmesi": eski bağımsız "Çek/Senet Listesi"
 * sayfası (`CheckNoteListPage.tsx`/`/finance/checks`) TAMAMEN KALDIRILDI - Çek/Senet kayıtları
 * artık `/api/finance/checks`den çekilip (backend DEĞİŞMEDİ, yalnızca GÖRÜNÜM katmanında
 * birleştirme yapılır - bkz. InvoiceListPage.tsx'teki İade/CreditNote birleştirmesiyle AYNI
 * ilke) bu listede "Ödeme Yöntemi: Çek/Senet" olan satırlar olarak görünür; durum geçiş
 * aksiyonları (Portföyde/Tahsilde/Teminata Ver/Tahsil Et/Ciro/İade/Karşılıksız) "İşlemler"
 * kolonuna ikon+tooltip olarak taşındı (bkz. GÖREV bölüm 4.C/4.D, bölüm 8 "yalnızca Çek/Senet
 * satırında görünür" kuralı - doğal olarak sağlanır, bu ikonlar YALNIZCA adapte edilmiş
 * satırlarda render edilir).
 */
export function PaymentListPage() {
  const navigate = useNavigate()
  const [payments, setPayments] = useState<Payment[]>([])
  const [checks, setChecks] = useState<CheckNote[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [collectingCheck, setCollectingCheck] = useState<PaymentRow | null>(null)
  const [endorsingCheck, setEndorsingCheck] = useState<PaymentRow | null>(null)
  const [endorseeSupplierId, setEndorseeSupplierId] = useState<number | ''>('')
  const [collectionAccountId, setCollectionAccountId] = useState('')
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [bulkOpen, setBulkOpen] = useState(false)
  const bulkTriggerRef = useRef<HTMLButtonElement>(null)
  // bkz. kullanıcının "Buton seviyesinde yetkilendirme (Retrofitting)" talimatı.
  const { hasPermission } = usePermissions()
  const [detailRow, setDetailRow] = useState<PaymentRow | null>(null)
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<Payment[]>('/api/finance/payments').then((res) => setPayments(res.data))
    apiClient.get<CheckNote[]>('/api/finance/checks').then((res) => setChecks(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data))
  }, [])

  const rows: PaymentRow[] = [...payments, ...checks.map(checkNoteToPaymentRow)]

  const partyName = (id: number) => [...customers, ...suppliers].find((p) => p.id === id)?.companyName ?? `#${id}`
  const accountName = (id?: number) => accounts.find((a) => a.id === id)?.accountName ?? '-'
  const checkAccounts = accounts.filter((a) => a.accountType !== 'POS')

  const onCancelPayment = async (id?: number) => {
    if (!id || !await confirmDialog('Bu ödeme iptal edilsin mi? Ters kayıt atılacak.')) return
    try {
      await apiClient.post(`/api/finance/payments/${id}/cancel`)
      showNotification({ type: 'success', title: 'Ödeme İptal Edildi', message: 'Ödeme iptal edildi, ters kayıt oluşturuldu.' })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ödeme İptal Edilemedi', message: err.response?.data?.message ?? 'Ödeme iptal edilemedi' })
    }
  }

  const changeCheckStatus = async (row: PaymentRow, status: string) => {
    if (status === 'TAHSIL_EDILDI') {
      setCollectingCheck(row)
      setCollectionAccountId('')
      return
    }
    if (status === 'CIRO_EDILDI') {
      setEndorsingCheck(row)
      setEndorseeSupplierId('')
      return
    }
    try {
      await apiClient.patch(`/api/finance/checks/${realCheckNoteId(row)}/status`, null, { params: { status } })
      showNotification({ type: 'success', title: 'Durum Güncellendi', message: `Çek/Senet durumu ${CHECK_STATUS_LABELS[status]} olarak güncellendi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Durum Güncellenemedi', message: err.response?.data?.message ?? 'Çek/Senet durumu güncellenemedi' })
    }
  }

  const confirmEndorsement = async () => {
    if (!endorsingCheck || !endorseeSupplierId) return
    try {
      await apiClient.patch(`/api/finance/checks/${realCheckNoteId(endorsingCheck)}/status`, null, {
        params: { status: 'CIRO_EDILDI', endorseeSupplierId },
      })
      showNotification({ type: 'success', title: 'Ciro İşlendi', message: 'Çek/Senet tedarikçiye ciro edildi; yevmiye ve tedarikçi bakiyesi güncellendi.' })
      setEndorsingCheck(null)
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'Ciro işlenemedi'
      showNotification({ type: 'error', title: 'Ciro İşlenemedi', message })
    }
  }

  const confirmCollection = async () => {
    if (!collectingCheck || !collectionAccountId) return
    try {
      await apiClient.patch(`/api/finance/checks/${realCheckNoteId(collectingCheck)}/status`, null, {
        params: { status: 'TAHSIL_EDILDI', collectionCashBankAccountId: Number(collectionAccountId) },
      })
      showNotification({ type: 'success', title: 'Tahsilat İşlendi', message: 'Çek/Senet tahsil edildi.' })
      setCollectingCheck(null)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Tahsilat İşlenemedi', message: err.response?.data?.message ?? 'Tahsilat işlenemedi' })
    }
  }

  // bkz. GÖREV bölüm 7 "Çek/Senet Toplu İşlem Validasyonu" - seçilen satırlar arasında
  // Çek/Senet harici bir ödeme tipi varsa işlem TAMAMEN engellenir, tam GÖREV metniyle uyarı
  // verilir. Bölüm 4/8 - yalnızca "Toplu Tahsilde İşaretle"/"Toplu Ciro Et" sunulur (TAHSIL_EDILDI
  // her satır için AYRI bir Kasa/Banka seçimi gerektirdiğinden - bkz. `confirmCollection` -
  // tek bir ortak hesapla toplu işlenemez; bilinçli kapsam kararı, tekil satırdan yapılmaya
  // devam eder, tıpkı diğer Toplu İşlem çubuklarındaki "kapsam dışı" aksiyonlar gibi).
  const selectedRows = rows.filter((r) => selectedIds.has(r.id!))
  const onBulkTriggerClick = () => {
    if (selectedRows.length === 0) {
      showNotification({ type: 'warning', title: 'Seçim Gerekli', message: 'Lütfen önce tablodan en az bir satır seçiniz.' })
      return
    }
    setBulkOpen((v) => !v)
  }
  const runBulkCheckStatus = async (status: string) => {
    setBulkOpen(false)
    if (status === 'CIRO_EDILDI') {
      showNotification({ type: 'warning', title: 'Ciro Tek Tek Yapılır', message: 'Ciro için her çekte tedarikçi seçilmesi gerekir; lütfen satırdan tek tek ciro edin.' })
      return
    }
    if (selectedRows.some((r) => !isCheckRow(r))) {
      showNotification({ type: 'error', title: 'Geçersiz Seçim', message: 'Seçilen kayıtlar arasında Çek/Senet harici ödeme tipleri bulunmaktadır.' })
      return
    }
    let succeeded = 0
    const failed: string[] = []
    for (const row of selectedRows) {
      try {
        await apiClient.patch(`/api/finance/checks/${realCheckNoteId(row)}/status`, null, { params: { status } })
        succeeded++
      } catch (err: any) {
        failed.push(err.response?.data?.message ?? `#${realCheckNoteId(row)}`)
      }
    }
    showNotification({
      type: failed.length > 0 ? 'warning' : 'success',
      title: 'Toplu İşlem Tamamlandı',
      message: `${succeeded} kayıt ${CHECK_STATUS_LABELS[status]} olarak güncellendi.${failed.length > 0 ? ` ${failed.length} kayıt başarısız (${failed.join('; ')}).` : ''}`,
    })
    load()
  }

  const statusLabel = (p: PaymentRow) => {
    if (isCheckRow(p)) return CHECK_STATUS_LABELS[p.status ?? ''] ?? p.status ?? '-'
    return p.status === 'CANCELLED' ? 'İptal' : 'Aktif'
  }

  const columns: ColumnDef<PaymentRow>[] = [
    {
      key: 'paymentNumber',
      header: 'Tahsilat No',
      // bkz. PROGRESS madde 114 bölüm 1 - Numaratör Yönetimi'nden dinamik fiş no
      // (TAH-{YYYY}-000001); yoksa (eski kayıt / Çek-Senet satırı) #<id>'ye düşer.
      accessor: (p) => p.paymentNumber ?? `#${Math.abs(p.id ?? 0)}`,
      filterType: 'text',
      // bkz. GÖREV bölüm 6 "Tahsilat No Linki" - tıklanınca ilgili kaydın detay modalını açar
      // (bu ekranın kendi salt-okunur özet penceresi - ayrı bir sayfa/rota GEREKMEZ, Payment'ın
      // zaten düzenlenebilir bir formu YOK, yalnızca İptal Et aksiyonu var).
      // bkz. PROGRESS madde 119 bölüm 1 - belge numarası ortak MAVİ `.doc-number-badge`.
      render: (p) => (
        <button type="button" className="doc-number-badge" onClick={() => setDetailRow(p)}>
          {p.paymentNumber ?? `#${Math.abs(p.id ?? 0)}`}
        </button>
      ),
    },
    { key: 'paymentType', header: 'Tip', accessor: (p) => (p.paymentType === 'ODEME' ? 'Ödeme' : 'Tahsilat'), filterType: 'enum', enumOptions: ['TAHSILAT', 'ODEME'] },
    {
      key: 'paymentMethod',
      header: 'Yöntem',
      accessor: (p) => (p.paymentMethod === 'CEK_SENET' ? 'Çek/Senet' : p.paymentMethod ?? '-'),
      filterType: 'text',
    },
    { key: 'party', header: 'Cari', accessor: (p) => partyName(p.partyId), filterType: 'text' },
    { key: 'account', header: 'Hesap', accessor: (p) => accountName(p.cashBankAccountId), filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (p) => p.grossAmount ?? p.amount, render: (p) => money(p.grossAmount ?? p.amount), filterType: 'numberRange' },
    { key: 'paymentDate', header: 'Tarih', accessor: (p) => p.paymentDate, filterType: 'text' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (p) => statusLabel(p),
      filterType: 'enum',
      enumOptions: ['Aktif', 'İptal', ...Object.values(CHECK_STATUS_LABELS)],
      render: (p) => (
        <span className={`status-badge ${p.status === 'CANCELLED' || p.status === 'KARSILIKSIZ' ? 'status-cancelled' : p.status === 'TAHSIL_EDILDI' || p.status === undefined ? 'status-approved' : 'status-default'}`}>
          {statusLabel(p)}
        </span>
      ),
    },
    {
      key: 'journalEntryNumber',
      header: 'Yevmiye Fişi No',
      accessor: (p) => p.journalEntryNumber ?? '-',
      filterType: 'text',
      // bkz. GÖREV bölüm 6 "Yevmiye Fişi Linki".
      render: (p) =>
        p.journalEntryNumber && p.journalEntryId ? (
          <button
            type="button"
            className="doc-number-badge"
            onClick={() => navigate(`/accounting/journal-entries/view/${p.journalEntryId}`)}
          >
            {p.journalEntryNumber}
          </button>
        ) : (
          '-'
        ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'İşlemler', 'Tahsilat/Ödeme Giriş Listesi']}
        title="Tahsilat/Ödeme Giriş Listesi"
        // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
        // REFACTORING" bölüm 2 - InvoiceListPage.tsx'teki "X Taslak / Y GİB Onayladı" statü
        // sayaç rozetiyle AYNI desen; Payment'ın kendi durum modeli (ACTIVE/CANCELLED) üzerinden.
        badge={{
          icon: Repeat,
          text: `${rows.filter((r) => r.status === 'CANCELLED').length} İptal / ${rows.filter((r) => r.status !== 'CANCELLED').length} Aktif`,
        }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <div style={{ position: 'relative', display: 'inline-block' }}>
              <button ref={bulkTriggerRef} type="button" className="btn btn-secondary" onClick={onBulkTriggerClick}>
                Çek/Senet Toplu İşlemler {selectedRows.length > 0 && `(${selectedRows.length})`} <ChevronDown size={14} />
              </button>
              <PortalMenu open={bulkOpen && selectedRows.length > 0} anchorRef={bulkTriggerRef} onClose={() => setBulkOpen(false)} align="left" minWidth={240}>
                <button type="button" className="dropdown-item" onClick={() => runBulkCheckStatus('TAHSILDE')}>
                  <Clock size={14} /> Toplu Tahsilde İşaretle
                </button>
                <button type="button" className="dropdown-item" onClick={() => runBulkCheckStatus('CIRO_EDILDI')}>
                  <Repeat size={14} /> Toplu Ciro Et
                </button>
              </PortalMenu>
            </div>
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/finance/transactions/form')}>
                <Plus size={16} /> Yeni Tahsilat/Ödeme Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(p) => p.id!}
        searchPlaceholder="Tahsilat/Ödeme ara..."
        actionsWidth="220px"
        selectable
        onSelectionChange={setSelectedIds}
        renderRowActions={(p) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            {/* bkz. GÖREV bölüm 8 "İşlem Kolonu Koşullu İkon Render Mantığı" - bu ikonlar
             * YALNIZCA Çek/Senet satırlarında render edilir (Nakit/Havale/Kredi Kartı satırları
             * bu bloğa hiç GİRMEZ, isCheckRow kontrolü doğal bir koşuldur). */}
            {isCheckRow(p) &&
              (NEXT_STATUSES[p.status ?? ''] ?? []).map((s) => {
                const Icon = STATUS_ICON[s]
                return (
                  <button key={s} type="button" title={CHECK_STATUS_LABELS[s]} onClick={() => changeCheckStatus(p, s)}>
                    <Icon size={16} />
                  </button>
                )
              })}
            {!isCheckRow(p) && p.status !== 'CANCELLED' && hasPermission('FINANCE.TRANSACTIONS.CANCEL') && (
              <button type="button" title="İptal Et / Ters Kayıt" onClick={() => onCancelPayment(p.id)}>
                <XCircle size={16} />
              </button>
            )}
          </div>
        )}
      />

      {detailRow && (
        <Modal title={`Tahsilat/Ödeme Detayı - #${Math.abs(detailRow.id ?? 0)}`} onClose={() => setDetailRow(null)}>
          <div className="form-grid-2">
            <div>
              <strong>Tip:</strong> {detailRow.paymentType === 'ODEME' ? 'Ödeme' : 'Tahsilat'}
            </div>
            <div>
              <strong>Yöntem:</strong> {detailRow.paymentMethod === 'CEK_SENET' ? 'Çek/Senet' : detailRow.paymentMethod ?? '-'}
            </div>
            <div>
              <strong>Cari:</strong> {partyName(detailRow.partyId)}
            </div>
            <div>
              <strong>Hesap:</strong> {accountName(detailRow.cashBankAccountId)}
            </div>
            <div>
              <strong>Tutar:</strong> {money(detailRow.grossAmount ?? detailRow.amount)}
            </div>
            <div>
              <strong>Tarih:</strong> {detailRow.paymentDate}
            </div>
            <div>
              <strong>Durum:</strong> {statusLabel(detailRow)}
            </div>
            <div>
              <strong>Yevmiye Fişi:</strong> {detailRow.journalEntryNumber ?? '-'}
            </div>
          </div>
        </Modal>
      )}

      {endorsingCheck && (
        <Modal title={`Ciro Et - #${Math.abs(endorsingCheck.id ?? 0)}`} onClose={() => setEndorsingCheck(null)}>
          <p className="form-hint">{money(endorsingCheck.amount)} tutarındaki çek/senet seçtiğiniz tedarikçiye devredilir: tedarikçi borcu bu tutar kadar azalır, 101/121 hesabı kapanır.</p>
          <label>
            Ciro Edilen Tedarikçi
            <select value={endorseeSupplierId} onChange={(e) => setEndorseeSupplierId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçiniz</option>
              {suppliers.map((sp) => (
                <option key={sp.id} value={sp.id}>{sp.companyName}</option>
              ))}
            </select>
          </label>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-primary" disabled={!endorseeSupplierId} onClick={confirmEndorsement}>Ciroyu Onayla</button>
            <button type="button" className="btn btn-secondary" onClick={() => setEndorsingCheck(null)}>Vazgeç</button>
          </div>
        </Modal>
      )}
      {collectingCheck && (
        // bkz. AUDIT_REPORT.md v5 bulgu 3.2 - VERILEN yönünde (kendi verdiğimiz çek/senedin
        // bankaca tahsil edilmesi) para hesaptan ÇIKAR, ALINAN'da GİRER - metin yöne göre değişir.
        <Modal
          title={`${collectingCheck.paymentType === 'ODEME' ? 'Ödeme' : 'Tahsilat'} Bankası Seç - #${Math.abs(collectingCheck.id ?? 0)}`}
          onClose={() => setCollectingCheck(null)}
        >
          <p className="form-hint">
            {money(collectingCheck.amount)} tutarindaki cek/senet, paranin {collectingCheck.paymentType === 'ODEME' ? 'cikacagi' : 'girecegi'} Kasa/Banka
            hesabi secildiginde otomatik olarak {collectingCheck.paymentType === 'ODEME' ? 'odenecek' : 'tahsil edilecek'} ve ilgili yevmiye fisi kesilecektir.
          </p>
          <label>
            {collectingCheck.paymentType === 'ODEME' ? 'Ödeme Bankası' : 'Tahsilat Bankası'}
            <LookupField
              options={checkAccounts}
              getId={(a) => a.id!}
              columns={cashBankAccountLookupColumns}
              getDisplayLabel={cashBankAccountDisplayLabel}
              searchText={cashBankAccountSearchText}
              value={collectionAccountId ? Number(collectionAccountId) : ''}
              onChange={(id) => setCollectionAccountId(String(id))}
              required
              placeholder="Hesap ara..."
            />
          </label>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-primary" disabled={!collectionAccountId} onClick={confirmCollection}>
              Tahsilatı Onayla
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => setCollectingCheck(null)}>
              Vazgeç
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
