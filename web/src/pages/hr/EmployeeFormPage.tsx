import { Download, Eye, MapPin, Paperclip, Trash2, Upload, User, Wallet } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { Employee, EmployeeAddress, EmployeeDocument } from '../../api/types'
import { EmployeeAddressManager } from '../../components/EmployeeAddressManager'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { sanitizeIban } from '../../utils/iban'
import { DateField } from '../../components/DateField'

const DOC_TYPE_LABELS: Record<string, string> = {
  EHLIYET: 'Ehliyet',
  KIMLIK: 'Kimlik Fotokopisi',
  SOZLESME: 'İş Sözleşmesi',
  ADLI_SICIL: 'Adli Sicil Kaydı',
  DIGER: 'Diğer',
}

/** bkz. web/src/pages/hr/PersonnelListPage.tsx (eski) formatIbanDisplay ile AYNI. */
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
 * bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 1-3 - eski Modal (Personel Listesi içinde açılan) TAMAMEN kaldırıldı; `CustomerFormPage.tsx`
 * ile AYNI "tam sayfa form, `useParams` ile create/edit ayrımı" deseni: `/hr/operations/
 * employees/create` (id yok) ve `/hr/operations/employees/:id/edit` (id var) İKİSİ DE bu TEK
 * bileşeni render eder.
 *
 * <p>bkz. GÖREV bölüm 3 - "Ekli Dosyalar" artık HER İKİ modda da çalışır: Düzenleme'de
 * (personel id'si zaten var) dosyalar DOĞRUDAN yüklenir; Yeni Ekleme'de (henüz id YOK) dosyalar
 * `stagedDocuments` yerel state'inde bekletilir ("Bekliyor" rozetiyle listelenir, kaldırılabilir)
 * ve personel başarıyla oluşturulup GERÇEK id elde edildiği AN otomatik olarak yüklenir (GÖREV'in
 * izin verdiği iki seçenekten "kayıttan hemen sonra personel ID'si ile ilişkilendirme").
 */
export function EmployeeFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()

  const { items: departmentItems } = useMasterData('HR_DEPARTMENT')
  const { items: titleItems } = useMasterData('HR_JOB_TITLE')
  const { items: employmentTypeItems } = useMasterData('HR_EMPLOYMENT_TYPE')

  const [form, setForm] = useState<Employee>(emptyForm)
  const [addresses, setAddresses] = useState<EmployeeAddress[]>([])
  const [documents, setDocuments] = useState<EmployeeDocument[]>([])
  const [stagedDocs, setStagedDocs] = useState<{ docType: string; file: File }[]>([])
  const [uploadDocType, setUploadDocType] = useState('SOZLESME')
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)

  const fullNameRef = useRef<HTMLInputElement>(null)
  const hireDateRef = useRef<HTMLInputElement>(null)

  const scrollToAndFocus = (el: HTMLElement | null) => {
    if (!el) return
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    el.focus({ preventScroll: true })
  }

  const loadDocuments = (employeeId: number) => {
    apiClient.get<EmployeeDocument[]>(`/api/hr/employees/${employeeId}/documents`).then((res) => setDocuments(res.data))
  }

  useEffect(() => {
    if (id) {
      apiClient.get<Employee>(`/api/hr/employees/${id}`).then((res) => {
        setForm(res.data)
        setAddresses(res.data.addresses ?? [])
        setLoaded(true)
      })
      loadDocuments(id)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!form.fullName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ad Soyad alani zorunludur' })
      scrollToAndFocus(fullNameRef.current)
      return
    }
    if (!form.hireDate) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ise Giris Tarihi alani zorunludur' })
      scrollToAndFocus(hireDateRef.current)
      return
    }
    setSaving(true)
    try {
      const payload = { ...form, iban: form.iban ? sanitizeIban(form.iban) : undefined, addresses }
      let employeeId = id
      if (id) {
        await apiClient.put(`/api/hr/employees/${id}`, payload)
      } else {
        const res = await apiClient.post<Employee>('/api/hr/employees', payload)
        employeeId = res.data.id
      }
      // bkz. sınıf yorumu - bekleyen dosyalar personel ID'si elde edildikten HEMEN SONRA yüklenir.
      if (!id && employeeId) {
        for (const staged of stagedDocs) {
          const formData = new FormData()
          formData.append('docType', staged.docType)
          formData.append('file', staged.file)
          await apiClient.post(`/api/hr/employees/${employeeId}/documents`, formData)
        }
      }
      showNotification({ type: 'success', title: 'Personel Kaydedildi', message: `${form.fullName} başarıyla kaydedildi.` })
      navigate('/hr/operations/employees')
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'Personel Kaydedilemedi', message: message ?? 'Personel kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const onFileSelected = async (file: File) => {
    if (id) {
      const formData = new FormData()
      formData.append('docType', uploadDocType)
      formData.append('file', file)
      await apiClient.post(`/api/hr/employees/${id}/documents`, formData)
      loadDocuments(id)
    } else {
      // bkz. sınıf yorumu - henüz personel ID'si yok, dosya Kaydet'e kadar yerel state'te bekler.
      setStagedDocs((prev) => [...prev, { docType: uploadDocType, file }])
    }
  }

  const removeStagedDoc = (index: number) => setStagedDocs((prev) => prev.filter((_, i) => i !== index))

  const deleteDocument = async (docId?: number) => {
    if (!docId) return
    if (!window.confirm('Bu dosya silinsin mi?')) return
    await apiClient.delete(`/api/hr/documents/${docId}`)
    setDocuments((prev) => prev.filter((d) => d.id !== docId))
  }

  if (!loaded) {
    return <p className="form-hint">Yukleniyor...</p>
  }

  return (
    <div className="form-page form-page-wide">
      <form id="employee-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/hr/operations/employees"
          title={id ? `Personel Duzenle - ${form.fullName}` : 'Yeni Personel'}
          formId="employee-form"
          saving={saving}
        />
        <div className="form-page-body">
          <div className="form-page-grid">

          <FormSectionCard icon={User} title="Genel Bilgiler" className="form-section-card-span-2">
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Ad Soyad *
                <input ref={fullNameRef} type="text" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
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
                Personel No
                <input
                  type="text"
                  value={form.personnelNo ?? ''}
                  onChange={(e) => setForm({ ...form, personnelNo: e.target.value })}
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
                <DateField ref={hireDateRef} value={form.hireDate} onChange={(e) => setForm({ ...form, hireDate: e.target.value })} />
              </label>
              <label>
                Net Maas (net-sozlesme)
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
          </FormSectionCard>

          <FormSectionCard
            icon={Wallet}
            title="Bordro Bilgileri (Yasal)"
            description="Brutten hesap motoru icin: maas tipi, brut maas, engellilik derecesi, BES durumu, medeni hal ve cocuk sayisi. bkz. PROGRESS madde 132."
            className="form-section-card-span-2"
          >
            <div className="form-grid-2">
              <label>
                Maas Tipi
                <select value={form.salaryType ?? 'NET'} onChange={(e) => setForm({ ...form, salaryType: e.target.value as 'GROSS' | 'NET' })}>
                  <option value="NET">Net Sozlesme (gross-up)</option>
                  <option value="GROSS">Brut Sozlesme</option>
                </select>
              </label>
              <label>
                Brut Maas (brut-sozlesme)
                <input type="number" step="0.01" value={form.grossSalary ?? 0}
                  onChange={(e) => setForm({ ...form, grossSalary: Number(e.target.value) })} />
              </label>
              <label>
                Engellilik Derecesi
                <select value={form.disabilityDegree ?? 0} onChange={(e) => setForm({ ...form, disabilityDegree: Number(e.target.value) })}>
                  <option value={0}>Yok</option>
                  <option value={1}>1. Derece</option>
                  <option value={2}>2. Derece</option>
                  <option value={3}>3. Derece</option>
                </select>
              </label>
              <label>
                BES Otomatik Katilim
                <select value={form.besStatus ?? 'HARIC'} onChange={(e) => setForm({ ...form, besStatus: e.target.value as 'DAHIL' | 'CAYDI' | 'HARIC' })}>
                  <option value="HARIC">Kapsam Disi</option>
                  <option value="DAHIL">Dahil (%3 kesinti)</option>
                  <option value="CAYDI">Caydi</option>
                </select>
              </label>
              <label>
                Medeni Hal
                <select value={form.maritalStatus ?? ''} onChange={(e) => setForm({ ...form, maritalStatus: (e.target.value || undefined) as 'EVLI' | 'BEKAR' | undefined })}>
                  <option value="">-</option>
                  <option value="EVLI">Evli</option>
                  <option value="BEKAR">Bekar</option>
                </select>
              </label>
              <label>
                Cocuk Sayisi
                <input type="number" min={0} value={form.childCount ?? 0}
                  onChange={(e) => setForm({ ...form, childCount: Number(e.target.value) })} />
              </label>
              <label>
                Es Calisiyor mu?
                <select value={form.spouseWorking ? '1' : '0'} onChange={(e) => setForm({ ...form, spouseWorking: e.target.value === '1' })}>
                  <option value="0">Hayir</option>
                  <option value="1">Evet</option>
                </select>
              </label>
              <label>
                Cinsiyet
                <select value={form.gender ?? ''} onChange={(e) => setForm({ ...form, gender: (e.target.value || undefined) as 'E' | 'K' | undefined })}>
                  <option value="">-</option>
                  <option value="E">Erkek</option>
                  <option value="K">Kadin</option>
                </select>
              </label>
              <label>
                Dogum Tarihi
                <DateField value={form.birthDate ?? ''} onChange={(e) => setForm({ ...form, birthDate: e.target.value || undefined })} />
              </label>
              <label>
                SGK Sicil No
                <input type="text" value={form.sgkRegistrationNo ?? ''} onChange={(e) => setForm({ ...form, sgkRegistrationNo: e.target.value })} />
              </label>
              <label>
                Meslek Kodu (ISCO-08)
                <input type="text" value={form.occupationCode ?? ''} onChange={(e) => setForm({ ...form, occupationCode: e.target.value })} />
              </label>
              <label>
                Masraf Merkezi (Gider Yeri)
                <input type="text" value={form.costCenterCode ?? ''} onChange={(e) => setForm({ ...form, costCenterCode: e.target.value })}
                  placeholder="770 / 720 / 730 ayrimi" />
              </label>
              <label>
                SGK Tesvik Kodu
                <select value={form.sgkIncentiveCode ?? ''} onChange={(e) => setForm({ ...form, sgkIncentiveCode: e.target.value || undefined })}>
                  <option value="">Yok</option>
                  <option value="5510">5510/81-i (5 puan)</option>
                  <option value="6111">6111 (ilave istihdam)</option>
                  <option value="7103">7103 (ilave istihdam)</option>
                  <option value="7166">7166 (asgari ucret destegi)</option>
                </select>
              </label>
              <label>
                Gunluk Yemek Yardimi (nakit)
                <input type="number" step="0.01" min={0} value={form.mealAllowanceDaily ?? 0}
                  onChange={(e) => setForm({ ...form, mealAllowanceDaily: Number(e.target.value) })} />
              </label>
              <label>
                Gunluk Yol Yardimi
                <input type="number" step="0.01" min={0} value={form.transportAllowanceDaily ?? 0}
                  onChange={(e) => setForm({ ...form, transportAllowanceDaily: Number(e.target.value) })} />
              </label>
              <label>
                BES Katilim Orani % (opsiyonel ozel)
                <input type="number" step="0.01" min={0} value={form.privatePensionRate ?? 0}
                  onChange={(e) => setForm({ ...form, privatePensionRate: Number(e.target.value) })} />
              </label>
              <label>
                SGK Isten Ayrilis Kodu
                <input type="text" value={form.sgkExitCode ?? ''} onChange={(e) => setForm({ ...form, sgkExitCode: e.target.value || undefined })} />
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard
            icon={MapPin}
            title="Iletisim & Adres Bilgileri"
            description="Personelin ikametgah, is veya acil durum adresleri - birden fazla adres eklenebilir."
            className="form-section-card-span-full"
          >
            <EmployeeAddressManager value={addresses} onChange={setAddresses} />
          </FormSectionCard>

          <FormSectionCard
            icon={Paperclip}
            title="Ekli Dosyalar"
            description="Ehliyet, Kimlik Fotokopisi, Is Sozlesmesi, Adli Sicil Kaydi vb. - hem yeni ekleme hem duzenleme sirasinda yuklenebilir."
            className="form-section-card-span-full"
          >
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
                    if (file) onFileSelected(file)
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
                  <th style={{ textAlign: 'center' }}>Durum</th>
                  <th style={{ textAlign: 'center' }}>Islemler</th>
                </tr>
              </thead>
              <tbody>
                {documents.length === 0 && stagedDocs.length === 0 && (
                  <tr>
                    <td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                      Henuz dosya eklenmedi.
                    </td>
                  </tr>
                )}
                {documents.map((d) => (
                  <tr key={d.id}>
                    <td>{DOC_TYPE_LABELS[d.docType] ?? d.docType}</td>
                    <td>{d.fileName}</td>
                    <td style={{ textAlign: 'center' }}>
                      <span className="status-badge status-approved">Yuklendi</span>
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <a className="icon-btn" href={`/api/hr/documents/${d.id}/download?inline=true`} target="_blank" rel="noreferrer" title="Onizle">
                        <Eye size={14} />
                      </a>{' '}
                      <a className="icon-btn" href={`/api/hr/documents/${d.id}/download`} title="Indir">
                        <Download size={14} />
                      </a>{' '}
                      <button type="button" className="icon-btn" onClick={() => deleteDocument(d.id)} title="Sil">
                        <Trash2 size={14} />
                      </button>
                    </td>
                  </tr>
                ))}
                {stagedDocs.map((s, index) => (
                  <tr key={`staged-${index}`}>
                    <td>{DOC_TYPE_LABELS[s.docType] ?? s.docType}</td>
                    <td>{s.file.name}</td>
                    <td style={{ textAlign: 'center' }}>
                      <span className="status-badge status-pending" title="Kaydet'e basilinca yuklenecek">
                        Bekliyor
                      </span>
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <button type="button" className="icon-btn" onClick={() => removeStagedDoc(index)} title="Kaldir">
                        <Trash2 size={14} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </FormSectionCard>
          </div>
        </div>
      </form>
    </div>
  )
}
