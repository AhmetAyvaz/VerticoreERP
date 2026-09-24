// Her sayfa rotasının (App.tsx) bir yardım kaydı (src/help/content) olduğunu denetler.
// Kullanım: npm run check:help   (eksik varsa çıkış kodu 1)
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const app = readFileSync('src/App.tsx', 'utf8')
const routes = []
for (const m of app.matchAll(/<Route\s+path="([^"]+)"\s+element=\{([\s\S]*?)\}\s*\/>/g)) {
  const [, path, element] = m
  if (path.startsWith('/') || path.includes('*')) continue // giriş/davet/sıfırlama ve catch-all
  if (/<Navigate/.test(element)) continue // yönlendirmeler sayfa değil
  routes.push('/' + path)
}

const dir = 'src/help/content'
const patterns = []
for (const f of readdirSync(dir).filter((x) => x.endsWith('.ts'))) {
  const src = readFileSync(join(dir, f), 'utf8')
  for (const m of src.matchAll(/route:\s*'([^']+)'/g)) patterns.push(m[1])
  for (const m of src.matchAll(/alsoRoutes:\s*\[([^\]]*)\]/g)) {
    for (const x of m[1].matchAll(/'([^']+)'/g)) patterns.push(x[1])
  }
}
const compiled = patterns.map((p) => new RegExp(`^${p.replace(/:[A-Za-z]+/g, '[^/]+')}/?$`))

const missing = routes.filter((r) => !compiled.some((re) => re.test(r.replace(/:[A-Za-z]+/g, 'x'))))
console.log(`Rota: ${routes.length}, yardım kaydı: ${patterns.length}, eksik: ${missing.length}`)
if (missing.length) {
  console.log(missing.map((r) => '  - ' + r).join('\n'))
  process.exit(1)
}
