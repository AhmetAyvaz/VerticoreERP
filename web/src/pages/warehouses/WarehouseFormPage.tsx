import { countryLabel } from '../../utils/countries'
import { Grid3x3, Info, MapPin, Settings, Warehouse as WarehouseIcon } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import type { TrDistrict, TrProvince, Warehouse, WarehouseLocation, WmsTrigger } from '../../api/types'

/** bkz. UI/UX yeniden tasarım paketi madde 4 - "Sorumlu Ad Soyad" artık serbest metin değil,
 * personel listesinden seçilir (OrderFormPage.tsx'teki AYNI `/api/users` deseni). */
interface AppUserLite {
  id?: number
  fullName?: string
  username?: string
}

/** bkz. UI/UX yeniden tasarım paketi madde 14 - PartyAddressManager.tsx ile AYNI kısa ülke listesi. */
const COUNTRIES = ['Turkiye', 'Almanya', 'ABD', 'Ingiltere', 'Fransa', 'Hollanda', 'Italya', 'Ispanya', 'Rusya', 'Cin', 'Diger']

const WAREHOUSE_TYPE_LABELS: Record<string, string> = {
  FIXED: 'Ana Depo / Merkez Depo',
  VEHICLE: 'Saha / Araç Deposu',
  TRANSIT: 'Transit / Sevk Deposu',
  SCRAP: 'Hurda / Zayi Deposu',
  CONSIGNMENT: 'Konsinye Deposu',
}

type CodeStatus = 'idle' | 'loading' | 'success' | 'error'

/**
 * bkz. GÖREV bölüm 1 (madde 46) - Depo ekleme/düzenleme artık Müşteri/Tedarikçi/Ürün Kartı ile
 * AYNI (bkz. madde 44) tam sayfa, rotalanmış mimariye taşındı (eski Modal + `WarehouseForm.tsx`
 * KALDIRILDI) - rotalar `/inventory/warehouses/new` ve `/inventory/warehouses/:id/edit` (PRD'nin
 * literal `/stock/warehouses` öneki, projenin TÜM diğer Stok ekranlarıyla tutarlı kalmak için
 * bilinçli olarak `/inventory/warehouses` ile değiştirildi - madde 44'teki AYNI adaptasyon).
 *
 * **Numaratör Entegrasyonu:** Depo Kodu artık elle girilmez - yeni bir depo formu açıldığında
 * `POST /api/inventory/warehouses/generate-code` (Numaratör Yönetimi'ndeki WAREHOUSE_CODE
 * şablonundan, `NumeratorService` ile atomik) asenkron olarak çağrılır; Ürün Kartı'nın Sistem
 * Barkodu üretimiyle (bkz. madde 45, `ProductBarcodeManager.tsx`) AYNI durum-pili deseni burada
 * da kullanılır (`.barcode-status-pill` sınıfları kasıtlı olarak yeniden kullanıldı - bir "durum
 * pili" görsel olarak barkoda özgü değildir) - üretim sürerken Kaydet devre dışı kalır.
 */
