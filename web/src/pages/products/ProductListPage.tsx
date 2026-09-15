import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, ProductType } from '../../api/types'
import { Package, Plus, Repeat } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'

/**
 * bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun
 * Listesi) ve docs/ui-patterns.md (Tek Form Kaynagi + Standart Liste
 * Sablonu).
 *
 * bkz. GÖREV bölüm 1-2 (madde 44) - "+ Ekle"/"Duzenle" artik Modal ACMAZ,
 * tam sayfa `/inventory/products/new` ve `/inventory/products/:id/edit`
 * rotalarina yonlendirir (bkz. ProductFormPage.tsx).
 */
// bkz. PROGRESS madde 124 bölüm 3 - "TİP" kolonu: kod yerine Türkçe ad + değer-bazlı soft renkli
// badge (Fatura Listesi rozet temasıyla tutarlı). Seed kodları için sabit renk eşlemesi; özel
// eklenmiş tipler nötr `.status-badge` alır.
const PRODUCT_TYPE_BADGE_CLASS: Record<string, string> = {
  TICARI_MAL: 'status-badge-blue',
  HAMMADDE: 'status-badge-amber',
  YARI_MAMUL: 'status-badge-purple',
  MAMUL: 'status-badge-green',
  HIZMET: 'status-badge-gray',
}

