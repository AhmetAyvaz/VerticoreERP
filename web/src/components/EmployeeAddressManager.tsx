import { Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { EmployeeAddress, TrDistrict, TrProvince } from '../api/types'

const ADDRESS_TYPE_LABELS: Record<EmployeeAddress['addressType'], string> = {
  EV: 'Ev',
  IS: 'İş',
  ACIL_DURUM: 'Acil Durum',
}

/**
 * bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 2.A - `PartyAddressManager.tsx`nin (Müşteri/Tedarikçi Adres Bilgileri) KÜÇÜK, personel-
 * özgü karşılığı - AYNI "TAMAMEN KONTROLLU, Kaydet'e basılana kadar yerel state, TEK POST/PUT
 * payload'ında (`addresses[]`) backend'e gönderilir" deseni. Fatura/Sevkiyat BAĞIMSIZ iki
 * switch yerine TEK bir "Varsayılan Adres mi?" switch'i (personel adreslerinde fatura/sevkiyat
 * ayrımı anlamsız); Ülke/Mahalle/Posta Kodu alanları YOK (GÖREV'in istediği alan listesi:
 * Adres Tipi, İl/İlçe, Açık Adres, Telefon, Varsayılan) - ama İl/İlçe için AYNI TR il/ilçe
 * referans API'si (`/api/config/provinces`/`districts`) yeniden kullanılır.
 */
export function EmployeeAddressManager({ value, onChange }: { value: EmployeeAddress[]; onChange: (next: EmployeeAddress[]) => void }) {
  const [provinces, setProvinces] = useState<TrProvince[]>([])
  const [districtsByProvince, setDistrictsByProvince] = useState<Record<number, TrDistrict[]>>({})

  useEffect(() => {
    apiClient.get<TrProvince[]>('/api/config/provinces').then((res) => setProvinces(res.data))
  }, [])

  const ensureDistricts = (provinceId: number) => {
    setDistrictsByProvince((prev) => {
      if (prev[provinceId]) return prev
      apiClient
        .get<TrDistrict[]>('/api/config/districts', { params: { provinceId } })
        .then((res) => setDistrictsByProvince((p) => ({ ...p, [provinceId]: res.data })))
      return prev
    })
  }

  // bkz. PartyAddressManager.tsx AYNI yorum - duzenleme modunda mevcut adreslerin ilcelerinin
  // onceden yuklenmesi.
  useEffect(() => {
    for (const a of value) {
      const province = provinces.find((p) => p.name === a.city)
      if (province) ensureDistricts(province.id)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value.length, provinces])

  const update = (index: number, patch: Partial<EmployeeAddress>) => {
    onChange(value.map((a, i) => (i === index ? { ...a, ...patch } : a)))
  }

  const toggleDefault = (index: number) => {
    onChange(value.map((a, i) => ({ ...a, isDefault: i === index ? !a.isDefault : false })))
  }

  const add = () => {
    onChange([
      ...value,
      { addressType: 'EV', city: '', district: '', fullAddress: '', phone: '', isDefault: value.length === 0 },
    ])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
  }

  return (
    <div>
      {value.length === 0 && <div className="dynamic-row-empty">Henuz tanimli adres/iletisim kaydi yok.</div>}
      <div className="dynamic-row-list">
        {value.map((address, index) => {
          const province = provinces.find((p) => p.name === address.city)
          const districts = province ? (districtsByProvince[province.id] ?? []) : []
          return (
            <div key={address.id ?? `new-${index}`} className="dynamic-row-card">
              <div className="dynamic-row-card-header">
                <span className="dynamic-row-card-badge">Adres {index + 1}</span>
                <button type="button" className="btn btn-danger btn-sm" onClick={() => remove(index)} title="Sil">
                  <Trash2 size={14} />
                </button>
              </div>
              <div className="form-grid-2">
                <label>
                  Adres Tipi
                  <select value={address.addressType} onChange={(e) => update(index, { addressType: e.target.value as EmployeeAddress['addressType'] })}>
                    <option value="EV">{ADDRESS_TYPE_LABELS.EV}</option>
                    <option value="IS">{ADDRESS_TYPE_LABELS.IS}</option>
                    <option value="ACIL_DURUM">{ADDRESS_TYPE_LABELS.ACIL_DURUM}</option>
                  </select>
                </label>
                <label>
                  Telefon
                  <input value={address.phone ?? ''} onChange={(e) => update(index, { phone: e.target.value })} placeholder="05XX XXX XX XX" />
                </label>
                <label>
                  Il
                  <select
                    value={province?.id ?? ''}
                    onChange={(e) => {
                      const id = e.target.value ? Number(e.target.value) : ''
                      const name = provinces.find((p) => p.id === id)?.name ?? ''
                      update(index, { city: name, district: '' })
                      if (id) ensureDistricts(id)
                    }}
                  >
                    <option value="">Seciniz</option>
                    {provinces.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Ilce
                  <select
                    value={districts.find((d) => d.name === address.district)?.id ?? ''}
                    onChange={(e) => {
                      const id = e.target.value ? Number(e.target.value) : ''
                      const name = districts.find((d) => d.id === id)?.name ?? ''
                      update(index, { district: name })
                    }}
                    disabled={!province}
                  >
                    <option value="">Seciniz</option>
                    {districts.map((d) => (
                      <option key={d.id} value={d.id}>
                        {d.name}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="form-col-span-2">
                  Acik Adres
                  <textarea value={address.fullAddress ?? ''} onChange={(e) => update(index, { fullAddress: e.target.value })} rows={2} />
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={address.isDefault ?? false} onChange={() => toggleDefault(index)} />
                  Varsayilan Adres
                </label>
              </div>
            </div>
          )
        })}
      </div>
      <button type="button" className="btn btn-secondary" style={{ marginTop: 'var(--space-4)' }} onClick={add}>
        + Yeni Adres/Iletisim Ekle
      </button>
    </div>
  )
}
