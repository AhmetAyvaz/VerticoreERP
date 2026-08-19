// bkz. serp-spec.md com.serp.web.dto ile birebir alan adlari.

export interface LoginResponse {
  token: string
  userId: number
  companyId: number
  username: string
  role: string
}

export interface Vehicle {
  id: number
  plateNumber: string
  warehouseId?: number
}

export interface Customer {
  id: number
  companyName: string
}

export interface Product {
  id: number
  productName: string
  salesPrice?: number
}

export interface VanSaleLine {
  productId: number
  quantity: number
  unitPrice: number
  vatRate: number
}
