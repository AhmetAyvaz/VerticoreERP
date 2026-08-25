import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Employee, EmployeeDocument } from '../../api/types'
import { Banknote, FileSpreadsheet, Paperclip, Printer, Trash2, UserCheck, UserPlus, Users, Upload } from 'lucide-react'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { sanitizeIban } from '../../utils/iban'

const EMPLOYMENT_TYPE_LABELS: Record<string, string> = { TAM_ZAMANLI: 'Tam Zamanlı', YARI_ZAMANLI: 'Yarı Zamanlı', STAJYER: 'Stajyer' }
const DOC_TYPE_LABELS: Record<string, string> = { EHLIYET: 'Ehliyet', KIMLIK: 'Kimlik Fotokopisi', SOZLESME: 'İş Sözleşmesi', DIGER: 'Diğer' }

/** bkz. web/src/utils/iban.ts sanitizeIban - GÖREV bölüm 3.A "IBAN alanı TR formatı maskesi
 * içermelidir" (`TR00 0000 0000 0000 0000 0000 00`). Yalnızca GÖRÜNTÜLEME/girdi
 * formatlamasıdır - MOD97 doğrulaması bilinçli olarak KAPALI kalır (bkz. madde 72 "IBAN
 * Bypass"), depolanan değer her zaman `sanitizeIban` ile temizlenmiş haldedir. */
function formatIbanDisplay(raw: string): string {
  const clean = sanitizeIban(raw)
  return clean.replace(/(.{4})/g, '$1 ').trim()
}

