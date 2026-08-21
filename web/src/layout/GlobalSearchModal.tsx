import { FileText, Package, Search, Users, X } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { Customer, Invoice, Product, Supplier } from '../api/types'

interface SearchResult {
  key: string
  category: string
  icon: typeof Users
  label: string
  sublabel?: string
  route: string
}

/**
 * bkz. GÖREV bölüm 4.1 (Hızlı Arama). Ctrl/Cmd+K veya Top Bar'daki arama
 * kutusuna tıklayınca açılan global arama modalı. Mevcut Liste uç
 * noktalarını (Musteri/Tedarikci/Urun/Fatura) tek seferde çekip
 * istemci tarafında filtreler - Faz 1'deki veri hacmi (tek şirket) için
 * ayrı bir backend arama uç noktası eklemeye gerek bırakmaz, DataTable'ın
 * zaten her ekranda yaptığı istemci-taraflı filtrelemeyle aynı yaklaşım.
 */
export function GlobalSearchModal({ onClose }: { onClose: () => void }) {
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [salesInvoices, setSalesInvoices] = useState<Invoice[]>([])
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    inputRef.current?.focus()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
    apiClient.get<Invoice[]>('/api/sales/invoices').then((res) => setSalesInvoices(res.data))
  }, [])

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const results = useMemo<SearchResult[]>(() => {
    const q = query.trim().toLowerCase()
    if (!q) return []
    const out: SearchResult[] = []
    for (const c of customers) {
      if (c.companyName?.toLowerCase().includes(q) || c.customerCode?.toLowerCase().includes(q)) {
        out.push({ key: `c-${c.id}`, category: 'Musteriler', icon: Users, label: c.companyName, sublabel: c.customerCode, route: '/sales/customers' })
      }
    }
    for (const s of suppliers) {
      if (s.companyName?.toLowerCase().includes(q) || s.supplierCode?.toLowerCase().includes(q)) {
        out.push({ key: `s-${s.id}`, category: 'Tedarikciler', icon: Users, label: s.companyName, sublabel: s.supplierCode, route: '/purchases/suppliers' })
      }
    }
    for (const p of products) {
      if (p.productName?.toLowerCase().includes(q) || p.stockCode?.toLowerCase().includes(q) || p.primaryBarcode?.toLowerCase().includes(q)) {
        out.push({ key: `p-${p.id}`, category: 'Urunler', icon: Package, label: p.productName, sublabel: p.stockCode, route: '/inventory/products' })
      }
    }
    for (const i of salesInvoices) {
      if (i.invoiceNumber?.toLowerCase().includes(q)) {
        out.push({ key: `i-${i.id}`, category: 'Faturalar', icon: FileText, label: i.invoiceNumber ?? '', sublabel: i.invoiceDate, route: '/sales/invoices' })
      }
    }
    return out.slice(0, 30)
  }, [query, customers, suppliers, products, salesInvoices])

  const grouped = useMemo(() => {
    const acc: Record<string, SearchResult[]> = {}
    for (const r of results) (acc[r.category] ??= []).push(r)
    return acc
  }, [results])

  const goTo = (route: string) => {
    navigate(route)
    onClose()
  }

  return (
    <div className="global-search-backdrop" onClick={onClose}>
      <div className="global-search-panel" onClick={(e) => e.stopPropagation()}>
        <div className="global-search-input-row">
          <Search size={18} className="global-search-icon" />
          <input
            ref={inputRef}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Musteri, tedarikci, urun veya fatura ara..."
            className="global-search-input"
          />
          <button type="button" className="global-search-close" onClick={onClose} aria-label="Kapat">
            <X size={16} />
          </button>
        </div>
        <div className="global-search-results">
          {query.trim() === '' && <div className="global-search-hint">Aramaya baslamak icin yazin. Kapatmak icin Esc.</div>}
          {query.trim() !== '' && results.length === 0 && <div className="global-search-hint">Sonuc bulunamadi.</div>}
          {Object.entries(grouped).map(([category, items]) => (
            <div key={category} className="global-search-group">
              <div className="global-search-group-title">{category}</div>
              {items.map((r) => {
                const Icon = r.icon
                return (
                  <button key={r.key} type="button" className="global-search-result" onClick={() => goTo(r.route)}>
                    <Icon size={16} />
                    <span className="global-search-result-label">{r.label}</span>
                    {r.sublabel && <span className="global-search-result-sub">{r.sublabel}</span>}
                  </button>
                )
              })}
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}
