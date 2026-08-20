import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { PartyAddress, TrDistrict, TrProvince } from '../api/types'

const ADDRESS_TYPE_LABELS: Record<PartyAddress['addressType'], string> = {
  BILLING: 'Fatura Adresi',
  SHIPPING: 'Sevkiyat Adresi',
  BOTH: 'Fatura + Sevkiyat',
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

const emptyForm = {
  id: undefined as number | undefined,
  title: '',
  addressType: 'BOTH' as PartyAddress['addressType'],
  country: 'Turkiye',
  provinceId: '' as number | '',
  city: '',
  districtId: '' as number | '',
  district: '',
  neighborhood: '',
  fullAddress: '',
  postalCode: '',
  isDefault: false,
}

/**
 * bkz. PROGRESS.md madde 34 (V15) - Musteri/Tedarikci "Adresler" sekmesi icin
 * ortak coklu adres yonetim bileseni (CustomerForm.tsx/SupplierForm.tsx'te
 * ayni sekilde kullanilir). party_addresses uzerinde tam CRUD yapar; Il/Ilce
 * secimleri tr_provinces/tr_districts'ten (cascading) beslenir - Mahalle icin
 * guvenilir eksiksiz veri olmadigindan serbest metin olarak kalir (Faz 2).
 */
export function PartyAddressManager({ partyType, partyId }: { partyType: 'CUSTOMER' | 'SUPPLIER'; partyId?: number }) {
  const [addresses, setAddresses] = useState<PartyAddress[]>([])
  const [provinces, setProvinces] = useState<TrProvince[]>([])
  const [districts, setDistricts] = useState<TrDistrict[]>([])
  const [editing, setEditing] = useState<typeof emptyForm | null>(null)
  const [error, setError] = useState<string | null>(null)

  const loadAddresses = () => {
    if (!partyId) return
    apiClient
      .get<PartyAddress[]>('/api/party-addresses', { params: { partyType, partyId } })
      .then((res) => setAddresses(res.data))
  }

  useEffect(loadAddresses, [partyType, partyId])

  useEffect(() => {
    apiClient.get<TrProvince[]>('/api/config/provinces').then((res) => setProvinces(res.data))
  }, [])

  useEffect(() => {
    if (!editing || !editing.provinceId) {
      setDistricts([])
      return
    }
    apiClient
      .get<TrDistrict[]>('/api/config/districts', { params: { provinceId: editing.provinceId } })
      .then((res) => setDistricts(res.data))
  }, [editing?.provinceId])

  if (!partyId) {
    return <p className="form-hint">Adres eklemek icin once kaydi olusturun (Kaydet'e basin), ardindan bu sekmeye donun.</p>
  }

  const startAdd = () => {
    setError(null)
    setEditing({ ...emptyForm })
  }

  const startEdit = (a: PartyAddress) => {
    setError(null)
    const province = provinces.find((p) => p.name === a.city)
    setEditing({
      id: a.id,
      title: a.title ?? '',
      addressType: a.addressType,
      country: a.country ?? 'Turkiye',
      provinceId: province?.id ?? '',
      city: a.city ?? '',
      districtId: '',
      district: a.district ?? '',
      neighborhood: a.neighborhood ?? '',
      fullAddress: a.fullAddress ?? '',
      postalCode: a.postalCode ?? '',
      isDefault: a.isDefault ?? false,
    })
  }

  const cancelEdit = () => setEditing(null)

  const save = async () => {
    if (!editing) return
    setError(null)
    if (!editing.fullAddress.trim()) {
      setError('Acik Adres alani zorunludur')
      return
    }
    const provinceName = provinces.find((p) => p.id === editing.provinceId)?.name ?? editing.city
    const districtName = districts.find((d) => d.id === editing.districtId)?.name ?? editing.district
    const payload = {
      partyType,
      partyId,
      title: editing.title || undefined,
      addressType: editing.addressType,
      country: editing.country || undefined,
      city: provinceName || undefined,
      district: districtName || undefined,
      neighborhood: editing.neighborhood || undefined,
      fullAddress: editing.fullAddress,
      postalCode: editing.postalCode || undefined,
      isDefault: editing.isDefault,
    }
    try {
      if (editing.id) {
        await apiClient.put(`/api/party-addresses/${editing.id}`, payload)
      } else {
        await apiClient.post('/api/party-addresses', payload)
      }
      setEditing(null)
      loadAddresses()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Adres kaydedilemedi')
    }
  }

  const remove = async (id: number) => {
    await apiClient.delete(`/api/party-addresses/${id}`)
    loadAddresses()
  }

  return (
    <div>
      {addresses.length === 0 && !editing && <p className="form-hint">Henuz tanimli adres yok.</p>}
      {addresses.map((a) => (
        <div key={a.id} className="address-card">
          <div className="address-card-header">
            <strong>{a.title || 'Adres'}</strong>
            <span className={`status-badge ${a.isDefault ? 'status-approved' : 'status-default'}`}>
              {ADDRESS_TYPE_LABELS[a.addressType]}
              {a.isDefault ? ' - Varsayilan' : ''}
            </span>
          </div>
          <div>
            {[a.neighborhood, a.district, a.city, a.country].filter(Boolean).join(', ')}
            {a.postalCode ? ` ${a.postalCode}` : ''}
          </div>
          <div>{a.fullAddress}</div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => startEdit(a)}>
              Duzenle
            </button>
            <button type="button" className="btn btn-danger btn-sm" onClick={() => a.id && remove(a.id)}>
              Sil
            </button>
          </div>
        </div>
      ))}

      {editing ? (
        <div className="address-card">
          {error && <p className="form-error">{error}</p>}
          <div className="form-grid-2">
            <label>
              Adres Basligi
              <input value={editing.title} onChange={(e) => setEditing({ ...editing, title: e.target.value })} placeholder="orn. Merkez Ofis" />
            </label>
            <label>
              Adres Tipi
              <select
                value={editing.addressType}
                onChange={(e) => setEditing({ ...editing, addressType: e.target.value as PartyAddress['addressType'] })}
              >
                <option value="BOTH">Fatura + Sevkiyat</option>
                <option value="BILLING">Fatura Adresi</option>
                <option value="SHIPPING">Sevkiyat Adresi</option>
              </select>
            </label>
            <label>
              Ulke
              <select value={editing.country} onChange={(e) => setEditing({ ...editing, country: e.target.value })}>
                {COUNTRIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Il
              <select
                value={editing.provinceId}
                onChange={(e) => setEditing({ ...editing, provinceId: e.target.value ? Number(e.target.value) : '', districtId: '' })}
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
                value={editing.districtId}
                onChange={(e) => setEditing({ ...editing, districtId: e.target.value ? Number(e.target.value) : '' })}
                disabled={!editing.provinceId}
              >
                <option value="">Seciniz</option>
                {districts.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Mahalle
              <input value={editing.neighborhood} onChange={(e) => setEditing({ ...editing, neighborhood: e.target.value })} />
            </label>
            <label className="form-col-span-2">
              Acik Adres <span style={{ color: 'var(--color-danger)' }}>*</span>
              <textarea
                value={editing.fullAddress}
                onChange={(e) => setEditing({ ...editing, fullAddress: e.target.value })}
                rows={2}
                required
              />
            </label>
            <label>
              Posta Kodu
              <input value={editing.postalCode} onChange={(e) => setEditing({ ...editing, postalCode: e.target.value })} maxLength={5} />
            </label>
            <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
              <input type="checkbox" checked={editing.isDefault} onChange={(e) => setEditing({ ...editing, isDefault: e.target.checked })} />
              Varsayilan Yap
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-primary btn-sm" onClick={save}>
              Adresi Kaydet
            </button>
            <button type="button" className="btn btn-secondary btn-sm" onClick={cancelEdit}>
              Vazgec
            </button>
          </div>
        </div>
      ) : (
        <button type="button" className="btn btn-secondary" onClick={startAdd}>
          + Adres Ekle
        </button>
      )}
    </div>
  )
}
