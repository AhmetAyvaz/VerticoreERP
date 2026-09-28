import { Scale } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'

interface LegalRateHistory {
  id: number
  paramValue: string
  validFrom: string
  validTo?: string | null
}

interface LegalRate {
  paramKey: string
  title: string
  description?: string
  unit?: string
  currentValue: string
  history: LegalRateHistory[]
}

const today = () => new Date().toISOString().slice(0, 10)

/** Muhasebe > Kurulum > Yasal Oranlar ve Eşikler: tarih aralıklı, şirket seviyesinde (kurulumda sorulmaz). */
export function LegalRatesPage() {
  const [rows, setRows] = useState<LegalRate[]>([])
  const [editing, setEditing] = useState<LegalRate | undefined>(undefined)

  const load = () => {
    apiClient.get<LegalRate[]>('/api/accounting/legal-rates').then((res) => setRows(res.data))
  }
  useEffect(load, [])

  const columns: ColumnDef<LegalRate>[] = [
    { key: 'title', header: 'Oran / Eşik', accessor: (r) => r.title, filterType: 'text' },
    {
      key: 'currentValue',
      header: 'Bugün Geçerli Değer',
      accessor: (r) => `${r.currentValue}${r.unit ? ` ${r.unit}` : ''}`,
      filterType: 'text',
      width: '190px',
    },
    {
      key: 'history',
      header: 'Tarihli Değerler',
      accessor: (r) => r.history.map((h) => `${h.validFrom}: ${h.paramValue}`).join(' | ') || 'Varsayılan',
      filterType: 'text',
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Yasal Oranlar ve Eşikler']}
        title="Yasal Oranlar ve Eşikler"
        badge={{ icon: Scale, text: `Toplam: ${rows.length} Kalem` }}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.paramKey}
        onEdit={setEditing}
        searchPlaceholder="Oran veya eşik ara..."
        storageKey="table_legal_rates_v1"
      />
      {editing && (
        <Modal title={editing.title} onClose={() => setEditing(undefined)}>
          <LegalRateForm
            rate={editing}
            onSaved={() => {
              setEditing(undefined)
              load()
            }}
          />
        </Modal>
      )}
    </div>
  )
}

function LegalRateForm({ rate, onSaved }: { rate: LegalRate; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [value, setValue] = useState('')
  const [validFrom, setValidFrom] = useState(today())
  const [note, setNote] = useState('')
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      await apiClient.post(`/api/accounting/legal-rates/${rate.paramKey}`, { value, validFrom, note: note.trim() || undefined })
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${rate.title}: ${validFrom} tarihinden itibaren ${value}` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Değer kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      {rate.description && <p className="form-hint">{rate.description}</p>}
      <p className="form-hint">
        Bugün geçerli: <strong>{rate.currentValue}{rate.unit ? ` ${rate.unit}` : ''}</strong>. Yeni değer, seçtiğiniz tarihten itibaren geçerli olur;
        önceki değer o tarihte sona erer. Belgeler kendi tarihindeki değere göre hesaplanır.
      </p>
      <div className="form-grid-2">
        <label>
          Yeni Değer{rate.unit ? ` (${rate.unit})` : ''} <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input type="number" step="0.0001" min={0} value={value} onChange={(e) => setValue(e.target.value)} required />
        </label>
        <label>
          Geçerlilik Başlangıcı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input type="date" value={validFrom} onChange={(e) => setValidFrom(e.target.value)} required />
        </label>
        <label className="form-col-span-2">
          Not (dayanak)
          <input value={note} onChange={(e) => setNote(e.target.value)} placeholder="Örn. Resmî Gazete tarihi/sayısı" />
        </label>
      </div>
      {rate.history.length > 0 && (
        <table className="data-table" style={{ marginTop: 'var(--space-3)' }}>
          <thead>
            <tr><th>Başlangıç</th><th>Bitiş</th><th>Değer</th></tr>
          </thead>
          <tbody>
            {rate.history.map((h) => (
              <tr key={h.id}><td>{h.validFrom}</td><td>{h.validTo ?? 'Açık'}</td><td>{h.paramValue}</td></tr>
            ))}
          </tbody>
        </table>
      )}
      <IfPageAction action="CREATE">
        <div className="card-actions">
          <button type="submit" className="btn btn-primary" disabled={saving}>
            Değeri Ekle
          </button>
        </div>
      </IfPageAction>
    </form>
  )
}
