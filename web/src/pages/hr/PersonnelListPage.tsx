import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Employee, MasterDataItem } from '../../api/types'
import { Pencil, UserCheck, UserMinus, Users } from 'lucide-react'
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
 * sorgusu çalıştırılmaz).
 *
 * <p>bkz. GÖREV bölüm 4 - "İşlemler" sütunu artık metin butonları yerine ikonik (Pencil/
 * UserMinus/UserCheck) tasarımdadır (bkz. index.css `.icon-btn-edit`/`.icon-btn-danger`/
 * `.icon-btn-success` - GÖREV'in Tailwind renk şemasının bu projenin CSS custom-property
 * sistemine çevirisi).
 */
export function PersonnelListPage() {
  const navigate = useNavigate()
  const [employees, setEmployees] = useState<Employee[]>([])
  const [search, setSearch] = useState('')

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

  const filteredEmployees = useMemo(() => {
    const term = search.trim().toLowerCase()
    if (!term) return employees
    return employees.filter(
      (e) => e.fullName.toLowerCase().includes(term) || e.tckn?.includes(term) || e.employeeNo?.toLowerCase().includes(term),
    )
  }, [employees, search])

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
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: message ?? 'Personel isten cikarilamadi' })
    }
  }

  const reactivate = async (e: Employee) => {
    await apiClient.post(`/api/hr/employees/${e.id}/reactivate`)
    load()
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Personel Listesi']}
        title="Personel Listesi"
        badge={{ icon: Users, text: 'Ozluk Yonetimi' }}
        actions={
          <PermissionGuard permission="HR.EMPLOYEES.CREATE">
            <button type="button" className="btn btn-primary" onClick={() => navigate('/hr/operations/employees/create')}>
              + Yeni Ekle
            </button>
          </PermissionGuard>
        }
      />

      <input
        type="text"
        placeholder="Ad, TC No veya Sicil No ile ara..."
        value={search}
        onChange={(e) => setSearch(e.target.value)}
        style={{ maxWidth: '320px', marginBottom: 'var(--space-4)' }}
      />

      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>Sicil No</th>
              <th>Ad Soyad</th>
              <th>Departman</th>
              <th>Unvan</th>
              <th style={{ textAlign: 'center' }}>Calisma Turu</th>
              <th style={{ textAlign: 'center' }}>Ise Giris Tarihi</th>
              <th style={{ textAlign: 'center' }}>Durum</th>
              <th style={{ textAlign: 'right' }}>Net Maas</th>
              <th style={{ textAlign: 'center' }}>Islemler</th>
            </tr>
          </thead>
          <tbody>
            {filteredEmployees.length === 0 && (
              <tr>
                <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                  Kayit bulunamadi.
                </td>
              </tr>
            )}
            {filteredEmployees.map((e) => (
              <tr key={e.id}>
                <td>{e.employeeNo}</td>
                <td>
                  <a
                    href="#"
                    onClick={(ev) => {
                      ev.preventDefault()
                      navigate(`/hr/operations/employees/${e.id}/edit`)
                    }}
                  >
                    {e.fullName}
                  </a>
                </td>
                <td>{masterDataLabel(departmentItems, e.department)}</td>
                <td>{masterDataLabel(titleItems, e.jobTitle)}</td>
                <td style={{ textAlign: 'center' }}>{masterDataLabel(employmentTypeItems, e.employmentType)}</td>
                <td style={{ textAlign: 'center' }}>{e.hireDate}</td>
                <td style={{ textAlign: 'center' }}>
                  <span className={`status-badge ${e.status === 'ACTIVE' ? 'status-approved' : 'status-default'}`}>
                    {e.status === 'ACTIVE' ? 'AKTIF' : 'PASIF'}
                  </span>
                </td>
                <td style={{ textAlign: 'right' }}>{formatMoney(e.baseNetSalary)}</td>
                <td style={{ textAlign: 'center' }}>
                  <button type="button" className="icon-btn-lg icon-btn-edit" onClick={() => navigate(`/hr/operations/employees/${e.id}/edit`)} title="Duzenle">
                    <Pencil size={16} />
                  </button>{' '}
                  {e.status === 'ACTIVE' ? (
                    <button type="button" className="icon-btn-lg icon-btn-danger" onClick={() => openTerminate(e)} title="Isten Cikar">
                      <UserMinus size={16} />
                    </button>
                  ) : (
                    <button type="button" className="icon-btn-lg icon-btn-success" onClick={() => reactivate(e)} title="Aktiflestir">
                      <UserCheck size={16} />
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {terminatingEmployee && (
        <Modal title={`Isten Cikar - ${terminatingEmployee.fullName}`} onClose={closeTerminate}>
          <div className="form-grid-2">
            <label>
              Isten Cikis Tarihi
              <DateField value={terminationDate} onChange={(e) => setTerminationDate(e.target.value)} />
            </label>
            <label className="form-col-span-2">
              Neden
              <textarea value={terminationReason} onChange={(e) => setTerminationReason(e.target.value)} rows={3} placeholder="Istifa, fesih, emeklilik vb." />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={closeTerminate}>
              Vazgec
            </button>
            <button type="button" className="btn btn-danger" onClick={confirmTerminate}>
              Isten Cikar
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
