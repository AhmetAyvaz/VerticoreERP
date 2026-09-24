# SERP — Proje Talimatları

## Spesifikasyon

Bu projenin teknik ve fonksiyonel spesifikasyonu **`serp-spec.md`** dosyasındadır.
Parametrik KOBİ ERP sisteminin Faz 1 kapsamını (mimari kararlar, modüller, ekranlar,
parametreler, veritabanı şeması, fazlandırma planı ve beklenen çıktılar) tanımlar.
Herhangi bir görevi yapmadan önce ilgili bölümü `serp-spec.md`'den oku; şemadaki
tablo/alan adları, parametre isimleri ve iş kuralları oradaki tanımlarla birebir
uyumlu olmalı.

## İlerleme Takibi

Proje ilerlemesi **`PROGRESS.md`** dosyasındaki checklist üzerinden takip edilir.

Kurallar:
1. Bir görev üzerinde çalışmaya başlamadan önce `PROGRESS.md`'yi oku, sıradaki
   işaretlenmemiş görevi belirle.
2. Bir görev tamamlandığında `PROGRESS.md`'deki ilgili kutucuğu **hemen**
   işaretle (`- [ ]` → `- [x]`). Görevi bitirip checklist'i güncellemeden
   bırakma.
3. Aksi açıkça istenmedikçe, aynı oturumda tek seferde yalnızca bir görev
   (bir checklist maddesi) tamamlanır; sonraki görev için kullanıcıdan onay
   beklenir.

## Git Commit Kuralı

- Bu depo `https://github.com/AhmetAyvaz/VerticoreERP.git` adresine bağlıdır (remote: `origin`).
- Her görev tamamlanıp `PROGRESS.md` güncellendikten sonra ve genel olarak her
  önemli aşamadan sonra (yeni migration, yeni modül/servis, önemli refactor vb.)
  bir git commit atılır. Commit mesajı yapılan işi ve varsa ilgili
  `PROGRESS.md` maddesini kısaca özetlemelidir.
- Commit'ten önce ilgili dosyalar isim isim `git add` ile eklenir
  (`git add -A` / `git add .` kullanılmaz).
- `origin`'e push işlemi yalnızca kullanıcı açıkça isterse yapılır.

## Mimari Özeti

- **Backend:** Spring Boot 3.3 / Java 21 (`src/main/java/com/serp`): `web` (REST/GraphQL controller),
  `service` (iş kuralları), `domain` + `repository` (JPA), `engine` (parametrik yevmiye kural motoru),
  `security/rbac` (`PermissionCatalog` tek RBAC kaynağı). Şema: Flyway (`src/main/resources/db/migration`).
- **Web:** React/TS (`web/src`: `pages`, `components`, `api`). **Mobil:** Expo (`mobile/`).
- Para/oran işlemleri `BigDecimal` ile yapılır; yeni REST ucu `PermissionCatalog`'a eklenir.

## Komutlar

- Backend: `mvn -o spring-boot:run` (8080) · Test: `mvn test` (testler geliştirme DB'sini paylaşır, port 5433)
- Web: `cd web && npm run dev` (5173) · Derleme: `npm run build`
- Kod grafı: `graphify update .` (çıktı `graphify-out/`, git'e girmez). Yol boşluk içerdiği için
  Windows'ta kısa yol (8.3) ile çalıştırmak gerekebilir.

## Araçlar ve Kurallar

- **Context7 MCP:** Kütüphane/framework API'si (Spring, React, Flyway, Playwright vb.) için
  tahmin yürütme; önce Context7 ile güncel dokümana bak (sorguya `use context7` ekle).
- **Playwright MCP:** UI doğrulaması için tarayıcıyı Playwright MCP ile sür.
- **Graphify:** Mimari/bağımlılık sorularında önce `graphify-out/GRAPH_REPORT.md` ve
  `graphify query/path/explain` kullan; ardından ilgili dosyayı oku.
- **Kural setleri (her değişiklikte geçerli):**
  @.claude/skills/ponytail.md
  @.claude/skills/strix-security.md
- `.claude/skills` ve `.claude/agents`: proje skill/agent tanımları. `.claude/memory`: proje notları.

## Bağlam Optimizasyonu (Headroom)

- Terminal çıktısını kısa tut: `head`/`tail`, `grep -c`, `--quiet`, `| tail -20`; tam log'u dosyaya yaz.
- Büyük dosyayı bütün okuma; `offset/limit` veya `grep` ile ilgili bölümü oku.
- Aynı bilgiyi tekrar okuma/türetme; kararları ve bulguları kısa özetle.
- Uzun araştırma/aramayı alt ajana ver, yalnızca sonucu al.
- Yanıtlar kısa ve sonuç odaklı olsun.
