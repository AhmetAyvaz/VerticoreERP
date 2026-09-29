import type { HelpEntry } from '../types'
import { SALES_PAGES, SALES_SECTIONS } from './sales'
import { SALES_DOC_PAGES } from './sales-docs'
import { SALES_MASTER_PAGES } from './sales-master'
import { SALES_MISC_PAGES } from './sales-misc'
import { PURCHASE_PAGES } from './purchases'
import { INVENTORY_MASTER_PAGES } from './inventory-master'
import { INVENTORY_OPS_PAGES } from './inventory-ops'
import { INVENTORY_REPORT_PAGES } from './inventory-reports'
import { PRICING_PAGES } from './pricing'
import { FINANCE_PAGES } from './finance'
import { ACCOUNTING_CORE_PAGES } from './accounting-core'
import { ACCOUNTING_EDEFTER_PAGES } from './accounting-edefter'
import { ACCOUNTING_SETUP_PAGES } from './accounting-setup'
import { HR_PAGES } from './hr'
import { SYSTEM_PAGES } from './system'
import { PLATFORM_PAGES } from './platform'
import { FORM_SECTIONS } from './sections'

/** Sayfa (rota) rehberleri — modül dosyaları buraya eklenir. */
export const PAGE_HELP: HelpEntry[] = [...SALES_PAGES, ...SALES_MASTER_PAGES, ...SALES_DOC_PAGES, ...SALES_MISC_PAGES, ...PURCHASE_PAGES, ...INVENTORY_MASTER_PAGES, ...INVENTORY_OPS_PAGES, ...INVENTORY_REPORT_PAGES, ...PRICING_PAGES, ...FINANCE_PAGES, ...ACCOUNTING_CORE_PAGES, ...ACCOUNTING_EDEFTER_PAGES, ...ACCOUNTING_SETUP_PAGES, ...HR_PAGES, ...SYSTEM_PAGES, ...PLATFORM_PAGES]

/** Bölüm (`FormSectionCard helpKey`) rehberleri. */
export const SECTION_HELP: HelpEntry[] = [...SALES_SECTIONS, ...FORM_SECTIONS]
