import { FileSignature } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { CashBankAccount, CheckNote, Customer, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

const STATUS_LABELS: Record<string, string> = {
  PORTFOYDE: 'Portfoyde',
  TAHSILDE: 'Tahsilde',
  // bkz. AUDIT_REPORT.md v5 bulgu 4.3 - "teminata verme" TAHSILDE'den ayrı bir durum.
  TEMINATA_VERILDI: 'Teminata Verildi',
  TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi',
  KARSILIKSIZ: 'Karsiliksiz',
  IADE_EDILDI: 'Iade Edildi',
}

const NEXT_STATUSES: Record<string, string[]> = {
  PORTFOYDE: ['TAHSILDE', 'TEMINATA_VERILDI', 'CIRO_EDILDI', 'IADE_EDILDI'],
  TAHSILDE: ['TAHSIL_EDILDI', 'KARSILIKSIZ'],
  TEMINATA_VERILDI: ['PORTFOYDE', 'TAHSILDE'],
  TAHSIL_EDILDI: [],
  CIRO_EDILDI: [],
  KARSILIKSIZ: ['TAHSILDE'],
  IADE_EDILDI: [],
}

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * bkz. serp-spec.md SS4.6 (Cek/Senet Hareketleri) ve docs/ui-patterns.md SS3/SS4.
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 3 - "Dynamic Virman": ALINAN
 * bir cek/senet TAHSIL_EDILDI'ye alinmak istendiginde artik dogrudan degil, ZORUNLU bir
 * "Tahsilat Bankasi" secim modali acilir (paranin girecegi Kasa/Banka karti) - secim
 * yapilinca backend otomatik virman fisini keser (bkz. CheckNoteController#postCollection).
 */
export function CheckNoteListPage() {
  const [checks, setChecks] = useState<CheckNote[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [collectingCheck, setCollectingCheck] = useState<CheckNote | null>(null)
  const [collectionAccountId, setCollectionAccountId] = useState('')
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<CheckNote[]>('/api/finance/checks').then((res) => setChecks(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => setAccounts(res.data.filter((a) => a.accountType !== 'POS')))
  }, [])

  const partyName = (c: CheckNote) => {
    const list = c.partyType === 'CUSTOMER' ? customers : suppliers
    return list.find((p) => p.id === c.partyId)?.companyName ?? `#${c.partyId}`
  }

  const changeStatus = async (checkNote: CheckNote, status: string) => {
    // bkz. AUDIT_REPORT.md v5 bulgu 3.2 - backend artık VERILEN yönü için de TAHSIL_EDILDI'de
    // bir Kasa/Banka hesabı zorunlu kılıyor (eskiden yalnızca ALINAN'da modal açılıyordu, VERILEN
    // hiç postalanmıyordu) - modal artık HER İKİ yön için de açılır.
    if (status === 'TAHSIL_EDILDI') {
      setCollectingCheck(checkNote)
      setCollectionAccountId('')
      return
    }
    try {
      await apiClient.patch(`/api/finance/checks/${checkNote.id}/status`, null, { params: { status } })
      load()
      showNotification({ type: 'success', title: 'Durum Güncellendi', message: `${checkNote.instrumentNumber ?? 'Çek/Senet'} durumu güncellendi.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Durum Güncellenemedi', message: err.response?.data?.message ?? 'Çek/Senet durumu güncellenemedi' })
    }
  }

  const confirmCollection = async () => {
    if (!collectingCheck || !collectionAccountId) return
    try {
      await apiClient.patch(`/api/finance/checks/${collectingCheck.id}/status`, null, {
        params: { status: 'TAHSIL_EDILDI', collectionCashBankAccountId: Number(collectionAccountId) },
      })
      showNotification({ type: 'success', title: 'Tahsilat İşlendi', message: `${collectingCheck.instrumentNumber ?? 'Çek/Senet'} tahsil edildi.` })
      setCollectingCheck(null)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Tahsilat İşlenemedi', message: err.response?.data?.message ?? 'Tahsilat islenemedi' })
    }
  }

  const columns: ColumnDef<CheckNote>[] = [
    { key: 'instrumentNumber', header: 'Enstruman No', accessor: (c) => c.instrumentNumber ?? '-', filterType: 'text' },
    {
      key: 'instrumentType',
      header: 'Tip',
      accessor: (c) => c.instrumentType,
      render: (c) => (c.instrumentType === 'SENET' ? 'Senet' : 'Cek'),
      filterType: 'enum',
      enumOptions: ['CEK', 'SENET'],
    },
    {
      key: 'direction',
      header: 'Yon',
      accessor: (c) => c.direction,
      render: (c) => (c.direction === 'VERILEN' ? 'Verilen' : 'Alinan'),
      filterType: 'enum',
      enumOptions: ['ALINAN', 'VERILEN'],
    },
    { key: 'party', header: 'Cari', accessor: (c) => partyName(c), filterType: 'text' },
    { key: 'dueDate', header: 'Vade Tarihi', accessor: (c) => c.dueDate, filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (c) => c.amount, render: (c) => money(c.amount), filterType: 'numberRange' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (c) => STATUS_LABELS[c.status ?? ''] ?? c.status ?? '',
      filterType: 'enum',
      enumOptions: Object.keys(STATUS_LABELS),
    },
    { key: 'journalEntryNumber', header: 'Fis No', accessor: (c) => c.journalEntryNumber ?? '-', filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'İşlemler', 'Çek/Senet Listesi']}
        title="Çek/Senet Listesi"
        badge={{ icon: FileSignature, text: `Toplam: ${checks.length} Kayit` }}
        actions={
          <Link to="/finance/checks/form" className="btn btn-primary">
            + Yeni Çek/Senet Ekle
          </Link>
        }
      />
      <DataTable
        rows={checks}
        columns={columns}
        getRowId={(c) => c.id!}
        searchPlaceholder="Cek/Senet ara..."
        actionsWidth="280px"
        renderRowActions={(c) => (
          <>
            {(NEXT_STATUSES[c.status ?? ''] ?? []).map((s) => (
              <button key={s} onClick={() => changeStatus(c, s)}>
                {STATUS_LABELS[s]}
              </button>
            ))}
          </>
        )}
      />

      {collectingCheck && (
        // bkz. AUDIT_REPORT.md v5 bulgu 3.2 - VERILEN yönünde (kendi verdiğimiz çek/senedin
        // bankaca tahsil edilmesi) para hesaptan ÇIKAR, ALINAN'da GİRER - metin yöne göre değişir.
        <Modal
          title={`${collectingCheck.direction === 'VERILEN' ? 'Odeme' : 'Tahsilat'} Bankasi Sec - ${collectingCheck.instrumentNumber ?? '#' + collectingCheck.id}`}
          onClose={() => setCollectingCheck(null)}
        >
          <p className="form-hint">
            {money(collectingCheck.amount)} tutarindaki {collectingCheck.instrumentType === 'SENET' ? 'senet' : 'cek'}, paranin{' '}
            {collectingCheck.direction === 'VERILEN' ? 'cikacagi' : 'girecegi'} Kasa/Banka hesabi secildiginde otomatik olarak{' '}
            {collectingCheck.direction === 'VERILEN' ? 'odenecek' : 'tahsil edilecek'} ve ilgili yevmiye fisi kesilecektir.
          </p>
          <label>
            {collectingCheck.direction === 'VERILEN' ? 'Odeme Bankasi' : 'Tahsilat Bankasi'}
            <select value={collectionAccountId} onChange={(e) => setCollectionAccountId(e.target.value)} required>
              <option value="">Seciniz</option>
              {accounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.accountName} ({money(a.currentBalance)} {a.currency})
                </option>
              ))}
            </select>
          </label>
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-primary" disabled={!collectionAccountId} onClick={confirmCollection}>
              Tahsilati Onayla
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => setCollectingCheck(null)}>
              Vazgec
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