const emptyForm: Employee = {
  fullName: '',
  hireDate: '',
  employmentType: 'TAM_ZAMANLI',
  status: 'ACTIVE',
  baseNetSalary: 0,
}

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
 * prompt bölüm 3.A (Personel Listesi / Özlük Yönetimi). "İşten Çıkarma (Soft-Delete Guard)" -
 * bu ekranda HİÇBİR "Sil" aksiyonu YOK, yalnızca "İşten Çıkar" (bkz. `EmployeeService#terminate`
 * - backend'de de HİÇBİR DELETE sorgusu çalıştırılmaz).
 */
export function PersonnelListPage() {
  const [employees, setEmployees] = useState<Employee[]>([])
  const [loading, setLoading] = useState(false)

  const [search, setSearch] = useState('')
  const [department, setDepartment] = useState('')
  const [employmentType, setEmploymentType] = useState('')
  const [status, setStatus] = useState('ACTIVE')

  const [editing, setEditing] = useState<Employee | null>(null)
  const [showModal, setShowModal] = useState(false)
  const [form, setForm] = useState<Employee>(emptyForm)
  const [documents, setDocuments] = useState<EmployeeDocument[]>([])
  const [uploadDocType, setUploadDocType] = useState('SOZLESME')

  const load = () => {
    setLoading(true)
    apiClient
      .get<Employee[]>('/api/hr/employees')
      .then((res) => setEmployees(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const clearFilters = () => {
    setSearch('')
    setDepartment('')
    setEmploymentType('')
    setStatus('ACTIVE')
  }

  const departments = useMemo(() => Array.from(new Set(employees.map((e) => e.department).filter(Boolean))) as string[], [employees])

  const filteredEmployees = useMemo(() => {
    const term = search.trim().toLowerCase()
    return employees.filter((e) => {
      if (term && !(e.fullName.toLowerCase().includes(term) || e.tckn?.includes(term) || e.employeeNo?.toLowerCase().includes(term))) return false
      if (department && e.department !== department) return false
      if (employmentType && e.employmentType !== employmentType) return false
      if (status !== 'ALL' && e.status !== status) return false
      return true
    })
  }, [employees, search, department, employmentType, status])

  const kpi = useMemo(() => {
    const now = new Date()
    const active = employees.filter((e) => e.status === 'ACTIVE')
    return {
      totalActive: active.length,
      hiredThisMonth: active.filter((e) => {
        const d = new Date(e.hireDate)
        return d.getFullYear() === now.getFullYear() && d.getMonth() === now.getMonth()
      }).length,
      onLeaveToday: active.filter((e) => e.onLeaveToday).length,
      totalNetSalary: active.reduce((sum, e) => sum + (e.baseNetSalary ?? 0), 0),
    }
  }, [employees])

  const openNew = () => {
    setEditing(null)
    setForm(emptyForm)
    setDocuments([])
    setShowModal(true)
  }

  const openEdit = (e: Employee) => {
    setEditing(e)
    setForm(e)
    setShowModal(true)
    apiClient.get<EmployeeDocument[]>(`/api/hr/employees/${e.id}/documents`).then((res) => setDocuments(res.data))
  }

  const closeModal = () => {
    setEditing(null)
    setForm(emptyForm)
    setDocuments([])
    setShowModal(false)
  }

  const save = async () => {
    const payload = { ...form, iban: form.iban ? sanitizeIban(form.iban) : undefined }
    if (editing?.id) {
      await apiClient.put(`/api/hr/employees/${editing.id}`, payload)
    } else {
      await apiClient.post('/api/hr/employees', payload)
    }
    closeModal()
    load()
  }

  const terminate = async (e: Employee) => {
    if (!window.confirm(`${e.fullName} işten çıkarılsın mı?`)) return
    await apiClient.post(`/api/hr/employees/${e.id}/terminate`)
    load()
  }

  const reactivate = async (e: Employee) => {
    await apiClient.post(`/api/hr/employees/${e.id}/reactivate`)
    load()
  }

  const uploadDocument = async (file: File) => {
    if (!editing?.id) return
    const formData = new FormData()
    formData.append('docType', uploadDocType)
    formData.append('file', file)
    await apiClient.post(`/api/hr/employees/${editing.id}/documents`, formData)
    const res = await apiClient.get<EmployeeDocument[]>(`/api/hr/employees/${editing.id}/documents`)
    setDocuments(res.data)
  }

  const deleteDocument = async (docId?: number) => {
    if (!docId) return
    await apiClient.delete(`/api/hr/documents/${docId}`)
    setDocuments((prev) => prev.filter((d) => d.id !== docId))
  }

  const exportCsv = () =>
    exportRowsAsCsv(
      `personel_listesi_${new Date().toISOString().slice(0, 10)}.csv`,
      ['Sicil No', 'Ad Soyad', 'Departman', 'Unvan', 'Çalışma Türü', 'İşe Giriş Tarihi', 'Durum', 'Net Maaş'],
      filteredEmployees.map((e) => [
        e.employeeNo ?? '',
        e.fullName,
        e.department ?? '',
        e.jobTitle ?? '',
        EMPLOYMENT_TYPE_LABELS[e.employmentType ?? ''] ?? '',
        e.hireDate,
        e.status ?? '',
        e.baseNetSalary ?? 0,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Insan Kaynaklari', 'Islemler', 'Personel Listesi']}
        title="Personel Listesi"
        badge={{ icon: Users, text: 'Ozluk Yonetimi' }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Ekle
          </button>
        }
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Personel Ara
            <input type="text" placeholder="Ad, TC No veya Sicil No..." value={search} onChange={(e) => setSearch(e.target.value)} />
          </label>
          <label>
            Departman
            <select value={department} onChange={(e) => setDepartment(e.target.value)}>
              <option value="">Tumu</option>
              {departments.map((d) => (
                <option key={d} value={d}>
                  {d}
                </option>
              ))}
            </select>
          </label>
          <label>
            Calisma Turu
            <select value={employmentType} onChange={(e) => setEmploymentType(e.target.value)}>
              <option value="">Tumu</option>
              <option value="TAM_ZAMANLI">Tam Zamanli</option>
              <option value="YARI_ZAMANLI">Yari Zamanli</option>
              <option value="STAJYER">Stajyer</option>
            </select>
          </label>
          <label>
            Durum
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="ACTIVE">Aktif</option>
              <option value="TERMINATED">Pasif</option>
              <option value="ALL">Tumu</option>
            </select>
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
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Users size={13} />
              </span>
              Toplam Aktif Personel
            </div>
            <div className="kpi-card-value">{kpi.totalActive}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <UserPlus size={13} />
              </span>
              Bu Ay Ise Girenler
            </div>
            <div className="kpi-card-value">{kpi.hiredThisMonth}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-yellow">
                <UserCheck size={13} />
              </span>
              Izinli / Raporlu Personel
            </div>
            <div className="kpi-card-value">{kpi.onLeaveToday}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Banknote size={13} />
              </span>
              Aylik Toplam Net Maas Hacmi
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalNetSalary)} TRY</div>
          </div>
        </div>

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
                <th className="no-print" style={{ textAlign: 'center' }}>
                  Islemler
                </th>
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
                        openEdit(e)
                      }}
                    >
                      {e.fullName}
                    </a>
                  </td>
                  <td>{e.department ?? '-'}</td>
                  <td>{e.jobTitle ?? '-'}</td>
                  <td style={{ textAlign: 'center' }}>{EMPLOYMENT_TYPE_LABELS[e.employmentType ?? ''] ?? '-'}</td>
                  <td style={{ textAlign: 'center' }}>{e.hireDate}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${e.status === 'ACTIVE' ? 'status-approved' : 'status-default'}`}>
                      {e.status === 'ACTIVE' ? 'AKTIF' : 'PASIF'}
                    </span>
                  </td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(e.baseNetSalary)}</td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    <button type="button" className="btn btn-secondary" onClick={() => openEdit(e)}>
                      Duzenle
                    </button>{' '}
                    {e.status === 'ACTIVE' ? (
                      <button type="button" className="btn btn-secondary" onClick={() => terminate(e)}>
                        Isten Cikar
                      </button>
                    ) : (
                      <button type="button" className="btn btn-secondary" onClick={() => reactivate(e)}>
                        Aktiflestir
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {showModal && (
        <Modal title={editing ? `Personel Duzenle - ${editing.fullName}` : 'Yeni Personel'} onClose={closeModal} wide>
          <div className="card-field-grid">
            <label>
              Ad Soyad *
              <input type="text" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
            </label>
            <label>
              Sicil No
              <input
                type="text"
                placeholder="Bos birakilirsa otomatik atanir"
                value={form.employeeNo ?? ''}
                onChange={(e) => setForm({ ...form, employeeNo: e.target.value })}
              />
            </label>
            <label>
              TC Kimlik No
              <input type="text" maxLength={11} value={form.tckn ?? ''} onChange={(e) => setForm({ ...form, tckn: e.target.value.replace(/\D/g, '') })} />
            </label>
            <label>
              IBAN
              <input
                type="text"
                placeholder="TR00 0000 0000 0000 0000 0000 00"
                value={formatIbanDisplay(form.iban ?? '')}
                onChange={(e) => setForm({ ...form, iban: sanitizeIban(e.target.value) })}
              />
            </label>
            <label>
              Departman
              <input type="text" value={form.department ?? ''} onChange={(e) => setForm({ ...form, department: e.target.value })} />
            </label>
            <label>
              Unvan
              <input type="text" value={form.jobTitle ?? ''} onChange={(e) => setForm({ ...form, jobTitle: e.target.value })} />
            </label>
            <label>
              Calisma Turu
              <select value={form.employmentType} onChange={(e) => setForm({ ...form, employmentType: e.target.value as Employee['employmentType'] })}>
                <option value="TAM_ZAMANLI">Tam Zamanli</option>
                <option value="YARI_ZAMANLI">Yari Zamanli</option>
                <option value="STAJYER">Stajyer</option>
              </select>
            </label>
            <label>
              Ise Giris Tarihi *
              <input type="date" value={form.hireDate} onChange={(e) => setForm({ ...form, hireDate: e.target.value })} />
            </label>
            <label>
              Net Maas
              <input
                type="number"
                step="0.01"
                value={form.baseNetSalary ?? 0}
                onChange={(e) => setForm({ ...form, baseNetSalary: Number(e.target.value) })}
              />
            </label>
            <label>
              Telefon
              <input type="text" value={form.phone ?? ''} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
            </label>
            <label>
              E-Posta
              <input type="text" value={form.email ?? ''} onChange={(e) => setForm({ ...form, email: e.target.value })} />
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

          {editing?.id && (
            <div style={{ marginTop: 'var(--space-5)', borderTop: '1px solid var(--color-border)', paddingTop: 'var(--space-4)' }}>
              <h4 style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', marginBottom: 'var(--space-3)' }}>
                <Paperclip size={15} /> Ekli Dosyalar (Ehliyet, Kimlik, Is Sozlesmesi)
              </h4>
              <div style={{ display: 'flex', gap: '0.5rem', marginBottom: 'var(--space-3)', alignItems: 'flex-end' }}>
                <label>
                  Belge Turu
                  <select value={uploadDocType} onChange={(e) => setUploadDocType(e.target.value)}>
                    {Object.entries(DOC_TYPE_LABELS).map(([k, label]) => (
                      <option key={k} value={k}>
                        {label}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="btn btn-secondary" style={{ cursor: 'pointer' }}>
                  <Upload size={14} /> Dosya Sec
                  <input
                    type="file"
                    style={{ display: 'none' }}
                    onChange={(e) => {
                      const file = e.target.files?.[0]
                      if (file) uploadDocument(file)
                      e.target.value = ''
                    }}
                  />
                </label>
              </div>
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Belge Turu</th>
                    <th>Dosya Adi</th>
                    <th style={{ textAlign: 'center' }}>Islemler</th>
                  </tr>
                </thead>
                <tbody>
                  {documents.length === 0 && (
                    <tr>
                      <td colSpan={3} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                        Henuz dosya eklenmedi.
                      </td>
                    </tr>
                  )}
                  {documents.map((d) => (
                    <tr key={d.id}>
                      <td>{DOC_TYPE_LABELS[d.docType] ?? d.docType}</td>
                      <td>
                        <a href={`/api/hr/documents/${d.id}/download`} target="_blank" rel="noreferrer">
                          {d.fileName}
                        </a>
                      </td>
                      <td style={{ textAlign: 'center' }}>
                        <button type="button" className="btn btn-secondary" onClick={() => deleteDocument(d.id)} title="Sil">
                          <Trash2 size={13} />
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Modal>
      )}
    </div>
  )
}
