import { COMMON_HELP } from './content/common'
import { PAGE_HELP, SECTION_HELP } from './content'
import type { HelpEntry } from './types'

/** `/sales/customers/:id/edit` → eşleşme düzenli ifadesi. */
function toRegex(route: string): RegExp {
  // Rotalar yalnızca harf/rakam/-/_/:/ içerir; :param → tek bölüm eşleşmesi.
  return new RegExp(`^${route.replace(/:[A-Za-z]+/g, '[^/]+')}/?$`)
}

// Parametresiz (daha özel) desenler önce denenir.
const COMPILED = PAGE_HELP.flatMap((e) => [e.route, ...(e.alsoRoutes ?? [])].filter((r): r is string => !!r).map((route) => ({ route, regex: toRegex(route), entry: e })))
  // Parametresiz (daha özel) desenler önce denenir.
  .sort((a, b) => (a.route.split(':').length - b.route.split(':').length) || b.route.length - a.route.length)

const SECTIONS = new Map(SECTION_HELP.filter((e) => e.key).map((e) => [e.key as string, e]))

/** Sayfa yardımı: rotaya uyan kayıt, yoksa ortak liste/form rehberi (boş dönmez). */
export function resolveHelp(pathname: string): HelpEntry {
  return COMPILED.find((c) => c.regex.test(pathname))?.entry ?? COMMON_HELP
}

export function hasPageHelp(pathname: string): boolean {
  return COMPILED.some((c) => c.regex.test(pathname))
}

export function resolveSectionHelp(key: string): HelpEntry | undefined {
  return SECTIONS.get(key)
}
