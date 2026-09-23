import { Ruler } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Unit } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { invalidateUnitCache } from '../../hooks/useUnitLabel'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). Ürün
 * formundaki serbest-metin birim kodu girişleri (Alternatif Birimler tablosu, eski sabit İkincil
 * Birim listesi) artık bu merkezi katalogdan seçilir - `ProductTypeListPage.tsx` ile AYNI desen
 * (düz tanım listesi, fiziksel silme yok, yalnızca Aktif/Pasif).
 */
export function UnitListPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Unit[]>([])
  const [editing, setEditing] = useState<Unit | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    invalidateUnitCache()
    apiClient.get<Unit[]>('/api/inventory/units').then((res) => setRows(res.data))
  }

  useEffect(load, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (u: Unit) => {
    setEditing(u)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (u: Unit) => {
    if (u.isSystem) {
      showNotification({ type: 'warning', title: 'Silinemez', message: 'Çekirdek birim silinemez, Pasife Al kullanın.' })
      return
    }
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/inventory/units/${u.id}`))
    if (ok) load()
  }

  const toggleStatus = async (u: Unit) => {
    await apiClient.put(`/api/inventory/units/${u.id}/status`, { isActive: !u.isActive })
    load()
  }

  const columns: ColumnDef<Unit>[] = [
    { key: 'unitNo', header: 'Birim Kodu', accessor: (u) => u.unitNo ?? '', filterType: 'text', width: '130px' },
    { key: 'gibCode', header: 'GİB Birim Kodu', accessor: (u) => u.gibCode ?? '', filterType: 'text', width: '150px' },
    {
      key: 'name',
      header: 'Birim Adı',
      accessor: (u) => u.name,
      filterType: 'text',
      render: (u) => (
        <span>
          {u.name}
          {u.isSystem && (
            <span className="status-badge status-default" style={{ marginLeft: '0.4rem', fontSize: '0.7rem' }}>
              ÇEKİRDEK
            </span>
          )}
        </span>
      ),
    },
    { key: 'symbol', header: 'Birim Sembolü', accessor: (u) => u.symbol ?? '', filterType: 'text', width: '140px' },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (u) => (u.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '120px',
      render: (u) => (
        <button
          type="button"
          className={`status-badge ${u.isActive ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(u)}
          title="Durumu değiştir"
        >
          {u.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Tanımlamalar', 'Birim Tanımlama']}
        title="Birim Tanımlama"
        badge={{ icon: Ruler, text: `Toplam: ${rows.length} Birim` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Birim Ekle
            </button>
          </IfPageAction>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(u) => u.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Birim ara..."
        storageKey="table_units_v2"
      />
      {modalOpen && (
        <Modal title={editing ? 'Birim Düzenle' : 'Yeni Birim'} onClose={() => setModalOpen(false)}>
          <UnitForm unit={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

interface GibUnitCode {
  code: string
  name: string
  symbol: string
}

const CUSTOM_SYMBOL = '__custom__'

function UnitForm({ unit, onSaved }: { unit?: Unit; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [gibCodes, setGibCodes] = useState<GibUnitCode[]>([])
  const [gibCode, setGibCode] = useState(unit?.gibCode ?? '')
  const [name, setName] = useState(unit?.name ?? '')
  // Ad, kullanıcı elle yazdıysa (ya da kayıtlı birim düzenleniyorsa) GİB seçimiyle EZİLMEZ.
  const [nameTouched, setNameTouched] = useState(!!unit)
  const [symbol, setSymbol] = useState(unit?.symbol ?? '')
  const [customSymbol, setCustomSymbol] = useState(false)
  const [isActive, setIsActive] = useState(unit?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    apiClient.get<GibUnitCode[]>('/api/inventory/units/gib-codes').then((res) => setGibCodes(res.data))
  }, [])

  // Sembol listesi: GİB listesindeki benzersiz semboller (+ kayıtlı birimin mevcut sembolü).
  const symbolOptions = Array.from(new Set([...gibCodes.map((g) => g.symbol), ...(symbol ? [symbol] : [])]))
  const symbolIsKnown = symbolOptions.includes(symbol)

  const onGibChange = (idx: number) => {
    const g = gibCodes[idx - 1]
    if (!g) return
    setGibCode(g.code)
    if (!nameTouched) setName(g.name)
    // Sembol GİB koduna göre önerilir (kullanıcı listeden değiştirebilir).
    setSymbol(g.symbol)
    setCustomSymbol(false)
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!gibCode || !name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'GİB Birim Kodu ve Birim Adı zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = { gibCode, name: name.trim(), symbol: symbol.trim() || undefined, isActive }
      if (unit?.id) {
        await apiClient.put(`/api/inventory/units/${unit.id}`, payload)
      } else {
        await apiClient.post('/api/inventory/units', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Birim kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  const gibIndex = gibCodes.findIndex((g) => g.code === gibCode) + 1

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Birim Kodu
          <input value={unit?.unitNo ?? 'Kaydedilince otomatik verilir'} disabled readOnly />
        </label>
        <label className="form-col-span-2">
          GİB Birim Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <SearchableSelect
            options={gibCodes}
            getId={(g) => gibCodes.indexOf(g) + 1}
            getLabel={(g) => `${g.code} — ${g.name}`}
            value={gibIndex || ''}
            onChange={onGibChange}
            placeholder="GİB birim kodu seçin..."
            required
          />
        </label>
        <label>
          Birim Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input
            value={name}
            onChange={(e) => {
              setName(e.target.value)
              setNameTouched(true)
            }}
            required
            placeholder="GİB kodu seçilince otomatik dolar"
          />
        </label>
        <label>
          Birim Sembolü
          {customSymbol || (symbol && !symbolIsKnown) ? (
            <input value={symbol} onChange={(e) => setSymbol(e.target.value)} maxLength={20} placeholder="Sembol yazın" />
          ) : (
            <select
              value={symbol}
              onChange={(e) => {
                if (e.target.value === CUSTOM_SYMBOL) {
                  setCustomSymbol(true)
                  setSymbol('')
                } else {
                  setSymbol(e.target.value)
                }
              }}
            >
              <option value="">Seçiniz...</option>
              {symbolOptions.map((s) => (
                <option key={s} value={s}>
                  {s}
                </option>
              ))}
              <option value={CUSTOM_SYMBOL}>Diğer (kendim yazacağım)</option>
            </select>
          )}
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
