import type { HelpEntry } from '../types'
import { SALES_PAGES, SALES_SECTIONS } from './sales'
import { SALES_DOC_PAGES } from './sales-docs'
import { SALES_MASTER_PAGES } from './sales-master'
import { SALES_MISC_PAGES } from './sales-misc'
import { PURCHASE_PAGES } from './purchases'

/** Sayfa (rota) rehberleri — modül dosyaları buraya eklenir. */
export const PAGE_HELP: HelpEntry[] = [...SALES_PAGES, ...SALES_MASTER_PAGES, ...SALES_DOC_PAGES, ...SALES_MISC_PAGES, ...PURCHASE_PAGES]

/** Bölüm (`FormSectionCard helpKey`) rehberleri. */
export const SECTION_HELP: HelpEntry[] = [...SALES_SECTIONS]
