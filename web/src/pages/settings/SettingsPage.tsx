import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { SystemParameter } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { SettingsParameterForm } from './SettingsParameterForm'

const DATA_TYPE_OPTIONS = ['BOOLEAN', 'STRING', 'INTEGER', 'DECIMAL', 'ENUM']

/**
 * bkz. serp-spec.md SS4 (Modul Kurulum Ekranlari - Genel Kural) ve
 * docs/ui-patterns.md SS1/SS3/SS4. Tum 6 Kurulum ekrani (Satis/Satin Alma/
 * Stok/Finans/Muhasebe/Sistem) ayni parametre semasini (system_parameters)
 * module bazli okuyup yazdigi icin tek bir genel bilesen kullanilir; Ekle/
 * Duzenle standart Modal + tek kanonik form (SettingsParameterForm) uzerinden,
 * liste ise standart DataTable (arama + sutun filtresi + siralama) uzerinden
 * calisir.
 */
export function SettingsPage({ module, title }: { module: string; title: string }) {
  const [params, setParams] = useState<SystemParameter[]>([])
  const [editing, setEditing] = useState<SystemParameter | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<SystemParameter[]>('/api/settings/parameters', { params: { module } }).then((res) => setParams(res.data))
  }

  useEffect(load, [module])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }

  const openEdit = (p: SystemParameter) => {
    setEditing(p)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const displayValue = (p: SystemParameter) => {
    if (p.dataType === 'BOOLEAN') return p.paramValue === 'true' ? 'Evet' : 'Hayir'
    return p.paramValue || '-'
  }

  const columns: ColumnDef<SystemParameter>[] = [
    { key: 'paramKey', header: 'Parametre', accessor: (p) => p.paramKey, filterType: 'text', render: (p) => <code>{p.paramKey}</code> },
    { key: 'description', header: 'Aciklama', accessor: (p) => p.description ?? '', filterType: 'text' },
    { key: 'dataType', header: 'Tip', accessor: (p) => p.dataType, filterType: 'enum', enumOptions: DATA_TYPE_OPTIONS, width: '110px' },
    {
      key: 'paramValue',
      header: 'Deger',
      accessor: (p) => p.paramValue,
      filterType: 'text',
      render: (p) => (
        <span style={p.isActiveLogic === false ? { opacity: 0.55 } : undefined}>
          {displayValue(p)}
          {p.isActiveLogic === false && ' (placeholder)'}
        </span>
      ),
    },
  ]

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2>{title}</h2>
        <button type="button" className="btn btn-primary" onClick={openNew}>
          + Ekle
        </button>
      </div>
      <DataTable
        rows={params}
        columns={columns}
        getRowId={(p) => p.paramKey}
        onEdit={openEdit}
        searchPlaceholder="Parametre ara..."
      />
      {modalOpen && (
        <Modal title={editing ? `Duzenle: ${editing.paramKey}` : 'Yeni Parametre'} onClose={() => setModalOpen(false)}>
          <SettingsParameterForm module={module} existing={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
