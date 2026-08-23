import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { Package } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun
 * Listesi) ve docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste
 * Sablonu).
 *
 * bkz. GÖREV bölüm 1-2 (madde 44) - "+ Ekle"/"Duzenle" artik Modal ACMAZ,
 * tam sayfa `/inventory/products/new` ve `/inventory/products/:id/edit`
 * rotalarina yonlendirir (bkz. ProductFormPage.tsx).
 */
export function ProductListPage() {
  const [products, setProducts] = useState<Product[]>([])
  const navigate = useNavigate()

  const load = () => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }

  useEffect(load, [])

  const openNew = () => navigate('/inventory/products/new')
  const openEdit = (product: Product) => navigate(`/inventory/products/${product.id}/edit`)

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
    { key: 'barcode', header: 'Barkod', accessor: (p) => p.primaryBarcode ?? '-', filterType: 'text' },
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
          <>
            <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/stock-opening')}>
              Stok Açılış Fişi Ekle
            </button>
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Stok Ekle
            </button>
          </>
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
    </div>
  )
}
