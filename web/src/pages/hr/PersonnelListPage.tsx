import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Employee, MasterDataItem } from '../../api/types'
import { Pencil, UserCheck, UserMinus, Users } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { formatMoney } from '../../utils/reportExport'
import { masterDataValue, useMasterData } from '../../hooks/useMasterData'
import { DateField } from '../../components/DateField'

/** bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt
 * bölüm 3.A - Departman/Ünvan/Çalışma Türü artık HR_DEPARTMENT/HR_JOB_TITLE/
 * HR_EMPLOYMENT_TYPE master verisinden (bkz. useMasterData) beslenir; Fatura Senaryosu
 * etiket çözümlemesiyle (bkz. InvoiceListPage.tsx invoiceProfileLabel) AYNI desen -
 * `Invoice.invoiceProfile` GİBİ, buradaki değer de KODU (code) saklar, tabloda okunabilir
 * `name`e çevrilir. */
function masterDataLabel(items: MasterDataItem[], value?: string): string {
  if (!value) return '-'
  const match = items.find((it) => masterDataValue(it) === value)
  return match ? match.name : value
}

/**
 * bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 1 - Personel Ekle/Düzenle Modal (Pop-up) mimarisi TAMAMEN kaldırıldı; artık müstakil
 * tam sayfa rotalar (bkz. EmployeeFormPage.tsx, `/hr/operations/employees/create` ve `/:id/edit`)
 * kullanılır - "İşten Çıkarma (Soft-Delete Guard)" - bu ekranda HİÇBİR "Sil" aksiyonu YOK,
 * yalnızca "İşten Çıkar" (bkz. `EmployeeService#terminate` - backend'de de HİÇBİR DELETE
 * sorgusu çalıştırılmaz). BU SAYFANIN MİMARİSİ BİLİNÇLİ OLARAK Modal'A ÇEVRİLMEDİ - tam sayfa
 * form akışı (yukarıdaki yorum) korunur.
 *
 * <p>bkz. UI Standardizasyon turu - plain `<table>` `DataTable` bileşenine çevrildi (arama/
 * filtre satırı + kolon yönetimi otomatik gelir); Ad Soyad hücresindeki link KALDIRILDI (tek
 * düzenleme yolu artık İşlemler kolonundaki kalem ikonu); Personel No YENİ, salt-okunur bir
 * liste kolonu olarak eklendi (backend: madde V204 `personnel_no`), Sicil No ile Ad Soyad'ın
 * sırası kullanıcı isteğiyle değiştirildi (Personel No, Ad Soyad, Sicil No, ...). */