export function ProductListPage() {
  const [products, setProducts] = useState<Product[]>([])
  const [productTypes, setProductTypes] = useState<ProductType[]>([])
  const navigate = useNavigate()

  const load = () => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }

  useEffect(load, [])

  useEffect(() => {
    apiClient
      .get<ProductType[]>('/api/inventory/product-types')
      .then((res) => setProductTypes(res.data))
      .catch(() => {})
  }, [])

  const productTypeName = (code?: string) =>
    productTypes.find((t) => t.code === code)?.name ?? code ?? '-'
  // bkz. PROGRESS madde 125 bölüm 1 - Hizmet (stoksuz) ürünlerde miktar hanelerinde sayı yerine badge.
  const isServiceProduct = (p: Product) => productTypes.some((t) => t.code === p.productType && t.isService)
  const stockCell = (p: Product, value: number) =>
    isServiceProduct(p) ? (
      <span className="status-badge status-badge-gray" style={{ fontSize: '0.7rem' }}>
        Hizmet (Stoksuz)
      </span>
    ) : (
      value.toLocaleString('tr-TR', { maximumFractionDigits: 3 })
    )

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
    {
      key: 'productName',
      header: 'Urun Adi',
      accessor: (p) => p.productName,
      filterType: 'text',
      // bkz. UI/UX yeniden tasarım paketi madde 1 - konsinye takipli ürünlerde küçük bir rozet;
      // tıklanınca o ürünün parti-bazlı bekleyen konsinye dökümünü gösteren rapora gider.
      // bkz. madde 11 - varsa ana ürün resmi küçük bir önizleme olarak ad'ın soluna eklenir.
      render: (p) => (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
          {p.primaryImageDataUri ? (
            <img
              src={p.primaryImageDataUri}
              alt=""
              style={{ width: 22, height: 22, objectFit: 'cover', borderRadius: 4, flexShrink: 0 }}
            />
          ) : (
            <span style={{ width: 22, height: 22, borderRadius: 4, background: 'var(--color-bg-muted, #f1f1f4)', flexShrink: 0 }} />
          )}
          {p.productName}
          {p.isConsignmentTracked && (
            <button
              type="button"
              className="status-badge"
              title="Konsinye takipli ürün - parti bazlı bekleyen miktarı görmek için tıklayın"
              onClick={(e) => {
                e.stopPropagation()
                navigate(`/inventory/reports/consignment-stock?productId=${p.id}`)
              }}
              style={{ cursor: 'pointer', border: 'none' }}
            >
              <Repeat size={11} style={{ marginRight: '0.25rem' }} />
              Konsinye
            </button>
          )}
        </span>
      ),
    },
    {
      key: 'productType',
      header: 'Tip',
      accessor: (p) => productTypeName(p.productType),
      filterType: 'enum',
      enumOptions: productTypes.length
        ? productTypes.map((t) => t.name)
        : ['Ticari Mal', 'Hammadde', 'Yarı Mamul', 'Mamul', 'Hizmet'],
      width: '130px',
      render: (p) =>
        p.productType ? (
          <span className={`status-badge ${PRODUCT_TYPE_BADGE_CLASS[p.productType] ?? ''}`}>
            {productTypeName(p.productType)}
          </span>
        ) : (
          '-'
        ),
    },
    { key: 'barcode', header: 'Barkod', accessor: (p) => p.primaryBarcode ?? '-', filterType: 'text' },
    { key: 'categoryPathLabel', header: 'Kategori', accessor: (p) => p.categoryPathLabel ?? '-', filterType: 'text' },
    { key: 'unit', header: 'Birim', accessor: (p) => p.unit, filterType: 'text' },
    { key: 'salesPrice', header: 'Satis Fiyati', accessor: (p) => p.salesPrice ?? 0, filterType: 'numberRange' },
    // bkz. PROGRESS madde 116 bölüm 33 - "Mevcut Stok" dört göstergeye ayrıştırıldı.
    // bkz. PROGRESS madde 125 bölüm 1 - Hizmet ürünlerde sayı yerine "Hizmet (Stoksuz)" badge.
    { key: 'currentStock', header: 'Fiili Stok', accessor: (p) => p.currentStock ?? 0, filterType: 'numberRange', width: '130px', render: (p) => stockCell(p, p.currentStock ?? 0) },
    { key: 'qtyReserved', header: 'Taahhut Edilen', accessor: (p) => p.qtyReserved ?? 0, filterType: 'numberRange', width: '130px', render: (p) => stockCell(p, p.qtyReserved ?? 0) },
    {
      key: 'availableStock',
      header: 'Kullanilabilir Stok',
      accessor: (p) => (p.currentStock ?? 0) - (p.qtyReserved ?? 0),
      filterType: 'numberRange',
      width: '150px',
      render: (p) => {
        if (isServiceProduct(p)) return stockCell(p, 0)
        const avail = (p.currentStock ?? 0) - (p.qtyReserved ?? 0)
        const critical = (p.criticalStockLevel ?? 0) > 0 && avail < (p.criticalStockLevel ?? 0)
        return (
          <span className={critical ? 'status-badge status-cancelled' : ''} style={{ fontWeight: 700, color: critical ? undefined : 'var(--color-primary, #7C3AED)' }}>
            {avail.toLocaleString('tr-TR', { maximumFractionDigits: 3 })}
          </span>
        )
      },
    },
    { key: 'qtyOnWay', header: 'Beklenen Tedarik', accessor: (p) => p.qtyOnWay ?? 0, filterType: 'numberRange', width: '140px', render: (p) => stockCell(p, p.qtyOnWay ?? 0) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Stok/Ürün Listesi']}
        title="Urunler"
        badge={{ icon: Package, text: `${products.filter((p) => p.isActive !== false).length} Aktif Urun` }}
        actions={
          // bkz. PROGRESS madde 137/138 - "Fiş İşlemleri ▾" droplist tamamen kaldırıldı; tek
          // "Yeni Fiş Ekle" butonu Merkezi Stok Fişleri Konsolunun tam-sayfa formuna gider.
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="PRODUCTS" entityLabel="Stok/Ürün" onImported={load} />
            <PermissionGuard permission="INVENTORY.PRODUCTS.CREATE">
              <>
                <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/vouchers/new')}>
                  Yeni Fiş Ekle
                </button>
                <button type="button" className="btn btn-primary" onClick={openNew}>
                  <Plus size={15} /> Yeni Stok Ekle
                </button>
              </>
            </PermissionGuard>
          </div>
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
    </div>
  )
}
