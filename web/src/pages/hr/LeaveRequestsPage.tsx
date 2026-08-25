import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Employee, LeaveRequest } from '../../api/types'
import { Calendar, CheckCircle2, Clock, FileSpreadsheet, Palmtree, Printer, XCircle } from 'lucide-react'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv } from '../../utils/reportExport'

const LEAVE_TYPE_LABELS: Record<string, string> = { YILLIK: 'Yıllık İzin', MAZERET: 'Mazeret', HASTALIK_RAPORU: 'Hastalık/Rapor', UCRETSIZ: 'Ücretsiz' }
const STATUS_LABELS: Record<string, string> = { BEKLIYOR: 'Bekliyor', ONAYLANDI: 'Onaylandı', REDDEDILDI: 'Reddedildi' }
const STATUS_BADGE: Record<string, string> = { BEKLIYOR: 'status-pending', ONAYLANDI: 'status-approved', REDDEDILDI: 'status-cancelled' }

const emptyForm = { employeeId: 0, leaveType: 'YILLIK' as LeaveRequest['leaveType'], startDate: '', endDate: '', reason: '' }

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B (İzin Talepleri Listesi).
 * Hak ediş bakiyesi/hafta sonu-tatil düşümü backend'de (bkz. {@code LeaveRequestService}/
 * {@code LeaveCalendarService}) hesaplanır - bu sayfa yalnızca sonucu (netDays, hata mesajı)
 * gösterir.
 */
