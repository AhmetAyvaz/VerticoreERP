import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PayrollAttendanceDay, PayrollPeriod } from '../../api/types'
import { Wallet } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { IfPageAction } from '../../components/PermissionGuard'

const MONTH_LABELS = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık']

const periodLabel = (p: { periodYear: number; periodMonth: number }) => `${p.periodYear} - ${MONTH_LABELS[p.periodMonth - 1]}`

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş Tahakkuk
 * Listesi). Tahakkuk formülü ve Finans/Muhasebe Entegrasyonu için bkz. `PayrollService`/
 * `PayrollLine.java` sınıf yorumları (backend).
 *
 * bkz. İK Modülü Komple Ele Alış - Faz 1 (bkz. hafıza `hr-module-comprehensive-overhaul-plan.md`):
 * eskiden bu TEK sayfa hem dönem seçici + KPI özeti + 16 kolonlu (her hücresi kendi başına PUT
 * atan) dev bir tablo + "Geçmiş Dönemler" listesini üst üste yığıyordu - bu artık SADECE
 * `PayrollPeriod` kayıtlarının DataTable listesi (Fatura Listesi'yle AYNI liste+detay-sayfası
 * deseni). Dönem satırına tıklayınca `PayrollPeriodDetailPage.tsx`'e (KPI+slim tablo+satır-detay
 * modalı) gidilir - eski tek sayfanın GERÇEK içeriği artık orada.
 */
