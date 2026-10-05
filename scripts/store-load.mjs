// bkz. Faz S / S11b - vitrin yük testi (bağımlılıksız). Kullanım:
//   node scripts/store-load.mjs <apiTabanı> <vitrinHost> [eşzamanlılık=20] [süreSn=15]
// Örn: node scripts/store-load.mjs http://localhost:8080 demo.vitrin.example.com 20 15
// Herkese açık okuma uçlarını (config, ürün listesi, ürün detayı, arama) paralel zorlar; p50/p95/p99 gecikme ve hata oranı basar.
// DİKKAT: Store API'nin oran sınırlayıcısı aynı IP'den gelen isteklere 429 döner; sınır testi ayrıca raporlanır.
const [base = 'http://localhost:8080', host = 'demo.vitrin.example.com', conc = '20', secs = '15'] = process.argv.slice(2)
const headers = { 'X-Store-Host': host }
const get = async (path) => {
  const t = performance.now()
  try {
    const r = await fetch(base + path, { headers })
    await r.arrayBuffer()
    return { ms: performance.now() - t, status: r.status }
  } catch {
    return { ms: performance.now() - t, status: 0 }
  }
}

const first = await (await fetch(base + '/api/store/products?size=1', { headers })).json().catch(() => ({}))
const slug = first.items?.[0]?.slug
const paths = ['/api/store/config', '/api/store/products?size=24', '/api/store/categories', '/api/store/products?q=demir&size=24', ...(slug ? [`/api/store/products/${slug}`] : [])]

const results = []
const end = Date.now() + Number(secs) * 1000
await Promise.all(Array.from({ length: Number(conc) }, async (_, w) => {
  let i = w
  while (Date.now() < end) results.push({ path: paths[i++ % paths.length], ...(await get(paths[(i - 1) % paths.length])) })
}))

const pct = (arr, p) => arr.length ? arr.slice().sort((a, b) => a - b)[Math.min(arr.length - 1, Math.floor(arr.length * p))] : 0
const byStatus = {}
for (const r of results) byStatus[r.status] = (byStatus[r.status] ?? 0) + 1
const ok = results.filter((r) => r.status === 200).map((r) => r.ms)
console.log(`İstek: ${results.length} (${(results.length / Number(secs)).toFixed(0)} istek/sn), eşzamanlılık ${conc}, süre ${secs} sn`)
console.log('Durum dağılımı:', JSON.stringify(byStatus))
console.log(`200 gecikme ms  p50=${pct(ok, 0.5).toFixed(0)}  p95=${pct(ok, 0.95).toFixed(0)}  p99=${pct(ok, 0.99).toFixed(0)}  max=${pct(ok, 1).toFixed(0)}`)
for (const p of paths) {
  const a = results.filter((r) => r.path === p && r.status === 200).map((r) => r.ms)
  console.log(`  ${p}  n=${a.length}  p95=${pct(a, 0.95).toFixed(0)}ms`)
}
