// bkz. serp-spec.md ilgili DTO'lar (com.serp.web.dto) ile birebir alan adlari.

export interface LoginResponse {
  token: string
  userId: number
  companyId: number
  username: string
  role: string
}

export interface MenuItem {
  route: string
  label: string
  module: string
  enabled: boolean
}

export interface Customer {
  id?: number
  companyId?: number
  customerCode?: string
  companyName: string
  taxNumber?: string
  riskLimit?: number
  balance?: number
  isActive?: boolean
}

export interface Product {
  id?: number
  companyId?: number
  stockCode?: string
  productName: string
  productType?: string
  unit?: string
  purchasePrice?: number
  salesPrice?: number
  purchaseVatRate?: number
  salesVatRate?: number
  criticalStockLevel?: number
  currentStock?: number
  isActive?: boolean
}

export interface InvoiceItem {
  productId: number
  quantity: number
  unitPrice: number
  discount1?: number
  discount2?: number
  vatRate: number
  withholdingRate?: number
  lineTotal?: number
}

export interface SystemParameter {
  id?: number
  paramKey: string
  paramValue: string
  dataType: 'BOOLEAN' | 'STRING' | 'INTEGER' | 'DECIMAL' | 'ENUM'
  module: string
  description?: string
  isActiveLogic?: boolean
}

export interface Invoice {
  id?: number
  companyId?: number
  invoiceNumber?: string
  customerId?: number
  warehouseId?: number
  invoiceDate: string
  dueDate?: string
  paymentType?: 'CASH' | 'CREDIT'
  status?: string
  netTotal?: number
  vatTotal?: number
  grandTotal?: number
  source?: 'STANDARD' | 'POS' | 'VAN_SALES'
  items: InvoiceItem[]
}