export function PayrollPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const now = new Date()
  const [periods, setPeriods] = useState<PayrollPeriod[]>([])
  const [modalOpen, setModalOpen] = useState(false)
  const [year, setYear] = useState(now.getFullYear())
  const [month, setMonth] = useState(now.getMonth() + 1)
  const [creating, setCreating] = useState(false)
  // bkz. İK Modülü Komple Ele Alış Faz 2 - dönem başına "kaç personelin puantajı girilmiş"
  // (periodId -> girilmiş personel sayısı). Dönem sayısı sınırlı (aylık) olduğundan periyot
  // başına paralel bir istek maliyeti kabul edilebilir - ayrı bir özet uç noktası GEREKMEDİ.
  const [attendanceCountByPeriod, setAttendanceCountByPeriod] = useState<Map<number, number>>(new Map())

  const load = () => {
    apiClient.get<PayrollPeriod[]>('/api/hr/payroll/periods').then((res) => {
      setPeriods(res.data)
      Promise.all(
        res.data.filter((p) => p.id != null).map((p) =>
          apiClient.get<PayrollAttendanceDay[]>('/api/hr/payroll/attendance', { params: { periodId: p.id } })
            .then((r) => [p.id!, new Set(r.data.map((d) => d.employeeId)).size] as const)
            .catch(() => [p.id!, 0] as const),
        ),
      ).then((entries) => setAttendanceCountByPeriod(new Map(entries)))
    })
  }
  useEffect(() => { load() }, [])

  const openNew = () => {
    setYear(now.getFullYear())
    setMonth(now.getMonth() + 1)
    setModalOpen(true)
  }

  const openPeriod = (p: PayrollPeriod) => navigate(`/hr/operations/payroll/${p.id}`)

  const createOrOpen = async () => {
    // bkz. sınıf yorumu - dönem (year,month) için zaten bir kayıt varsa backend'e TEKRAR
    // "generate" atıp (POSTED_TO_FINANCE ise hataya düşürmek yerine) doğrudan mevcut kaydı açar.
    const existing = periods.find((p) => p.periodYear === year && p.periodMonth === month)
    if (existing) {
      setModalOpen(false)
      openPeriod(existing)
      return
    }
    setCreating(true)
    try {
      const res = await apiClient.post<PayrollPeriod>('/api/hr/payroll/periods/generate', null, { params: { year, month } })
      setModalOpen(false)
      openPeriod(res.data)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: e.response?.data?.message ?? 'Dönem oluşturulamadı' })
    } finally {
      setCreating(false)
    }
  }

  const columns: ColumnDef<PayrollPeriod>[] = [
    {
      key: 'period',
      header: 'Dönem',
      accessor: (p) => periodLabel(p),
      filterType: 'text',
      width: '160px',
      render: (p) => (
        <button type="button" className="doc-number-badge" onClick={() => openPeriod(p)}>
          {periodLabel(p)}
        </button>
      ),
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (p) => (p.status === 'POSTED_TO_FINANCE' ? 'Tahakkuk Etti' : 'Bekliyor'),
      filterType: 'enum',
      enumOptions: ['Tahakkuk Etti', 'Bekliyor'],
      width: '150px',
      render: (p) => (
        <span className={`status-badge ${p.status === 'POSTED_TO_FINANCE' ? 'status-approved' : 'status-pending'}`}>
          {p.status === 'POSTED_TO_FINANCE' ? 'TAHAKKUK ETTİ' : 'BEKLİYOR'}
        </span>
      ),
    },
    {
      key: 'employeeCount',
      header: 'Personel Sayısı',
      accessor: (p) => p.lines?.length ?? 0,
      filterType: 'numberRange',
      width: '140px',
      render: (p) => <span style={{ display: 'block', textAlign: 'right' }}>{p.lines?.length ?? 0}</span>,
    },
    {
      key: 'totalEmployerCost',
      header: 'Toplam İşveren Maliyeti',
      accessor: (p) => (p.lines ?? []).reduce((sum, l) => sum + l.employerCost, 0),
      filterType: 'numberRange',
      width: '180px',
      render: (p) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney((p.lines ?? []).reduce((sum, l) => sum + l.employerCost, 0))} TRY</span>,
    },
    {
      key: 'totalNetPayable',
      header: 'Ödenecek Net',
      accessor: (p) => (p.lines ?? []).reduce((sum, l) => sum + l.netPayable, 0),
      filterType: 'numberRange',
      width: '160px',
      render: (p) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney((p.lines ?? []).reduce((sum, l) => sum + l.netPayable, 0))} TRY</span>,
    },
    {
      key: 'postedAt',
      header: 'Tahakkuk Tarihi',
      accessor: (p) => p.postedAt ?? '-',
      filterType: 'dateRange',
      width: '150px',
      render: (p) => (p.postedAt ? new Date(p.postedAt).toLocaleDateString('tr-TR') : '-'),
    },
    {
      key: 'attendanceStatus',
      header: 'Puantaj Durumu',
      accessor: (p) => {
        const total = p.lines?.length ?? 0
        const attended = attendanceCountByPeriod.get(p.id!) ?? 0
        return `${attended}/${total}`
      },
      filterType: 'text',
      width: '150px',
      render: (p) => {
        const total = p.lines?.length ?? 0
        const attended = attendanceCountByPeriod.get(p.id!) ?? 0
        const complete = total > 0 && attended >= total
        return (
          <span className={`status-badge ${complete ? 'status-approved' : 'status-pending'}`}>
            {attended}/{total}
          </span>
        )
      },
    },
  ]

  const sortedPeriods = useMemo(
    () => [...periods].sort((a, b) => b.periodYear - a.periodYear || b.periodMonth - a.periodMonth),
    [periods],
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Aylık Bordro & Maaş Tahakkuk Listesi']}
        title="Aylık Bordro & Maaş Tahakkuk Listesi"
        badge={{ icon: Wallet, text: 'Bordro Yönetimi' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Dönem Oluştur
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={sortedPeriods}
        columns={columns}
        getRowId={(p) => p.id!}
        searchPlaceholder="Dönem ara..."
        storageKey="table_payroll_periods_v1"
        emptyMessage="Henüz oluşturulmuş bir dönem yok."
        emptyAction={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Dönem Oluştur
          </button>
        }
      />
      {modalOpen && (
        <Modal title="Yeni Bordro Dönemi" onClose={() => setModalOpen(false)}>
          <div className="form-grid-2">
            <label>
              Yıl
              <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
                {[now.getFullYear() - 1, now.getFullYear(), now.getFullYear() + 1].map((y) => (
                  <option key={y} value={y}>{y}</option>
                ))}
              </select>
            </label>
            <label>
              Ay
              <select value={month} onChange={(e) => setMonth(Number(e.target.value))}>
                {MONTH_LABELS.map((label, i) => (
                  <option key={label} value={i + 1}>{label}</option>
                ))}
              </select>
            </label>
          </div>
          <p className="form-hint">
            Bu dönem için zaten bir kayıt varsa doğrudan açılır; yoksa aktif personelden yeni bir dönem oluşturulur.
          </p>
          <div className="card-actions">
            <button type="button" className="btn btn-primary" onClick={createOrOpen} disabled={creating}>
              {creating ? 'Oluşturuluyor…' : 'Oluştur / Aç'}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
