import { Banknote, MapPin, UserRound } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { SalesRepresentative } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. PROGRESS madde 117 - Plasiyer Formu (Müşteri Formu deseninde TAM SAYFA, 3 kart). */
export function SalesRepresentativeFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const [code, setCode] = useState('')
  const [firstName, setFirstName] = useState('')
  const [lastName, setLastName] = useState('')
  const [nationalId, setNationalId] = useState('')
  const [employmentType, setEmploymentType] = useState('INTERNAL')
  const [phone, setPhone] = useState('')
  const [email, setEmail] = useState('')
  const [region, setRegion] = useState('')
  const [commissionRate, setCommissionRate] = useState('0')
  const [isActive, setIsActive] = useState(true)
  const [loaded, setLoaded] = useState(!id)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (!id) return
    apiClient
      .get<SalesRepresentative>(`/api/sales-representatives/${id}`)
      .then((res) => {
        const r = res.data
        setCode(r.code ?? '')
        setFirstName(r.firstName ?? '')
        setLastName(r.lastName ?? '')
        setNationalId(r.nationalId ?? '')
        setEmploymentType(r.employmentType ?? 'INTERNAL')
        setPhone(r.phone ?? '')
        setEmail(r.email ?? '')
        setRegion(r.region ?? '')
        setCommissionRate(String(r.commissionRate ?? 0))
        setIsActive(r.isActive ?? true)
        setLoaded(true)
      })
      .catch(() => {
        showNotification({ type: 'error', title: 'Bulunamadı', message: 'Plasiyer kaydına ulaşılamadı.' })
        navigate('/sales/representatives')
      })
  }, [id, navigate, showNotification])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!firstName.trim() || !lastName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ad ve Soyad zorunludur.' })
      return
    }
    const body = {
      firstName: firstName.trim(),
      lastName: lastName.trim(),
      nationalId: nationalId.trim() || undefined,
      employmentType,
      phone: phone.trim() || undefined,
      email: email.trim() || undefined,
      region: region.trim() || undefined,
      commissionRate: Number(commissionRate) || 0,
      isActive,
    }
    setSaving(true)
    try {
      if (id) {
        await apiClient.put(`/api/sales-representatives/${id}`, body)
      } else {
        await apiClient.post('/api/sales-representatives', { ...body, code: code.trim() || undefined })
      }
      showNotification({ type: 'success', title: 'Plasiyer Kaydedildi', message: `${firstName} ${lastName} kaydedildi.` })
      navigate('/sales/representatives')
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Plasiyer Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Kaydedilemedi.',
      })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  return (
    <div className="form-page form-page-wide">
      <form id="sales-rep-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/sales/representatives"
          title={id ? 'Plasiyer Düzenle' : 'Yeni Plasiyer Oluştur'}
          formId="sales-rep-form"
          saving={saving}
        />
        <div className="form-page-body">
          <div className="form-page-grid">
          <FormSectionCard icon={UserRound} title="Genel Bilgiler">
            <div className="form-grid-2">
              <label>
                Plasiyer Kodu
                <input
                  value={code}
                  onChange={(e) => setCode(e.target.value.toUpperCase())}
                  disabled={!!id}
                  placeholder={id ? undefined : 'Boş bırakılırsa PLS-001 otomatik üretilir'}
                  title={id ? 'Kod kimlik alanıdır, değiştirilemez' : undefined}
                />
              </label>
              <label>
                Çalışma Statüsü <span style={{ color: 'var(--color-danger)' }}> *</span>
                <select value={employmentType} onChange={(e) => setEmploymentType(e.target.value)} required>
                  <option value="INTERNAL">Bordrolu</option>
                  <option value="EXTERNAL">Acente</option>
                </select>
              </label>
              <label>
                Ad <span style={{ color: 'var(--color-danger)' }}> *</span>
                <input value={firstName} onChange={(e) => setFirstName(e.target.value)} required />
              </label>
              <label>
                Soyad <span style={{ color: 'var(--color-danger)' }}> *</span>
                <input value={lastName} onChange={(e) => setLastName(e.target.value)} required />
              </label>
              <label>
                TC / VKN No
                <input
                  value={nationalId}
                  onChange={(e) => setNationalId(e.target.value.replace(/[^0-9]/g, ''))}
                  maxLength={11}
                  placeholder="11 hane TC / 10 hane VKN"
                />
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard icon={MapPin} title="İletişim ve Bölge">
            <div className="form-grid-2">
              <label>
                Telefon
                <input value={phone} onChange={(e) => setPhone(e.target.value)} />
              </label>
              <label>
                E-posta
                <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
              </label>
              <label>
                Sorumlu Bölge / Şehir
                <input value={region} onChange={(e) => setRegion(e.target.value)} />
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard icon={Banknote} title="Finans & Durum">
            <div className="form-grid-2">
              <label>
                Prim Oranı (%)
                <input
                  type="number"
                  step="0.01"
                  min={0}
                  max={100}
                  value={commissionRate}
                  onChange={(e) => setCommissionRate(e.target.value)}
                />
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                Aktif
              </label>
            </div>
          </FormSectionCard>
          </div>
        </div>
      </form>
    </div>
  )
}