export function PersonnelListPage() {
  const navigate = useNavigate()
  const [employees, setEmployees] = useState<Employee[]>([])

  // bkz. GÖREV bölüm 4 - "İşten Çıkar" butonu artık yalnızca window.confirm DEĞİL, tarih VE
  // neden alan bir onay popup'ı açar (bkz. terminatingEmployee/terminationForm).
  const [terminatingEmployee, setTerminatingEmployee] = useState<Employee | null>(null)
  const [terminationDate, setTerminationDate] = useState('')
  const [terminationReason, setTerminationReason] = useState('')
  const { showNotification } = useNotification()

  const { items: departmentItems } = useMasterData('HR_DEPARTMENT')
  const { items: titleItems } = useMasterData('HR_JOB_TITLE')
  const { items: employmentTypeItems } = useMasterData('HR_EMPLOYMENT_TYPE')

  const load = () => {
    apiClient.get<Employee[]>('/api/hr/employees').then((res) => setEmployees(res.data))
  }

  useEffect(load, [])

  const openTerminate = (e: Employee) => {
    setTerminatingEmployee(e)
    setTerminationDate(new Date().toISOString().slice(0, 10))
    setTerminationReason('')
  }

  const closeTerminate = () => setTerminatingEmployee(null)

  const confirmTerminate = async () => {
    if (!terminatingEmployee?.id) return
    try {
      await apiClient.post(`/api/hr/employees/${terminatingEmployee.id}/terminate`, null, {
        params: { terminationDate: terminationDate || undefined, reason: terminationReason || undefined },
      })
      showNotification({ type: 'success', title: 'Personel İşten Çıkarıldı', message: `${terminatingEmployee.fullName} işten çıkarıldı.` })
      closeTerminate()
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: message ?? 'Personel işten cikarilamadi' })
    }
  }

  const reactivate = async (e: Employee) => {
    await apiClient.post(`/api/hr/employees/${e.id}/reactivate`)
    load()
  }

  const columns: ColumnDef<Employee>[] = [
    { key: 'personnelNo', header: 'Personel No', accessor: (e) => e.personnelNo ?? '-', filterType: 'text', width: '130px' },
    { key: 'fullName', header: 'Ad Soyad', accessor: (e) => e.fullName, filterType: 'text', width: 'minmax(180px, 1.4fr)' },
    { key: 'employeeNo', header: 'Sicil No', accessor: (e) => e.employeeNo ?? '-', filterType: 'text', width: '130px' },
    { key: 'department', header: 'Departman', accessor: (e) => masterDataLabel(departmentItems, e.department), filterType: 'text' },
    { key: 'jobTitle', header: 'Unvan', accessor: (e) => masterDataLabel(titleItems, e.jobTitle), filterType: 'text' },
    { key: 'employmentType', header: 'Çalışma Türü', accessor: (e) => masterDataLabel(employmentTypeItems, e.employmentType), filterType: 'text' },
    { key: 'hireDate', header: 'İşe Giriş Tarihi', accessor: (e) => e.hireDate, filterType: 'dateRange', width: '150px' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (e) => (e.status === 'ACTIVE' ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '110px',
      render: (e) => (
        <span className={`status-badge ${e.status === 'ACTIVE' ? 'status-approved' : 'status-default'}`}>
          {e.status === 'ACTIVE' ? 'AKTİF' : 'PASİF'}
        </span>
      ),
    },
    {
      key: 'baseNetSalary',
      header: 'Net Maaş',
      accessor: (e) => e.baseNetSalary ?? 0,
      filterType: 'numberRange',
      width: '130px',
      render: (e) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(e.baseNetSalary)}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Personel Listesi']}
        title="Personel Listesi"
        badge={{ icon: Users, text: 'Özlük Yönetimi' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <ExcelDataOperationsDropdown entityKey="EMPLOYEES" entityLabel="Personel" onImported={load} />
            <PermissionGuard permission="HR.EMPLOYEES.CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/hr/operations/employees/create')}>
                + Yeni Ekle
              </button>
            </PermissionGuard>
          </div>
        }
      />

      <DataTable
        rows={employees}
        columns={columns}
        getRowId={(e) => e.id!}
        searchPlaceholder="Ad, TC No, Sicil No veya Personel No ile ara..."
        storageKey="table_personnel_v1"
        renderRowActions={(e) => (
          <>
            <button type="button" title="Düzenle" onClick={() => navigate(`/hr/operations/employees/${e.id}/edit`)}>
              <Pencil size={16} />
            </button>
            {e.status === 'ACTIVE' ? (
              <button type="button" title="İşten Çıkar" onClick={() => openTerminate(e)}>
                <UserMinus size={16} />
              </button>
            ) : (
              <button type="button" title="Aktifleştir" onClick={() => reactivate(e)}>
                <UserCheck size={16} />
              </button>
            )}
          </>
        )}
      />

      {terminatingEmployee && (
        <Modal title={`İşten Çıkar - ${terminatingEmployee.fullName}`} onClose={closeTerminate}>
          <div className="form-grid-2">
            <label>
              İşten Çıkış Tarihi
              <DateField value={terminationDate} onChange={(e) => setTerminationDate(e.target.value)} />
            </label>
            <label className="form-col-span-2">
              Neden
              <textarea value={terminationReason} onChange={(e) => setTerminationReason(e.target.value)} rows={3} placeholder="İstifa, fesih, emeklilik vb." />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={closeTerminate}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-danger" onClick={confirmTerminate}>
              İşten Çıkar
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
