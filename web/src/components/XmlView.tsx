/**
 * bkz. "Tüm e-Dönüşüm Modülleri" 4 - bağımlılık eklemeden hafif UBL/XML syntax-highlight.
 * Regex tabanlı, HTML-escape + renklendirme. Büyük XML'lerde de akıcıdır (tek pass).
 */
export function XmlView({ xml, maxHeight = 480 }: { xml: string; maxHeight?: number | string }) {
  return (
    <pre
      className="xml-view"
      style={{
        margin: 0,
        padding: 'var(--space-3)',
        background: 'var(--color-bg-code, #1e1e2e)',
        color: '#cdd6f4',
        borderRadius: 6,
        fontSize: '.78rem',
        lineHeight: 1.5,
        overflow: 'auto',
        maxHeight,
        whiteSpace: 'pre-wrap',
        wordBreak: 'break-word',
      }}
      // eslint-disable-next-line react/no-danger
      dangerouslySetInnerHTML={{ __html: highlight(xml) }}
    />
  )
}

function esc(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

function highlight(raw: string): string {
  if (!raw) return ''
  // pretty-print denemesi: > < arası satır sonu yoksa basit indent
  let xml = raw
  if (!/>\s*\n\s*</.test(xml) && xml.length < 200_000) {
    xml = xml.replace(/>\s*</g, '>\n<')
    let depth = 0
    xml = xml
      .split('\n')
      .map((line) => {
        const l = line.trim()
        if (!l) return ''
        if (/^<\/.+>/.test(l)) depth = Math.max(0, depth - 1)
        const out = '  '.repeat(depth) + l
        if (/^<[^!?/][^>]*[^/]>$/.test(l) && !/^<[^>]+\/>$/.test(l)) depth += 1
        return out
      })
      .join('\n')
  }

  return esc(xml)
    // yorumlar
    .replace(/(&lt;!--[\s\S]*?--&gt;)/g, '<span style="color:#6c7086">$1</span>')
    // <?xml ... ?>
    .replace(/(&lt;\?[\s\S]*?\?&gt;)/g, '<span style="color:#f9e2af">$1</span>')
    // etiketler + öznitelikler
    .replace(/(&lt;\/?)([\w:.-]+)((?:\s+[\w:.-]+="[^"]*")*)\s*(\/?&gt;)/g, (_m, open, tag, attrs, close) => {
      const a = String(attrs).replace(
        /([\w:.-]+)="([^"]*)"/g,
        '<span style="color:#89b4fa">$1</span>=<span style="color:#a6e3a1">"$2"</span>',
      )
      return `<span style="color:#7f849c">${open}</span><span style="color:#f38ba8">${tag}</span>${a}<span style="color:#7f849c">${close}</span>`
    })
}
