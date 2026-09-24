import { confirmDialog } from '../../components/ConfirmDialog'
import { CalendarRange, Lock, LockOpen, Unlock } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { FiscalYear } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { DateField } from '../../components/DateField'
import { IfPageAction } from '../../components/PermissionGuard'

const STATUS_LABELS: Record<string, string> = { OPEN: 'Açık', CLOSED: 'Kapalı', LOCKED: 'Kilitli' }
const STATUS_BADGE_CLASS: Record<string, string> = { OPEN: 'status-approved', CLOSED: 'status-draft', LOCKED: 'status-cancelled' }

/**
 * PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu §7 (Mali Yıl) ve AGENT_PROGRESS.md.
 * Top Bar'daki "Yıl" seçicisi (bkz. AppSelectionContext.tsx) artık bu ekranda oluşturulan
 * GERÇEK kayıtları listeler (önceden saf localStorage/sentetik dizi idi).
 *
 * <p>Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimi (bkz. `FiscalYearClosingService`)
 * eklendikten sonra `/close` yanıtı artık üretilen kapanış fişinin numarasını ve Dönem Net
 * Kârı/Zararı tutarını da döner - `onClose()` bunu kullanıcıya bir uyarı olarak gösterir.
 */
export function FiscalYearListPage() {
  const [years, setYears] = useState<FiscalYear[]>([])
  const { showNotification } = useNotification()
  const [modalOpen, setModalOpen] = useState(false)
  const [startDate, setStartDate] = useState('')
  const [endDate, setEndDate] = useState('')

  const load = () => {
    apiClient.get<FiscalYear[]>('/api/accounting/fiscal-years').then((res) => setYears(res.data))
  }

  useEffect(load, [])

  const withError = async (action: () => Promise<void>, fallback: string) => {
    try {
      await action()
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? fallback })
    }
  }

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const onClose = async (fy: FiscalYear) => {
    if (!await confirmDialog(`${fy.startDate} - ${fy.endDate} Mali Yılı kapatılsın mı? Normal kullanıcılar bu tarih aralığında değişiklik yapamayacak.`)) return
    withError(async () => {
      const res = await apiClient.post<FiscalYear>(`/api/accounting/fiscal-years/${fy.id}/close`)
      if (res.data.closingEntryNumber) {
        showNotification({
          type: 'success',
          title: 'Mali Yıl Kapatıldı',
          message: `Kapanış fişi oluşturuldu: ${res.data.closingEntryNumber} (Dönem Net ${
            (res.data.closingNetResult ?? 0) >= 0 ? 'Kârı' : 'Zararı'
          }: ${money(Math.abs(res.data.closingNetResult ?? 0))}).`,
        })
      } else {
        showNotification({
          type: 'success',
          title: 'Mali Yıl Kapatıldı',
          message: 'Bir kapanış fişi OLUŞTURULMADI - ya bu dönemde Gelir/Gider hareketi yoktu, ya da bu Mali Yıl için (yeniden açılmadan önce) zaten bir kapanış fişi mevcuttu.',
        })
      }
    }, 'Mali Yıl kapatılamadı')
  }
  const onLock = async (fy: FiscalYear) => {
    if (!await confirmDialog(`${fy.startDate} - ${fy.endDate} Mali Yılı kilitlensin mi? Hiçbir kayıt değiştirilemeyecek/postalanamayacak.`)) return
    withError(async () => {
      await apiClient.post(`/api/accounting/fiscal-years/${fy.id}/lock`)
    }, 'Mali Yıl kilitlenemedi')
  }
  const onReopen = async (fy: FiscalYear) => {
    if (!await confirmDialog(`${fy.startDate} - ${fy.endDate} Mali Yılı yeniden açılsın (OPEN) mı?`)) return
    withError(async () => {
      await apiClient.post(`/api/accounting/fiscal-years/${fy.id}/reopen`)
    }, 'Mali Yıl yeniden açılamadı')
  }

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    withError(async () => {
      await apiClient.post('/api/accounting/fiscal-years', { startDate, endDate })
      setModalOpen(false)
      setStartDate('')
      setEndDate('')
    }, 'Mali Yıl oluşturulamadı')
  }

  const columns: ColumnDef<FiscalYear>[] = [
    { key: 'startDate', header: 'Başlangıç', accessor: (fy) => fy.startDate, filterType: 'text' },
    { key: 'endDate', header: 'Bitiş', accessor: (fy) => fy.endDate, filterType: 'text' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (fy) => fy.status ?? '-',
      filterType: 'enum',
      enumOptions: ['OPEN', 'CLOSED', 'LOCKED'],
      enumLabels: STATUS_LABELS,
      render: (fy) => <span className={`status-badge ${STATUS_BADGE_CLASS[fy.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[fy.status ?? ''] ?? fy.status}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Mali Yıl']}
        title="Mali Yıl"
        badge={{ icon: CalendarRange, text: `${years.filter((y) => y.status === 'OPEN').length} Açık / ${years.length} Toplam` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => setModalOpen(true)}>
              + Mali Yıl Oluştur
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={years}
        columns={columns}
        getRowId={(fy) => fy.id!}
        searchPlaceholder="Mali Yıl ara..."
        actionsWidth="140px"
        renderRowActions={(fy) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            {fy.status === 'OPEN' && (
              <button type="button" title="Kapat" onClick={() => onClose(fy)}>
                <Lock size={16} />
              </button>
            )}
            {fy.status === 'CLOSED' && (
              <button type="button" title="Kilitle" onClick={() => onLock(fy)}>
                <LockOpen size={16} />
              </button>
            )}
            {(fy.status === 'CLOSED' || fy.status === 'LOCKED') && (
              <button type="button" title="Yeniden Aç" onClick={() => onReopen(fy)}>
                <Unlock size={16} />
              </button>
            )}
          </div>
        )}
      />
      {modalOpen && (
        <Modal title="Yeni Mali Yıl" onClose={() => setModalOpen(false)}>
          <form onSubmit={onSubmit}>
            <div className="card-field-grid">
              <label>
                Başlangıç Tarihi
                <DateField value={startDate} onChange={(e) => setStartDate(e.target.value)} required />
              </label>
              <label>
                Bitiş Tarihi
                <DateField value={endDate} onChange={(e) => setEndDate(e.target.value)} required />
              </label>
            </div>
            <div className="card-actions">
              <button type="submit" className="btn btn-primary">
                Oluştur
              </button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  )
}
