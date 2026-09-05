import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Employee, LeaveRequest } from '../../api/types'
import { CheckCircle2, Palmtree, XCircle } from 'lucide-react'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { DateField } from '../../components/DateField'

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

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'İzin Talepleri Listesi']}
        title="Izin Talepleri Listesi"
        badge={{ icon: Palmtree, text: 'Izin Yonetimi' }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Ekle
          </button>
        }
      />

      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Personel</th>
              <th>Izin Turu</th>
              <th style={{ textAlign: 'center' }}>Baslangic</th>
              <th style={{ textAlign: 'center' }}>Bitis</th>
              <th style={{ textAlign: 'center' }}>Toplam Gun</th>
              <th style={{ textAlign: 'center' }}>Net Gun</th>
              <th style={{ textAlign: 'center' }}>Durum</th>
              <th style={{ textAlign: 'center' }}>Islemler</th>
            </tr>
          </thead>
          <tbody>
            {leaveRequests.length === 0 && (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Kayit bulunamadi.
                </td>
              </tr>
            )}
            {leaveRequests.map((lr) => (
              <tr key={lr.id}>
                <td>{lr.employeeName}</td>
                <td>{leaveTypeLabel(lr.leaveType)}</td>
                <td style={{ textAlign: 'center' }}>{lr.startDate}</td>
                <td style={{ textAlign: 'center' }}>{lr.endDate}</td>
                <td style={{ textAlign: 'center' }}>{lr.totalDays}</td>
                <td style={{ textAlign: 'center' }}>
                  <strong>{lr.netDays}</strong>
                </td>
                <td style={{ textAlign: 'center' }}>
                  <span className={`status-badge ${STATUS_BADGE[lr.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[lr.status ?? ''] ?? lr.status}</span>
                </td>
                <td style={{ textAlign: 'center' }}>
                  {lr.status === 'BEKLIYOR' && (
                    <>
                      <button type="button" className="btn btn-secondary" onClick={() => approve(lr)} title="Onayla">
                        <CheckCircle2 size={14} />
                      </button>{' '}
                      <button type="button" className="btn btn-secondary" onClick={() => reject(lr)} title="Reddet">
                        <XCircle size={14} />
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {showModal && (
        <Modal title="Yeni Izin Talebi" onClose={closeModal}>
          <div className="card-field-grid">
            <label>
              Personel *
              <select value={form.employeeId} onChange={(e) => setForm({ ...form, employeeId: Number(e.target.value) })}>
                <option value={0}>Seciniz</option>
                {employees
                  .filter((e) => e.status === 'ACTIVE')
                  .map((e) => (
                    <option key={e.id} value={e.id}>
                      {e.fullName} {e.remainingAnnualLeaveDays != null ? `(Kalan Yillik: ${e.remainingAnnualLeaveDays} gun)` : ''}
                    </option>
                  ))}
              </select>
            </label>
            <label>
              Izin Turu *
              <select value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value })} required>
                <option value="">Seciniz</option>
                {withPreservedValue(leaveTypeItems, form.leaveType).map((it) => (
                  <option key={masterDataValue(it)} value={masterDataValue(it)}>
                    {it.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Baslangic Tarihi *
              <DateField value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} />
            </label>
            <label>
              Bitis Tarihi *
              <DateField value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} />
            </label>
            <label className="form-col-span-2">
              Aciklama
              <input type="text" value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={closeModal}>
              Vazgec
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