export function WarehouseFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()

  const [warehouseCode, setWarehouseCode] = useState('')
  const [warehouseName, setWarehouseName] = useState('')
  const [warehouseType, setWarehouseType] = useState('FIXED')
  // bkz. madde 14 - yapılandırılmış adres alanları (eski `address` serbest metin artık formda YOK).
  const [addressCountry, setAddressCountry] = useState('Turkiye')
  const [addressCity, setAddressCity] = useState('')
  const [addressDistrict, setAddressDistrict] = useState('')
  const [addressNeighborhood, setAddressNeighborhood] = useState('')
  const [addressFull, setAddressFull] = useState('')
  const [addressPostalCode, setAddressPostalCode] = useState('')
  const [provinces, setProvinces] = useState<TrProvince[]>([])
  const [districts, setDistricts] = useState<TrDistrict[]>([])
  const [responsibleName, setResponsibleName] = useState('')
  const [users, setUsers] = useState<AppUserLite[]>([])
  const [responsiblePhone, setResponsiblePhone] = useState('')
  const [responsibleEmail, setResponsibleEmail] = useState('')
  const [isDefault, setIsDefault] = useState(false)
  const [isActive, setIsActive] = useState(true)
  // bkz. PROGRESS madde 141 - WMS Operasyon Kuralları (bkz. Warehouse.java yorumu - tamamen ek,
  // varsayılanları depo eskisi gibi WMS'siz davranır).
  const [isLocationRequired, setIsLocationRequired] = useState(false)
  const [hasInboundStaging, setHasInboundStaging] = useState(false)
  const [inboundEntryType, setInboundEntryType] = useState<'MANUAL' | 'BARCODE'>('MANUAL')
  const [hasOutboundStaging, setHasOutboundStaging] = useState(false)
  const [inboundTrigger, setInboundTrigger] = useState<WmsTrigger>('FIRST_DOCUMENT')
  const [outboundTrigger, setOutboundTrigger] = useState<WmsTrigger>('FIRST_DOCUMENT')
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)
  const [codeStatus, setCodeStatus] = useState<CodeStatus>('idle')
  // bkz. PROGRESS madde 138 - düzenleme modunda "Depo İçi Lokasyonlar & Raf Yapısı" özet bloğu.
  const [locations, setLocations] = useState<WarehouseLocation[]>([])

  const nameRef = useRef<HTMLInputElement>(null)
  // bkz. yorum - yalnizca YENI depo formunda, mount'ta BIR KEZ tetiklenir (duzenleme modunda
  // depo zaten bir koda sahiptir, yeniden uretilmez).
  const generateOnce = useRef(false)

  useEffect(() => {
    apiClient.get<AppUserLite[]>('/api/users').then((res) => setUsers(res.data)).catch(() => {})
    apiClient.get<TrProvince[]>('/api/config/provinces').then((res) => setProvinces(res.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (id) {
      apiClient.get<Warehouse>(`/api/inventory/warehouses/${id}`).then((res) => {
        const w = res.data
        setWarehouseCode(w.warehouseCode ?? '')
        setWarehouseName(w.warehouseName)
        setWarehouseType(w.warehouseType ?? 'FIXED')
        setAddressCountry(w.addressCountry ?? 'Turkiye')
        setAddressCity(w.addressCity ?? '')
        setAddressDistrict(w.addressDistrict ?? '')
        setAddressNeighborhood(w.addressNeighborhood ?? '')
        setAddressFull(w.addressFull ?? w.address ?? '')
        setAddressPostalCode(w.addressPostalCode ?? '')
        setResponsibleName(w.responsibleName ?? '')
        setResponsiblePhone(w.responsiblePhone ?? '')
        setResponsibleEmail(w.responsibleEmail ?? '')
        setIsDefault(w.isDefault ?? false)
        setIsActive(w.isActive ?? true)
        setIsLocationRequired(w.isLocationRequired ?? false)
        setHasInboundStaging(w.hasInboundStaging ?? false)
        setInboundEntryType(w.inboundEntryType ?? 'MANUAL')
        setHasOutboundStaging(w.hasOutboundStaging ?? false)
        setInboundTrigger(w.inboundTriggerType ?? 'FIRST_DOCUMENT')
        setOutboundTrigger(w.outboundTriggerType ?? 'FIRST_DOCUMENT')
        setLoaded(true)
      })
      apiClient
        .get<WarehouseLocation[]>('/api/inventory/warehouse-locations', { params: { warehouseId: id } })
        .then((res) => setLocations(res.data))
        .catch(() => {})
    } else if (!generateOnce.current) {
      generateOnce.current = true
      setCodeStatus('loading')
      apiClient
        .post<{ warehouseCode: string }>('/api/inventory/warehouses/generate-code')
        .then((res) => {
          setWarehouseCode(res.data.warehouseCode)
          setCodeStatus('success')
        })
        .catch(() => setCodeStatus('error'))
    }
  }, [id])

  // bkz. madde 14 - PartyAddressManager.tsx'teki AYNI "düzenleme modunda mevcut adresin iline
  // göre ilçeleri önceden getir" deseni (kullanıcı dropdown'u açmadan mevcut ilçe adı görünsün).
  useEffect(() => {
    const province = provinces.find((p) => p.name === addressCity)
    if (province) {
      apiClient.get<TrDistrict[]>('/api/config/districts', { params: { provinceId: province.id } }).then((res) => setDistricts(res.data))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [provinces, addressCity])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (codeStatus === 'loading') {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Depo Kodu üretimi tamamlanmadan kaydedilemez, lütfen bekleyin.' })
      return
    }
    const payload = {
      warehouseCode: warehouseCode.trim() || undefined,
      warehouseName,
      warehouseType,
      addressCountry: addressCountry.trim() || undefined,
      addressCity: addressCity.trim() || undefined,
      addressDistrict: addressDistrict.trim() || undefined,
      addressNeighborhood: addressNeighborhood.trim() || undefined,
      addressFull: addressFull.trim() || undefined,
      addressPostalCode: addressPostalCode.trim() || undefined,
      responsibleName: responsibleName.trim() || undefined,
      responsiblePhone: responsiblePhone.trim() || undefined,
      responsibleEmail: responsibleEmail.trim() || undefined,
      isDefault,
      isActive,
      isLocationRequired,
      hasInboundStaging,
      inboundTriggerType: inboundTrigger,
      inboundEntryType,
      hasOutboundStaging,
      outboundTriggerType: outboundTrigger,
    }
    setSaving(true)
    try {
      if (id) {
        await apiClient.put(`/api/inventory/warehouses/${id}`, payload)
      } else {
        await apiClient.post('/api/inventory/warehouses', payload)
      }
      showNotification({ type: 'success', title: 'Depo Kaydedildi', message: `${warehouseName} başarıyla kaydedildi.` })
      navigate('/inventory/warehouses')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Depo Kaydedilemedi', message: err.response?.data?.message ?? 'Depo kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  return (
    <div className="form-page form-page-flow">
      <form id="warehouse-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/inventory/warehouses"
          title={id ? 'Depo Düzenle' : 'Yeni Depo Oluştur'}
          formId="warehouse-form"
          saving={saving || codeStatus === 'loading'}
          savingLabel={codeStatus === 'loading' ? 'Depo Kodu Bekleniyor...' : undefined}
        />
        <div className="form-page-body">
          
          <FormSectionCard flat icon={WarehouseIcon} title="Genel Bilgiler">
            <div className="form-grid-flow">
              <label>
                Depo Kodu
                {codeStatus === 'loading' && (
                  <div className="barcode-status-pill barcode-status-loading">⏳ Depo Kodu Üretiliyor...</div>
                )}
                {codeStatus === 'success' && (
                  <div className="barcode-status-pill barcode-status-success">✓ Depo Kodu Uretildi: {warehouseCode}</div>
                )}
                {codeStatus === 'error' && (
                  <div className="barcode-status-pill barcode-status-error">❌ Depo Kodu üretilemedi</div>
                )}
                <input value={warehouseCode} disabled title="Numaratör Yönetimi şablonundan otomatik üretilir" />
              </label>
              <label>
                Depo Adı <span style={{ color: 'var(--color-danger)' }}> *</span>
                <input ref={nameRef} value={warehouseName} onChange={(e) => setWarehouseName(e.target.value)} required />
              </label>
              <label>
                Depo Tipi <span style={{ color: 'var(--color-danger)' }}> *</span>
                <select value={warehouseType} onChange={(e) => setWarehouseType(e.target.value)} required>
                  {Object.entries(WAREHOUSE_TYPE_LABELS).map(([code, label]) => (
                    <option key={code} value={code}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked={isDefault} onChange={(e) => setIsDefault(e.target.checked)} />
                Varsayılan Depo
              </label>
              {id && (
                <label className="field-checkbox">
                  <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                  Aktif
                </label>
              )}
            </div>
          </FormSectionCard>

          {/* bkz. UI/UX yeniden tasarım paketi madde 14 - Cari/Tedarikçi'deki adres alanlarıyla
           * AYNI yapı (PartyAddressManager.tsx), ama bir depoda TEK adres olduğundan çoklu-adres
           * listesi/ekle-sil butonu/adres tipi/varsayılan fatura-sevkiyat alanları YOK. */}
          <FormSectionCard flat icon={MapPin} title="Adres Bilgileri">
            <div className="form-grid-flow">
              <label>
                Ülke
                <select value={addressCountry} onChange={(e) => setAddressCountry(e.target.value)}>
                  {COUNTRIES.map((c) => (
                    <option key={c} value={c}>
                      {countryLabel(c)}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Il
                <select
                  value={provinces.find((p) => p.name === addressCity)?.id ?? ''}
                  onChange={(e) => {
                    const pid = e.target.value ? Number(e.target.value) : ''
                    const name = provinces.find((p) => p.id === pid)?.name ?? ''
                    setAddressCity(name)
                    setAddressDistrict('')
                    if (pid) {
                      apiClient.get<TrDistrict[]>('/api/config/districts', { params: { provinceId: pid } }).then((res) => setDistricts(res.data))
                    } else {
                      setDistricts([])
                    }
                  }}
                >
                  <option value="">Seçiniz</option>
                  {provinces.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                İlçe
                <select
                  value={districts.find((d) => d.name === addressDistrict)?.id ?? ''}
                  onChange={(e) => {
                    const did = e.target.value ? Number(e.target.value) : ''
                    setAddressDistrict(districts.find((d) => d.id === did)?.name ?? '')
                  }}
                  disabled={!addressCity}
                >
                  <option value="">Seçiniz</option>
                  {districts.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.name}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Mahalle
                <input value={addressNeighborhood} onChange={(e) => setAddressNeighborhood(e.target.value)} />
              </label>
              <label className="form-col-span-2">
                Açık Adres
                <textarea value={addressFull} onChange={(e) => setAddressFull(e.target.value)} rows={2} />
              </label>
              <label>
                Posta Kodu
                <input value={addressPostalCode} onChange={(e) => setAddressPostalCode(e.target.value)} maxLength={5} />
              </label>
            </div>
          </FormSectionCard>

          <FormSectionCard flat icon={Info} title="Sorumlu Bilgileri">
            <div className="form-grid-flow">
              <label>
                Sorumlu Ad Soyad
                <select value={responsibleName} onChange={(e) => setResponsibleName(e.target.value)}>
                  <option value="">Seçiniz</option>
                  {users.map((u) => (
                    <option key={u.id} value={u.fullName ?? u.username ?? ''}>
                      {u.fullName ?? u.username}
                    </option>
                  ))}
                  {/* bkz. madde 4 - listede olmayan (ör. eski/silinmiş bir kullanıcı adı) mevcut
                   * bir değer varsa seçenek listesinden düşmesin diye ayrıca eklenir. */}
                  {responsibleName && !users.some((u) => (u.fullName ?? u.username) === responsibleName) && (
                    <option value={responsibleName}>{responsibleName}</option>
                  )}
                </select>
              </label>
              <label>
                Sorumlu Telefon
                <input value={responsiblePhone} onChange={(e) => setResponsiblePhone(e.target.value)} />
              </label>
              <label>
                Sorumlu E-posta
                <input type="email" value={responsibleEmail} onChange={(e) => setResponsibleEmail(e.target.value)} />
              </label>
            </div>
          </FormSectionCard>

          {/* bkz. PROGRESS madde 141 - WMS Operasyon Kuralları: bu depoda Mal Kabul/Sevkiyat
           * akışının lokasyon takibi/staging/tetikleme/giriş yöntemi davranışını belirler.
           * Hiçbiri işaretlenmezse depo eskisi gibi (WMS'siz) davranmaya devam eder. */}
          <FormSectionCard flat icon={Settings} title="⚙️ Operasyon Kuralları">
            <div className="form-grid-flow">
              <label className="field-checkbox form-col-span-2">
                <input type="checkbox" checked={isLocationRequired} onChange={(e) => setIsLocationRequired(e.target.checked)} />
                Lokasyon Takibi Gerekli mi? (adresli depo lokasyonu zorunlu olsun)
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked={hasInboundStaging} onChange={(e) => setHasInboundStaging(e.target.checked)} />
                Girişte Mal Kabul Zemini Var mı?
              </label>
              {hasInboundStaging && (
                <>
                  <label>
                    Mal Kabul Fişini Hangi Belge Doğursun?
                    <select value={inboundTrigger} onChange={(e) => setInboundTrigger(e.target.value as WmsTrigger)}>
                      <option value="FIRST_DOCUMENT">İlk gelen belge (irsaliye ya da fatura)</option>
                      <option value="DELIVERY_NOTE">Yalnız irsaliye</option>
                      <option value="INVOICE">Yalnız fatura</option>
                    </select>
                  </label>
                  <label>
                    Giriş Kayıt Türü
                    <select value={inboundEntryType} onChange={(e) => setInboundEntryType(e.target.value as 'MANUAL' | 'BARCODE')}>
                      <option value="MANUAL">Manuel Adet Girişi</option>
                      <option value="BARCODE">Barkod Okutarak</option>
                    </select>
                  </label>
                </>
              )}
              <label className="field-checkbox">
                <input type="checkbox" checked={hasOutboundStaging} onChange={(e) => setHasOutboundStaging(e.target.checked)} />
                Çıkışta Sevkiyat Zemini Var mı?
              </label>
              {hasOutboundStaging && (
                <label>
                  Sevkiyat Fişini Hangi Belge Doğursun?
                  <select value={outboundTrigger} onChange={(e) => setOutboundTrigger(e.target.value as WmsTrigger)}>
                    <option value="FIRST_DOCUMENT">İlk gelen belge (irsaliye ya da fatura)</option>
                    <option value="DELIVERY_NOTE">Yalnız irsaliye</option>
                    <option value="INVOICE">Yalnız fatura</option>
                  </select>
                </label>
              )}
            </div>
          </FormSectionCard>

          {/* bkz. canlı bulgu (kullanıcı) - checkbox işaretli değilse yeni lokasyon eklenmemeli;
           * bu blok artık `isLocationRequired`'a da bağlı (eskiden yalnızca "kayıtlı depo mu"ya
           * bakıyordu). Checkbox kapalıyken zaten TANIMLI lokasyonlar varsa (sonradan kapatıldıysa)
           * kullanıcı şaşırmasın diye kısa bir bilgi notu gösterilir. */}
          {id && isLocationRequired && (
            <FormSectionCard flat icon={Grid3x3} title="Depo İçi Lokasyonlar & Raf Yapısı">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 'var(--space-2)' }}>
                <span className="form-hint">{locations.length} lokasyon tanımlı</span>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => navigate(`/inventory/warehouse-locations?warehouseId=${id}`)}
                >
                  + Yeni Lokasyon Ekle
                </button>
              </div>
              {locations.length === 0 ? (
                <p className="form-hint">Bu depo için henüz lokasyon tanımlanmamış.</p>
              ) : (
                <div className="report-table-scroll" style={{ maxHeight: '18rem' }}>
                  <table className="items-table">
                    <thead>
                      <tr>
                        <th>Kod</th>
                        <th>Tip</th>
                        <th>Toplanabilir</th>
                      </tr>
                    </thead>
                    <tbody>
                      {locations.map((l) => (
                        <tr key={l.id}>
                          <td>{l.code}</td>
                          <td>{l.locationType}</td>
                          <td>{l.isPickable === false ? 'Hayır' : 'Evet'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </FormSectionCard>
          )}
          {id && !isLocationRequired && locations.length > 0 && (
            <FormSectionCard flat icon={Grid3x3} title="Depo İçi Lokasyonlar & Raf Yapısı">
              <p className="form-hint">
                Bu depoda {locations.length} lokasyon tanımlı ama "Lokasyon Takibi Gerekli mi?" şu an kapalı - yeni lokasyon
                eklenemez. Mevcut lokasyonlar silinmedi, yönetmek için checkbox'ı tekrar açın.
              </p>
            </FormSectionCard>
          )}
        </div>
      </form>
    </div>
  )
}
