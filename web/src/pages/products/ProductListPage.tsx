import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'
import { ArrowLeftRight, Package, PackagePlus, Plus } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { Modal } from '../../components/Modal'
import { StockTransferModal } from './StockTransferModal'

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
  const [transferModalOpen, setTransferModalOpen] = useState(false)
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
    {
      key: 'stockCode',
      header: 'Stok Kodu',
      accessor: (p) => p.stockCode,
      filterType: 'text',
      width: '150px',
      // bkz. PROGRESS madde 119 bölüm 1 - kayıt numarası ortak MAVİ `.doc-number-badge`.
      render: (p) => (
        <button type="button" className="doc-number-badge" onClick={() => openEdit(p)}>
          {p.stockCode}
        </button>
      ),
    },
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
    // bkz. PROGRESS madde 116 bölüm 33 - "Mevcut Stok" dört göstergeye ayrıştırıldı.
    { key: 'currentStock', header: 'Fiili Stok', accessor: (p) => p.currentStock ?? 0, filterType: 'numberRange', width: '110px' },
    { key: 'qtyReserved', header: 'Taahhut Edilen', accessor: (p) => p.qtyReserved ?? 0, filterType: 'numberRange', width: '120px' },
    {
      key: 'availableStock',
      header: 'Kullanilabilir Stok',
      accessor: (p) => (p.currentStock ?? 0) - (p.qtyReserved ?? 0),
      filterType: 'numberRange',
      width: '140px',
      render: (p) => {
        const avail = (p.currentStock ?? 0) - (p.qtyReserved ?? 0)
        const critical = (p.criticalStockLevel ?? 0) > 0 && avail < (p.criticalStockLevel ?? 0)
        return (
          <span className={critical ? 'status-badge status-cancelled' : ''} style={{ fontWeight: 700, color: critical ? undefined : 'var(--color-primary, #7C3AED)' }}>
            {avail.toLocaleString('tr-TR', { maximumFractionDigits: 3 })}
          </span>
        )
      },
    },
    { key: 'qtyOnWay', header: 'Beklenen Tedarik', accessor: (p) => p.qtyOnWay ?? 0, filterType: 'numberRange', width: '130px' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Stok/Urun Listesi']}
        title="Urunler"
        badge={{ icon: Package, text: `${products.filter((p) => p.isActive !== false).length} Aktif Urun` }}
        actions={
          // bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master
          // promptu bölüm 1 - üç aksiyon butonu da artık AYNI `.btn-primary` (mor/indigo
          // gradyan, bkz. index.css) stilini paylaşıyor - eskiden "Stok Açılış Fişi Ekle"
          // `.btn-secondary` idi, GÖREV'in "TAMAMEN BİREBİR HİZALANACAK" talebiyle standardize
          // edildi. Sıralama GÖREV'in birebir istediği gibi: Açılış -> Transfer -> Yeni Stok.
          <PermissionGuard permission="INVENTORY.PRODUCTS.CREATE">
            <>
              <button type="button" className="btn btn-primary" onClick={() => navigate('/inventory/stock-opening')}>
                <PackagePlus size={15} /> Stok Açılış Fişi Ekle
              </button>
              <button type="button" className="btn btn-primary" onClick={() => setTransferModalOpen(true)}>
                <ArrowLeftRight size={15} /> Depo Transfer Fişi Ekle
              </button>
              <button type="button" className="btn btn-primary" onClick={openNew}>
                <Plus size={15} /> Yeni Stok Ekle
              </button>
            </>
          </PermissionGuard>
        }
      />
      <DataTable
        rows={products}
        columns={columns}
        getRowId={(p) => p.id!}
        onEdit={openEdit}
        editPermission="INVENTORY.PRODUCTS.UPDATE"
        onDelete={onDelete}
        deletePermission="INVENTORY.PRODUCTS.DELETE"
        selectable
        searchPlaceholder="Urun ara..."
        storageKey="table_product_v1"
      />
      {transferModalOpen && (
        <Modal title="Depo Transfer Fişi Ekle" onClose={() => setTransferModalOpen(false)} wide>
          <StockTransferModal
            products={products}
            onClose={() => setTransferModalOpen(false)}
            onSaved={() => {
              setTransferModalOpen(false)
              load()
            }}
          />
        </Modal>
      )}
    </div>
  )
}
