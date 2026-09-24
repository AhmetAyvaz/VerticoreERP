import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Employee, LeaveRequest } from '../../api/types'
import { CheckCircle2, Palmtree, XCircle } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { DateField } from '../../components/DateField'
import { IfPageAction } from '../../components/PermissionGuard'

const STATUS_LABELS: Record<string, string> = { BEKLIYOR: 'Bekliyor', ONAYLANDI: 'Onaylandı', REDDEDILDI: 'Reddedildi' }
const STATUS_BADGE: Record<string, string> = { BEKLIYOR: 'status-pending', ONAYLANDI: 'status-approved', REDDEDILDI: 'status-cancelled' }

const emptyForm = { employeeId: 0, leaveType: '', startDate: '', endDate: '', reason: '' }

/**
 * bkz. "İNSAN KAYNAKLARI İŞLEMLER EKRANLARI REFACTORING & SADELEŞTİRME" master prompt bölüm
 * 1.B - KPI özet kartları ve gelişmiş filtre barı KALDIRILDI (bu ikisi artık yalnızca İnsan
 * Kaynakları > Raporlar altındaki rapor ekranlarına özgüdür). Bu sayfa artık salt operasyonel
 * bir kayıt yönetim ekranı: başlık + [+ Yeni Ekle] + tablo.
 *
 * <p>Hak ediş bakiyesi/hafta sonu-tatil düşümü backend'de (bkz. {@code LeaveRequestService}/
 * {@code LeaveCalendarService}) hesaplanır - bu sayfa yalnızca sonucu (netDays, hata mesajı)
 * gösterir.
 */
export function LeaveRequestsPage() {
  const [leaveRequests, setLeaveRequests] = useState<LeaveRequest[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const { showNotification } = useNotification()

  const [showModal, setShowModal] = useState(false)
  const [form, setForm] = useState(emptyForm)

  const { items: leaveTypeItems } = useMasterData('HR_LEAVE_TYPE')
  const leaveTypeLabel = (code: string) => leaveTypeItems.find((it) => masterDataValue(it) === code)?.name ?? code

  const load = () => {
    Promise.all([apiClient.get<LeaveRequest[]>('/api/hr/leave-requests'), apiClient.get<Employee[]>('/api/hr/employees')]).then(([lr, emp]) => {
      setLeaveRequests(lr.data)
      setEmployees(emp.data)
    })
  }

  useEffect(load, [])

  const openNew = () => {
    setForm(emptyForm)
    setShowModal(true)
  }

  const closeModal = () => {
    setShowModal(false)
  }

  const save = async () => {
    try {
      await apiClient.post('/api/hr/leave-requests', form)
      showNotification({ type: 'success', title: 'İzin Talebi Oluşturuldu', message: 'İzin talebi başarıyla oluşturuldu.' })
      closeModal()
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'İzin Talebi Oluşturulamadı', message: message ?? 'İzin talebi oluşturulamadı' })
    }
  }

  const approve = async (lr: LeaveRequest) => {
    try {
      await apiClient.post(`/api/hr/leave-requests/${lr.id}/approve`)
      showNotification({ type: 'success', title: 'İzin Talebi Onaylandı', message: 'İzin talebi onaylandı.' })
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'İzin Talebi Onaylanamadı', message: message ?? 'İzin talebi onaylanamadı' })
    }
  }

  const reject = async (lr: LeaveRequest) => {
    try {
      await apiClient.post(`/api/hr/leave-requests/${lr.id}/reject`)
      showNotification({ type: 'success', title: 'İzin Talebi Reddedildi', message: 'İzin talebi reddedildi.' })
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'İzin Talebi Reddedilemedi', message: message ?? 'İzin talebi reddedilemedi' })
    }
  }

  const columns: ColumnDef<LeaveRequest>[] = [
    { key: 'employeeName', header: 'Personel', accessor: (lr) => lr.employeeName ?? '-', filterType: 'text' },
    { key: 'leaveType', header: 'İzin Türü', accessor: (lr) => leaveTypeLabel(lr.leaveType), filterType: 'text', width: '160px' },
    { key: 'startDate', header: 'Başlangıç', accessor: (lr) => lr.startDate, filterType: 'dateRange', width: '130px' },
    { key: 'endDate', header: 'Bitiş', accessor: (lr) => lr.endDate, filterType: 'dateRange', width: '130px' },
    {
      key: 'totalDays', header: 'Toplam Gün', accessor: (lr) => lr.totalDays, width: '110px',
      render: (lr) => <span style={{ display: 'block', textAlign: 'right' }}>{lr.totalDays}</span>,
    },
    {
      key: 'netDays', header: 'Net Gün', accessor: (lr) => lr.netDays, width: '100px',
      render: (lr) => <span style={{ display: 'block', textAlign: 'right', fontWeight: 600 }}>{lr.netDays}</span>,
    },
    {
      key: 'status', header: 'Durum', accessor: (lr) => STATUS_LABELS[lr.status ?? ''] ?? lr.status ?? '-',
      filterType: 'enum', enumOptions: Object.values(STATUS_LABELS), width: '130px',
      render: (lr) => <span className={`status-badge ${STATUS_BADGE[lr.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[lr.status ?? ''] ?? lr.status}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'İzin Talepleri Listesi']}
        title="İzin Talepleri Listesi"
        badge={{ icon: Palmtree, text: 'İzin Yönetimi' }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Ekle
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={leaveRequests}
        columns={columns}
        getRowId={(lr) => lr.id!}
        searchPlaceholder="Personel / izin türü ara..."
        storageKey="table_leave_requests_v1"
        renderRowActions={(lr) =>
          lr.status === 'BEKLIYOR' ? (
            <>
              <button type="button" title="Onayla" onClick={() => approve(lr)}>
                <CheckCircle2 size={16} />
              </button>
              <button type="button" title="Reddet" onClick={() => reject(lr)}>
                <XCircle size={16} />
              </button>
            </>
          ) : null
        }
      />

      {showModal && (
        <Modal title="Yeni İzin Talebi" onClose={closeModal}>
          <div className="card-field-grid">
            <label>
              Personel *
              <select value={form.employeeId} onChange={(e) => setForm({ ...form, employeeId: Number(e.target.value) })}>
                <option value={0}>Seçiniz</option>
                {employees
                  .filter((e) => e.status === 'ACTIVE')
                  .map((e) => (
                    <option key={e.id} value={e.id}>
                      {e.fullName} {e.remainingAnnualLeaveDays != null ? `(Kalan Yıllık: ${e.remainingAnnualLeaveDays} gün)` : ''}
                    </option>
                  ))}
              </select>
            </label>
            <label>
              İzin Türü *
              <select value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value })} required>
                <option value="">Seçiniz</option>
                {withPreservedValue(leaveTypeItems, form.leaveType).map((it) => (
                  <option key={masterDataValue(it)} value={masterDataValue(it)}>
                    {it.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Başlangıç Tarihi *
              <DateField value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} />
            </label>
            <label>
              Bitiş Tarihi *
              <DateField value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <input type="text" value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={closeModal}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={save}>
              Kaydet
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
