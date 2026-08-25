import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Employee, EmployeeDocument, MasterDataItem } from '../../api/types'
import { Paperclip, Trash2, Upload, Users } from 'lucide-react'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { formatMoney } from '../../utils/reportExport'
import { sanitizeIban } from '../../utils/iban'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'

const DOC_TYPE_LABELS: Record<string, string> = { EHLIYET: 'Ehliyet', KIMLIK: 'Kimlik Fotokopisi', SOZLESME: 'İş Sözleşmesi', DIGER: 'Diğer' }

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
 * bkz. "İNSAN KAYNAKLARI İŞLEMLER EKRANLARI REFACTORING & SADELEŞTİRME" master prompt bölüm
 * 1.A - KPI özet kartları ve gelişmiş filtre barı KALDIRILDI (bu ikisi artık yalnızca İnsan
 * Kaynakları > Raporlar altındaki rapor ekranlarına özgüdür - bkz. GÖREV bölüm 2 gerekçesi).
 * Bu sayfa artık salt operasyonel bir kayıt yönetim ekranı: başlık + [+ Yeni Ekle] + tek
 * satırlık anlık arama + tablo.
 *
 * <p>"İşten Çıkarma (Soft-Delete Guard)" - bu ekranda HİÇBİR "Sil" aksiyonu YOK, yalnızca
 * "İşten Çıkar" (bkz. `EmployeeService#terminate` - backend'de de HİÇBİR DELETE sorgusu
 * çalıştırılmaz).
 */
export function PersonnelListPage() {
  const [employees, setEmployees] = useState<Employee[]>([])
  const [search, setSearch] = useState('')

  const [editing, setEditing] = useState<Employee | null>(null)
  const [showModal, setShowModal] = useState(false)
  const [form, setForm] = useState<Employee>(emptyForm)
  const [documents, setDocuments] = useState<EmployeeDocument[]>([])
  const [uploadDocType, setUploadDocType] = useState('SOZLESME')
  const [error, setError] = useState('')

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

  const openNew = () => {
    setEditing(null)
    setForm(emptyForm)
    setDocuments([])
    setError('')
    setShowModal(true)
  }

  const openEdit = (e: Employee) => {
    setEditing(e)
    setForm(e)
    setError('')
    setShowModal(true)
    apiClient.get<EmployeeDocument[]>(`/api/hr/employees/${e.id}/documents`).then((res) => setDocuments(res.data))
  }

  const closeModal = () => {
    setEditing(null)
    setForm(emptyForm)
    setDocuments([])
    setError('')
    setShowModal(false)
  }

  /** bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt bölüm
   * 1.B - "Kaydet" HTTP 409/400 (Sicil No, TC No, E-Posta mükerrerliği vb.) döndüğünde artık
   * konsolda kaybolan bir AxiosError yerine LeaveRequestsPage.tsx'teki save() ile AYNI desende
   * (try/catch + `error` state + `<p className="form-error">`) form üzerinde gösterilir. */
  const save = async () => {
    setError('')
    try {
      const payload = { ...form, iban: form.iban ? sanitizeIban(form.iban) : undefined }
      if (editing?.id) {
        await apiClient.put(`/api/hr/employees/${editing.id}`, payload)
      } else {
        await apiClient.post('/api/hr/employees', payload)
      }
      closeModal()
      load()
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setError(message ?? 'Personel kaydedilemedi')
    }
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
                      openEdit(e)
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

      {showModal && (
        <Modal title={editing ? `Personel Duzenle - ${editing.fullName}` : 'Yeni Personel'} onClose={closeModal} wide>
          {error && <p className="form-error">{error}</p>}
          {/* bkz. GÖREV bölüm 1.A - Cari Kart Tanımlama formlarıyla (CustomerFormPage.tsx/
              SupplierFormPage.tsx) BİREBİR AYNI grid yapısı: `form-grid-2` (2'li dengeli kolon
              düzeni) + geniş/tam-satır alanlar için `form-col-span-2` (eskiden `card-field-grid`
              kullanılıyordu - bu ekrana ÖZGÜ, cari formlarıyla TUTARSIZ bir düzendi). */}
          <div className="form-grid-2">
            <label className="form-col-span-2">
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
            <label className="form-col-span-2">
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
              <select value={form.department ?? ''} onChange={(e) => setForm({ ...form, department: e.target.value || undefined })}>
                <option value="">Seciniz</option>
                {withPreservedValue(departmentItems, form.department).map((it) => (
                  <option key={masterDataValue(it)} value={masterDataValue(it)}>
                    {it.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Unvan
              <select value={form.jobTitle ?? ''} onChange={(e) => setForm({ ...form, jobTitle: e.target.value || undefined })}>
                <option value="">Seciniz</option>
                {withPreservedValue(titleItems, form.jobTitle).map((it) => (
                  <option key={masterDataValue(it)} value={masterDataValue(it)}>
                    {it.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Calisma Turu
              <select value={form.employmentType} onChange={(e) => setForm({ ...form, employmentType: e.target.value })}>
                {withPreservedValue(employmentTypeItems, form.employmentType).map((it) => (
                  <option key={masterDataValue(it)} value={masterDataValue(it)}>
                    {it.name}
                  </option>
                ))}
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
            <label className="form-col-span-2">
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
