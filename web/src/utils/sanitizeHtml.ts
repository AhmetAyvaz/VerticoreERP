/** Önizleme için HTML süzgeci: script/iframe/object/embed/style-dışı tehlikeli öğeleri, on* olay özniteliklerini ve javascript: bağlantılarını kaldırır. */
export function sanitizeHtml(html: string): string {
  const doc = new DOMParser().parseFromString(html, 'text/html')
  doc.querySelectorAll('script, iframe, object, embed, link, meta, base, form').forEach((el) => el.remove())
  doc.body.querySelectorAll('*').forEach((el) => {
    for (const attr of Array.from(el.attributes)) {
      const name = attr.name.toLowerCase()
      const value = attr.value.trim().toLowerCase()
      if (name.startsWith('on') || ((name === 'href' || name === 'src' || name === 'xlink:href') && /^(javascript|data|vbscript):/.test(value))) {
        el.removeAttribute(attr.name)
      }
    }
  })
  return doc.body.innerHTML
}
