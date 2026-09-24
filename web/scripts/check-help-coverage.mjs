// Her sayfa rotasının (App.tsx) bir yardım kaydı (src/help/content) olduğunu denetler.
// Kullanım: npm run check:help   (eksik varsa çıkış kodu 1)
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const app = readFileSync('src/App.tsx', 'utf8')
const routes = []
for (const m of app.matchAll(/<Route\s+path="([^"]+)"\s+element=\{([\s\S]*?)\}\s*\/>/g)) {
  const [, path, element] = m
  if (path.startsWith('/') || path === '*') continue // giriş/davet/sıfırlama ve catch-all
  if (/<Navigate/.test(element)) continue // yönlendirmeler sayfa değil
  routes.push('/' + path)
}

const dir = 'src/help/content'
const patterns = readdirSync(dir)
  .filter((f) => f.endsWith('.ts'))
  .flatMap((f) => [...readFileSync(join(dir, f), 'utf8').matchAll(/route:\s*'([^']+)'/g)].map((m) => m[1]))
const compiled = patterns.map((p) => new RegExp(`^${p.replace(/:[A-Za-z]+/g, '[^/]+')}/?$`))

const missing = routes.filter((r) => !compiled.some((re) => re.test(r.replace(/:[A-Za-z]+/g, 'x'))))
console.log(`Rota: ${routes.length}, yardım kaydı: ${patterns.length}, eksik: ${missing.length}`)
if (missing.length) {
  console.log(missing.map((r) => '  - ' + r).join('\n'))
  process.exit(1)
}
