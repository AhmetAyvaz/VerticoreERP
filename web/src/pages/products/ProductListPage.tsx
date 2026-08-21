import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { Package } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { ProductForm } from './ProductForm'

/**
 * bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun
 * Listesi) ve docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste
 * Sablonu).
 */
export function ProductListPage() {
  const [products, setProducts] = useState<Product[]>([])
  const [searchParams, setSearchParams] = useSearchParams()
  const [editingId, setEditingId] = useState<number | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }

  useEffect(load, [])

  useEffect(() => {
    if (searchParams.get('openNew') === '1') {
      setEditingId(undefined)
      setModalOpen(true)
      searchParams.delete('openNew')
      setSearchParams(searchParams, { replace: true })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const openNew = () => {
    setEditingId(undefined)
    setModalOpen(true)
  }

  const openEdit = (product: Product) => {
    setEditingId(product.id)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (product: Product) => {
    const ok = await deleteWithConfirm((force) => apiClient.delete(`/api/inventory/products/${product.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<Product>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (p) => p.stockCode, filterType: 'text' },
    { key: 'productName', header: 'Urun Adi', accessor: (p) => p.productName, filterType: 'text' },
    {
      key: 'productType',
      header: 'Tip',
      accessor: (p) => p.productType,
      filterType: 'enum',
      enumOptions: ['TICARI_MAL', 'HAMMADDE', 'YARI_MAMUL', 'MAMUL', 'HIZMET'],
    },
    { key: 'barcode', header: 'Barkod', accessor: (p) => p.barcode, filterType: 'text' },
    { key: 'categoryPathLabel', header: 'Kategori', accessor: (p) => p.categoryPathLabel ?? '-', filterType: 'text' },
    { key: 'unit', header: 'Birim', accessor: (p) => p.unit, filterType: 'text' },
    { key: 'salesPrice', header: 'Satis Fiyati', accessor: (p) => p.salesPrice ?? 0, filterType: 'numberRange' },
    { key: 'currentStock', header: 'Mevcut Stok', accessor: (p) => p.currentStock ?? 0, filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Stok/Urun Listesi']}
        title="Urunler"
        badge={{ icon: Package, text: `${products.filter((p) => p.isActive !== false).length} Aktif Urun` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Ekle
          </button>
        }
      />
      <DataTable
        rows={products}
        columns={columns}
        getRowId={(p) => p.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        selectable
        searchPlaceholder="Urun ara..."
        storageKey="table_product_v1"
        defaultPinnedKeys={['stockCode', 'productName']}
      />
      {modalOpen && (
        <Modal title={editingId ? 'Urun Duzenle' : 'Yeni Urun'} onClose={() => setModalOpen(false)} wide>
          <ProductForm id={editingId} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}
