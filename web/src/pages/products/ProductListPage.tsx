import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, ProductType } from '../../api/types'
import { ArrowLeftRight, ChevronDown, FileText, Package, Plus } from 'lucide-react'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { PortalMenu } from '../../components/PortalMenu'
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
  const [transferModalOpen, setTransferModalOpen] = useState(false)
  // bkz. PROGRESS madde 120 bölüm 1 - "Stok Açılış Fişi Ekle" + "Depo Transfer Fişi Ekle"
  // butonları Fatura listesi stilinde tek "Fiş İşlemleri" dropdown'ında birleştirildi
  // (satır seçiminden bağımsız → parantez/sayı YOK).
  const [fisMenuOpen, setFisMenuOpen] = useState(false)
  const fisTriggerRef = useRef<HTMLButtonElement>(null)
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
    { key: 'productName', header: 'Urun Adi', accessor: (p) => p.productName, filterType: 'text' },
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
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Stok/Urun Listesi']}
        title="Urunler"
        badge={{ icon: Package, text: `${products.filter((p) => p.isActive !== false).length} Aktif Urun` }}
        actions={
          // bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master
          // promptu bölüm 1 - üç aksiyon butonu da artık AYNI `.btn-primary` (mor/indigo
          // gradyan, bkz. index.css) stilini paylaşıyor - eskiden "Stok Açılış Fişi Ekle"
          // `.btn-secondary` idi, GÖREV'in "TAMAMEN BİREBİR HİZALANACAK" talebiyle standardize
          // edildi. Sıralama GÖREV'in birebir istediği gibi: Açılış -> Transfer -> Yeni Stok.
          // bkz. PROGRESS madde 120 bölüm 7 - sıra: [İşlemler (Excel)] → [Fiş İşlemleri] → [+ Yeni Stok Ekle].
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="PRODUCTS" entityLabel="Stok/Ürün" onImported={load} />
            <PermissionGuard permission="INVENTORY.PRODUCTS.CREATE">
              <>
                <div style={{ position: 'relative', display: 'inline-block' }}>
                  <button ref={fisTriggerRef} type="button" className="btn btn-secondary" onClick={() => setFisMenuOpen((v) => !v)}>
                    Fiş İşlemleri <ChevronDown size={14} />
                  </button>
                  <PortalMenu open={fisMenuOpen} anchorRef={fisTriggerRef} onClose={() => setFisMenuOpen(false)} align="left" minWidth={230}>
                    <button type="button" className="dropdown-item" onClick={() => { setFisMenuOpen(false); navigate('/inventory/stock-opening') }}>
                      <FileText size={14} /> Stok Açılış Fişi Ekle
                    </button>
                    <button type="button" className="dropdown-item" onClick={() => { setFisMenuOpen(false); setTransferModalOpen(true) }}>
                      <ArrowLeftRight size={14} /> Depo Transfer Fişi Ekle
                    </button>
                  </PortalMenu>
                </div>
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