export function LeaveRequestsPage() {
  const [leaveRequests, setLeaveRequests] = useState<LeaveRequest[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  const [employeeFilter, setEmployeeFilter] = useState('')
  const [leaveTypeFilter, setLeaveTypeFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [dateFrom, setDateFrom] = useState('')
  const [dateTo, setDateTo] = useState('')

  const [showModal, setShowModal] = useState(false)
  const [form, setForm] = useState(emptyForm)

  const load = () => {
    setLoading(true)
    Promise.all([apiClient.get<LeaveRequest[]>('/api/hr/leave-requests'), apiClient.get<Employee[]>('/api/hr/employees')])
      .then(([lr, emp]) => {
        setLeaveRequests(lr.data)
        setEmployees(emp.data)
      })
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const clearFilters = () => {
    setEmployeeFilter('')
    setLeaveTypeFilter('')
    setStatusFilter('')
    setDateFrom('')
    setDateTo('')
  }

  const filteredRequests = useMemo(() => {
    return leaveRequests.filter((lr) => {
      if (employeeFilter && String(lr.employeeId) !== employeeFilter) return false
      if (leaveTypeFilter && lr.leaveType !== leaveTypeFilter) return false
      if (statusFilter && lr.status !== statusFilter) return false
      if (dateFrom && lr.endDate < dateFrom) return false
      if (dateTo && lr.startDate > dateTo) return false
      return true
    })
  }, [leaveRequests, employeeFilter, leaveTypeFilter, statusFilter, dateFrom, dateTo])

  const kpi = useMemo(() => {
    const today = new Date().toISOString().slice(0, 10)
    const now = new Date()
    const thisMonthStart = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-01`
    return {
      pending: leaveRequests.filter((lr) => lr.status === 'BEKLIYOR').length,
      usedThisMonth: leaveRequests
        .filter((lr) => lr.status === 'ONAYLANDI' && lr.startDate >= thisMonthStart)
        .reduce((sum, lr) => sum + (lr.netDays ?? 0), 0),
      onLeaveToday: leaveRequests.filter((lr) => lr.status === 'ONAYLANDI' && lr.startDate <= today && lr.endDate >= today).length,
      rejected: leaveRequests.filter((lr) => lr.status === 'REDDEDILDI').length,
    }
  }, [leaveRequests])

  const openNew = () => {
    setForm(emptyForm)
    setError('')
    setShowModal(true)
  }

  const closeModal = () => {
    setShowModal(false)
    setError('')
  }

  const save = async () => {
    setError('')
    try {
      await apiClient.post('/api/hr/leave-requests', form)
      closeModal()
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setError(message ?? 'İzin talebi oluşturulamadı')
    }
  }

  const approve = async (lr: LeaveRequest) => {
    await apiClient.post(`/api/hr/leave-requests/${lr.id}/approve`)
    load()
  }

  const reject = async (lr: LeaveRequest) => {
    await apiClient.post(`/api/hr/leave-requests/${lr.id}/reject`)
    load()
  }

  const exportCsv = () =>
    exportRowsAsCsv(
      `izin_talepleri_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Personel', 'İzin Türü', 'Başlangıç', 'Bitiş', 'Toplam Gün', 'Net Gün', 'Durum'],
      filteredRequests.map((lr) => [
        lr.employeeName ?? '',
        LEAVE_TYPE_LABELS[lr.leaveType] ?? lr.leaveType,
        lr.startDate,
        lr.endDate,
        lr.totalDays ?? 0,
        lr.netDays ?? 0,
        STATUS_LABELS[lr.status ?? ''] ?? '',
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Insan Kaynaklari', 'Islemler', 'Izin Talepleri Listesi']}
        title="Izin Talepleri Listesi"
        badge={{ icon: Palmtree, text: 'Izin Yonetimi' }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Ekle
          </button>
        }
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Personel Sec
            <select value={employeeFilter} onChange={(e) => setEmployeeFilter(e.target.value)}>
              <option value="">Tumu</option>
              {employees.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.fullName}
                </option>
              ))}
            </select>
          </label>
          <label>
            Izin Turu
            <select value={leaveTypeFilter} onChange={(e) => setLeaveTypeFilter(e.target.value)}>
              <option value="">Tumu</option>
              {Object.entries(LEAVE_TYPE_LABELS).map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Onay Durumu
            <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="">Tumu</option>
              {Object.entries(STATUS_LABELS).map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Baslangic
            <input type="date" value={dateFrom} onChange={(e) => setDateFrom(e.target.value)} />
          </label>
          <label>
            Bitis
            <input type="date" value={dateTo} onChange={(e) => setDateTo(e.target.value)} />
          </label>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yukleniyor…' : 'Getir'}
          </button>
          <button type="button" className="btn btn-secondary" onClick={clearFilters}>
            Filtreleri Temizle
          </button>
          <div className="report-toolbar-actions no-print">
            <button type="button" className="btn btn-secondary" onClick={exportCsv} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet">
              <Printer size={14} /> PDF
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()}>
              <Printer size={14} /> Yazdir
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-yellow">
                <Clock size={13} />
              </span>
              Bekleyen Izin Talepleri
            </div>
            <div className="kpi-card-value">{kpi.pending}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Calendar size={13} />
              </span>
              Bu Ay Kullanilan Izin
            </div>
            <div className="kpi-card-value">{kpi.usedThisMonth} Gun</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Palmtree size={13} />
              </span>
              Bugun Izinli Olanlar
            </div>
            <div className="kpi-card-value">{kpi.onLeaveToday}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <XCircle size={12} /> Reddedilen Talepler
            </div>
            <div className="kpi-card-value">{kpi.rejected}</div>
          </div>
        </div>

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
                <th className="no-print" style={{ textAlign: 'center' }}>
                  Islemler
                </th>
              </tr>
            </thead>
            <tbody>
              {filteredRequests.length === 0 && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayit bulunamadi.
                  </td>
                </tr>
              )}
              {filteredRequests.map((lr) => (
                <tr key={lr.id}>
                  <td>{lr.employeeName}</td>
                  <td>{LEAVE_TYPE_LABELS[lr.leaveType] ?? lr.leaveType}</td>
                  <td style={{ textAlign: 'center' }}>{lr.startDate}</td>
                  <td style={{ textAlign: 'center' }}>{lr.endDate}</td>
                  <td style={{ textAlign: 'center' }}>{lr.totalDays}</td>
                  <td style={{ textAlign: 'center' }}>
                    <strong>{lr.netDays}</strong>
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${STATUS_BADGE[lr.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[lr.status ?? ''] ?? lr.status}</span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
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
      </div>

      {showModal && (
        <Modal title="Yeni Izin Talebi" onClose={closeModal}>
          {error && <p className="form-error">{error}</p>}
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
              <select value={form.leaveType} onChange={(e) => setForm({ ...form, leaveType: e.target.value as LeaveRequest['leaveType'] })}>
                {Object.entries(LEAVE_TYPE_LABELS).map(([k, label]) => (
                  <option key={k} value={k}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Baslangic Tarihi *
              <input type="date" value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} />
            </label>
            <label>
              Bitis Tarihi *
              <input type="date" value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} />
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
