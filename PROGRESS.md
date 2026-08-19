# SERP Faz 1 — İlerleme Takibi

Bu checklist, `serp-spec.md` §15 (Beklenen Çıktılar ve Başlangıç Adımları) ve
§14 (Fazlandırma Önerisi) temel alınarak oluşturulmuştur. Her madde ayrı,
işaretlenebilir bir görevdir. Bir görev bitince ilgili kutucuk işaretlenir ve
commit atılır (bkz. `CLAUDE.md`).

## Faz 1 — Başlangıç Adımları (§15)

- [x] 1. PostgreSQL veritabanı şemasını (§13) migration dosyaları olarak oluştur (partial unique index'ler dahil)
- [ ] 2. Java Spring Boot Domain Entity sınıflarını ve satır-tabanlı (`posting_rule_lines`) Parametrik Rule Engine servis mimarisini (Strategy deseniyle) oluştur
- [ ] 3. Fatura/iade onaylandığında `posting_rules` + `posting_rule_lines`'ı okuyup `{DEFAULT_CASH_ACCOUNT}` / `{DEFAULT_PAYMENT_ACCOUNT}` gibi token'ları belgenin `source` alanına göre çözümleyerek otomatik Yevmiye Kaydı üreten Java kod bloklarını oluştur
- [ ] 4. Aşağıdaki iş akışlarını uygula:
  - [ ] 4a. Açık irsaliye → fatura dönüştürme akışı
  - [ ] 4b. İrsaliye iptali → otomatik stok ters kaydı akışı
  - [ ] 4c. Sıcak satış → araç mutabakatı → otomatik düzeltme akışı
  - [ ] 4d. Satış/alış iadesi → otomatik muhasebe akışı
- [ ] 5. `GET /api/config/menu` uç noktasını oluştur

## Faz 2 (kapsam dışı — gelecek, §14)

- [ ] e-Fatura/e-Arşiv gerçek API entegrasyonu
- [ ] Çoklu döviz desteği
- [ ] Tam ekran-bazlı RBAC
- [ ] Çoklu şirket geçişi
- [ ] Sıcak satışta offline senkronizasyon
- [ ] Çek/senedin muhasebe (yevmiye) entegrasyonu
- [ ] Placeholder toggle'ların gerçek iş mantığına bağlanması

## Faz 3 (kapsam dışı — gelecek, §14)

- [ ] Üretim/BOM/Reçete modülü
- [ ] "Küçük Fabrika" sektörel preset'i

## Faz 4 (kapsam dışı — gelecek, §14)

- [ ] Gelişmiş raporlama (BI)
- [ ] 3. parti pazaryeri entegrasyonları
- [ ] Mobil özel akışlar
