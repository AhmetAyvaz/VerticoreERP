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

export interface Supplier {
  id?: number
  companyId?: number
  supplierCode?: string
  companyName: string
  taxNumber?: string
  iban?: string
  balance?: number
  isActive?: boolean
}

export interface Warehouse {
  id?: number
  companyId?: number
  warehouseName: string
  warehouseType?: 'FIXED' | 'VEHICLE'
}

export interface CashBankAccount {
  id?: number
  companyId?: number
  accountName: string
  accountType?: 'KASA' | 'BANKA'
  currency?: string
  bankName?: string
  iban?: string
  accountCode?: string
  currentBalance?: number
}

export interface CheckNote {
  id?: number
  companyId?: number
  instrumentType: 'CEK' | 'SENET'
  direction: 'ALINAN' | 'VERILEN'
  partyType: 'CUSTOMER' | 'SUPPLIER'
  partyId: number
  instrumentNumber?: string
  bankName?: string
  dueDate: string
  amount: number
  status?: string
  cashBankAccountId?: number
}

export interface ChartOfAccount {
  id?: number
  accountCode: string
  accountName: string
  parentCode?: string
  accountType?: string
  isActive?: boolean
}

export interface JournalEntryLine {
  accountCode: string
  description?: string
  debit: number
  credit: number
}

export interface JournalEntry {
  id?: number
  entryNumber?: string
  entryDate: string
  entryType?: string
  description?: string
  lines: JournalEntryLine[]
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
