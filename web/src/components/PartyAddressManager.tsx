import { countryLabel } from '../utils/countries'
import { Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { PartyAddress, TrDistrict, TrProvince } from '../api/types'

const ADDRESS_TYPE_LABELS: Record<PartyAddress['addressType'], string> = {
  BILLING: 'Fatura Adresi',
  SHIPPING: 'Sevkiyat Adresi',
  OTHER: 'Diğer',
  // bkz. GÖREV bölüm 4.B - eski "Fatura + Sevkiyat" (V15) yeni formdan artik secilemez
  // (iki bagimsiz varsayilan switch'i bu ihtiyaci karsiliyor), ama eski kayitlarda olabilir.
  BOTH: 'Fatura + Sevkiyat (eski)',
}

/** Ulke listesi (bkz. PROGRESS.md madde 34 ADIM 1) - dunya ulkeleri icin ayri bir
 * referans tablosu istenmedi, standart/sik kullanilan bir kisa liste yeterli. */
const COUNTRIES = [
  'Turkiye',
  'Almanya',
  'ABD',
  'Ingiltere',
  'Fransa',
  'Hollanda',
  'Italya',
  'Ispanya',
  'Rusya',
  'Cin',
  'Diger',
]

/**
 * bkz. GÖREV bölüm 4.B (madde 44) - Müşteri/Tedarikçi Tanımlama'nın "Adres
 * Bilgileri" bölümü. TAMAMEN KONTROLLU (controlled) - Kaydet'e basılana
 * kadar yerel form state'i üzerinde yönetilir, tek bir POST/PUT payload'ında
 * (`addresses[]`) backend'e gönderilir (bkz. `PartyAddressUpsertService`).
 *
 * <p>Her satır DAİMA doğrudan düzenlenebilir (bu görevde eski "tıkla-Düzenle-
 * aç" deseninden - bkz. git geçmişi - "dinamik satır ekleme" desenine
 * geçirildi, `PartyContactManager` ile AYNI yaklaşım).
 *
 * <p>"Varsayılan Fatura Adresi" ve "Varsayılan Sevkiyat Adresi" BİRBİRİNDEN
 * BAĞIMSIZ iki exclusive switch'tir (bkz. GÖREV bölüm 4.B) - biri
 * işaretlenince YALNIZCA kendi türündeki diğer satırların bayrağı istemci
 * tarafında da anında `false`'a çekilir (nihai kural sunucuda
 * `PartyAddressUpsertService` ile tekrar zorlanır).
 */
export function PartyAddressManager({
  value,
  onChange,
}: {
  value: PartyAddress[]
  onChange: (next: PartyAddress[]) => void
}) {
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

  // Duzenleme modunda yuklenen mevcut adreslerin il'ine gore ilceler onceden getirilir
  // (kullanici dropdown'u acmadan da mevcut ilce adinin secili gorunmesi icin).
  useEffect(() => {
    for (const a of value) {
      const province = provinces.find((p) => p.name === a.city)
      if (province) ensureDistricts(province.id)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value.length, provinces])

  const update = (index: number, patch: Partial<PartyAddress>) => {
    onChange(value.map((a, i) => (i === index ? { ...a, ...patch } : a)))
  }

  const toggleDefaultBilling = (index: number) => {
    onChange(value.map((a, i) => ({ ...a, isDefaultBilling: i === index ? !a.isDefaultBilling : false })))
  }

  const toggleDefaultShipping = (index: number) => {
    onChange(value.map((a, i) => ({ ...a, isDefaultShipping: i === index ? !a.isDefaultShipping : false })))
  }

  const add = () => {
    onChange([
      ...value,
      {
        partyType: 'CUSTOMER',
        partyId: 0,
        title: '',
        addressType: 'BILLING',
        country: 'Turkiye',
        city: '',
        district: '',
        neighborhood: '',
        fullAddress: '',
        postalCode: '',
        isDefaultBilling: value.length === 0,
        isDefaultShipping: value.length === 0,
      },
    ])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
  }

  return (
    <div>
      {value.length === 0 && <div className="dynamic-row-empty">Henüz tanımlı adres yok.</div>}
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
                  Adres Basligi <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <input value={address.title ?? ''} onChange={(e) => update(index, { title: e.target.value })} placeholder="örn. Merkez Ofis" required />
                </label>
                <label>
                  Adres Tipi
                  <select value={address.addressType} onChange={(e) => update(index, { addressType: e.target.value as PartyAddress['addressType'] })}>
                    <option value="BILLING">{ADDRESS_TYPE_LABELS.BILLING}</option>
                    <option value="SHIPPING">{ADDRESS_TYPE_LABELS.SHIPPING}</option>
                    <option value="OTHER">{ADDRESS_TYPE_LABELS.OTHER}</option>
                    {address.addressType === 'BOTH' && <option value="BOTH">{ADDRESS_TYPE_LABELS.BOTH}</option>}
                  </select>
                </label>
                <label>
                  Ülke
                  <select value={address.country ?? 'Turkiye'} onChange={(e) => update(index, { country: e.target.value })}>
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
                    value={province?.id ?? ''}
                    onChange={(e) => {
                      const id = e.target.value ? Number(e.target.value) : ''
                      const name = provinces.find((p) => p.id === id)?.name ?? ''
                      update(index, { city: name, district: '' })
                      if (id) ensureDistricts(id)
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
                    value={districts.find((d) => d.name === address.district)?.id ?? ''}
                    onChange={(e) => {
                      const id = e.target.value ? Number(e.target.value) : ''
                      const name = districts.find((d) => d.id === id)?.name ?? ''
                      update(index, { district: name })
                    }}
                    disabled={!province}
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
                  <input value={address.neighborhood ?? ''} onChange={(e) => update(index, { neighborhood: e.target.value })} />
                </label>
                <label className="form-col-span-2">
                  Açık Adres <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <textarea value={address.fullAddress ?? ''} onChange={(e) => update(index, { fullAddress: e.target.value })} rows={2} required />
                </label>
                <label>
                  Posta Kodu
                  <input value={address.postalCode ?? ''} onChange={(e) => update(index, { postalCode: e.target.value })} maxLength={5} />
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={address.isDefaultBilling ?? false} onChange={() => toggleDefaultBilling(index)} />
                  Varsayılan Fatura Adresi
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={address.isDefaultShipping ?? false} onChange={() => toggleDefaultShipping(index)} />
                  Varsayılan Sevkiyat Adresi
                </label>
              </div>
            </div>
          )
        })}
      </div>
      <button type="button" className="btn-add-row" onClick={add}>
        + Yeni Adres Ekle
      </button>
    </div>
  )
}
