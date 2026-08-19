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

- Bu depo `git@github.com:AhmetAyvaz/SERP.git` adresine bağlıdır (remote: `origin`).
- Her görev tamamlanıp `PROGRESS.md` güncellendikten sonra ve genel olarak her
  önemli aşamadan sonra (yeni migration, yeni modül/servis, önemli refactor vb.)
  bir git commit atılır. Commit mesajı yapılan işi ve varsa ilgili
  `PROGRESS.md` maddesini kısaca özetlemelidir.
- Commit'ten önce ilgili dosyalar isim isim `git add` ile eklenir
  (`git add -A` / `git add .` kullanılmaz).
- `origin`'e push işlemi yalnızca kullanıcı açıkça isterse yapılır.
