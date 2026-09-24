import type { HelpEntry } from '../types'
import { SALES_PAGES, SALES_SECTIONS } from './sales'

/** Sayfa (rota) rehberleri — modül dosyaları buraya eklenir. */
export const PAGE_HELP: HelpEntry[] = [...SALES_PAGES]

/** Bölüm (`FormSectionCard helpKey`) rehberleri. */
export const SECTION_HELP: HelpEntry[] = [...SALES_SECTIONS]
