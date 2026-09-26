import { Eye, ListOrdered, Play, ScanLine } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { StockCounting, StockCountingSummary, Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { LookupField } from '../../components/LookupField'
import { warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'

const STATUS_LABELS: Record<StockCountingSummary['status'], string> = {
  SAYIMDA: 'Sayımda',
  DURDURULDU: 'Durduruldu',
  ONAY_BEKLIYOR: 'Onay Bekliyor',
  TAMAMLANDI: 'Tamamlandı',
  CANCELLED: 'İptal Edildi',
}
const STATUS_BADGE: Record<StockCountingSummary['status'], string> = {
  SAYIMDA: 'status-open',
  DURDURULDU: 'status-draft',
  ONAY_BEKLIYOR: 'status-pending',
  TAMAMLANDI: 'status-approved',
  CANCELLED: 'status-cancelled',
}

/**
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt bölüm "Sidebar" - STOK
 * modülü altında sidebar'a eklenen TEK sayfa (`/inventory/counting/list`). Barkod Okutma
 * (Sayfa 2) ve Fark Analiz (Sayfa 3) ekranları sidebar'da YER ALMAZ, yalnızca buradaki
 * durum-bazlı aksiyon butonlarından açılır.
 */
export function StockCountingListPage() {
  const navigate = useNavigate()
  const [countings, setCountings] = useState<StockCountingSummary[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [showModal, setShowModal] = useState(false)
  const [warehouseId, setWarehouseId] = useState('')
  const [responsibleName, setResponsibleName] = useState('')
  const [description, setDescription] = useState('')
  const [isBlindCounting, setIsBlindCounting] = useState(true)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  const load = () => {
    apiClient.get<StockCountingSummary[]>('/api/inventory/counting').then((res) => setCountings(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data.filter((w) => w.isActive !== false)))
  }, [])

  const openNew = () => {
    setWarehouseId(warehouses.find((w) => w.isDefault)?.id?.toString() ?? (warehouses[0]?.id?.toString() ?? ''))
    setResponsibleName('')
    setDescription('')
    setIsBlindCounting(true)
    setShowModal(true)
  }

  const startCounting = async () => {
    if (!warehouseId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Depo seçiniz' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<StockCounting>('/api/inventory/counting', {
        warehouseId: Number(warehouseId),
        responsibleName: responsibleName || undefined,
        description: description || undefined,
        isBlindCounting,
      })
      setShowModal(false)
      // bkz. GÖREV bölüm 1 - yeni oluşturulan fiş SAYIMDA durumundadır, doğrudan okutma
      // ekranına yönlendirilir (kendi başlattığın sayıma "Katıl" demek anlamsız olurdu).
      navigate(`/inventory/counting/scanner/${res.data.id}`)
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      showNotification({ type: 'error', title: 'Sayım Başlatılamadı', message: message ?? 'Sayım başlatılamadı' })
    } finally {
      setSaving(false)
    }
  }

  const resumeAndJoin = async (id: number) => {
    await apiClient.post(`/api/inventory/counting/${id}/resume`)
    navigate(`/inventory/counting/scanner/${id}`)
  }

  const columns: ColumnDef<StockCountingSummary>[] = [
    {
      key: 'countingNumber',
      header: 'Fiş No',
      accessor: (c) => c.countingNumber,
      filterType: 'text',
      render: (c) => <span className="doc-number-badge">{c.countingNumber}</span>,
    },
    { key: 'warehouseName', header: 'Depo Adı', accessor: (c) => c.warehouseName, filterType: 'text' },
    {
      key: 'isBlindCounting',
      header: 'Sayım Tipi',
      accessor: (c) => (c.isBlindCounting ? 'Kör Sayım' : 'Açık Sayım'),
      filterType: 'enum',
      enumOptions: ['Kör Sayım', 'Açık Sayım'],
      render: (c) => <span className={`status-badge ${c.isBlindCounting ? 'status-default' : 'status-open'}`}>{c.isBlindCounting ? 'Kör Sayım' : 'Açık Sayım'}</span>,
    },
    {
      key: 'participantNames',
      header: 'Katılan Personeller',
      accessor: (c) => c.participantNames.join(', '),
      filterType: 'text',
      render: (c) =>
        c.participantNames.length === 0
          ? '-'
          : c.participantNames.map((name, idx) => (
              <span key={idx} className="status-badge status-default" style={{ marginRight: '0.25rem' }}>
                {name}
              </span>
            )),
    },
    {
      key: 'createdAt',
      header: 'Tarih',
      accessor: (c) => c.createdAt ?? '',
      filterType: 'dateRange',
      render: (c) => (c.createdAt ? new Date(c.createdAt).toLocaleDateString('tr-TR') : '-'),
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (c) => STATUS_LABELS[c.status],
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABELS),
      render: (c) => <span className={`status-badge ${STATUS_BADGE[c.status]}`}>{STATUS_LABELS[c.status]}</span>,
    },
    { key: 'totalQuantity', header: 'Toplam Miktar', accessor: (c) => c.totalQuantity ?? 0, filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Stok Sayım Fişleri']}
        title="Stok Sayım Fişleri"
        badge={{ icon: ListOrdered, text: `${countings.length} Fiş` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Sayım Başlat
            </button>
          </IfPageAction>
        }
      />

      <DataTable
        rows={countings}
        columns={columns}
        getRowId={(c) => c.id}
        searchPlaceholder="Sayım fişi ara..."
        storageKey="table_stock_counting_v1"
        actionsWidth="110px"
        emptyMessage="Kayıt bulunamadı."
        renderRowActions={(c) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            {c.status === 'SAYIMDA' && (
              <button type="button" title="Sayıma Katıl" onClick={() => navigate(`/inventory/counting/scanner/${c.id}`)}>
                <ScanLine size={16} />
              </button>
            )}
            {c.status === 'DURDURULDU' && (
              <button type="button" title="Sayıma Devam Et" onClick={() => resumeAndJoin(c.id)}>
                <Play size={16} />
              </button>
            )}
            {(c.status === 'ONAY_BEKLIYOR' || c.status === 'TAMAMLANDI') && (
              <button type="button" title="Fark & Analiz" onClick={() => navigate(`/inventory/counting/diff-analysis/${c.id}`)}>
                <Eye size={16} />
              </button>
            )}
          </div>
        )}
      />

      {showModal && (
        <Modal title="Yeni Sayım Başlat" onClose={() => setShowModal(false)}>
          <div className="form-grid-2">
            <label>
              Depo *
              <LookupField
                options={warehouses}
                getId={(w) => w.id!}
                columns={warehouseLookupColumns}
                getDisplayLabel={warehouseDisplayLabel}
                searchText={warehouseSearchText}
                value={warehouseId ? Number(warehouseId) : ''}
                onChange={(id) => setWarehouseId(String(id))}
                placeholder="Depo ara..."
              />
            </label>
            <label>
              Ana Sorumlu
              <input type="text" value={responsibleName} onChange={(e) => setResponsibleName(e.target.value)} placeholder="Sayımı baslatan personel" />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
            </label>
            <label className="form-col-span-2">
              Sayım Modu
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem', marginTop: '0.4rem' }}>
                <label className="field-checkbox" style={{ alignItems: 'flex-start' }}>
                  <input type="radio" name="blindMode" checked={isBlindCounting} onChange={() => setIsBlindCounting(true)} />
                  <span>
                    <strong>Kör Sayım (Varsayılan)</strong>
                    <br />
                    <span className="form-hint">Sistem stogunu gizle (personel mevcut stok miktarını gormeden sayım yapar).</span>
                  </span>
                </label>
                <label className="field-checkbox" style={{ alignItems: 'flex-start' }}>
                  <input type="radio" name="blindMode" checked={!isBlindCounting} onChange={() => setIsBlindCounting(false)} />
                  <span>
                    <strong>Açık Sayım</strong>
                    <br />
                    <span className="form-hint">Sistem stogunu göster (personel sistemdeki beklenen stok miktarını gorerek sayım yapar).</span>
                  </span>
                </label>
              </div>
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={startCounting} disabled={saving}>
              Sayımı Başlat
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
