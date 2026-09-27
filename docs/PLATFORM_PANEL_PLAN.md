# Şirket Üstü Panel (Platform Konsolu) — Araştırma Özeti ve Plan

Tarih: 2026-09-27 · Durum: Plan (onaylanan kararlar aşağıda) · Uygulama başlamadı.

## 1. Kararlar (kullanıcı onayı)
| Konu | Karar |
|---|---|
| Yetkilendirme | Paket + modül + şirket bazlı ekran/akış istisnası |
| Kurulum | Sihirbaz + sektör şablonları |
| İzleme | Olay denetimi + ekran ziyareti; kişi adı varsayılan maskeli, açma gerekçeli ve denetimli; KVKK aydınlatması |
| Kapsam | Sağlık skoru, abonelik/kontör, duyuru/bakım, kota, dışa aktarma/kapatma + araştırmadan çıkan ek yetenekler |

## 2. Araştırma bulguları (50+ kaynak: AWS, Microsoft, Atlassian, Stripe/Stigg, Frontegg, SAP, Odoo, NetSuite, Salesforce, KVKK Kurul, 5651, MDN vb.)
1. **Entitlement ≠ feature flag.** Entitlement kalıcı ve ürün sahipli (paket/modül/limit), flag geçici ve mühendislik sahipli. Karar sırası: flag → entitlement → kullanıcı RBAC (`flagReleased && planAllowsAccess && permission`). Tek doğruluk kaynağı ve her değişiklik denetim izinde olmalı. Yumuşak limit önbellekten, sert limit anlık okunur.
2. **Şablon (golden config) sürüklenme riski taşır**; şablon sürümlenir, şirkete uygulanan sürüm saklanır, "şablondan sapma" raporlanır.
3. **Yaşam döngüsü:** TRIAL → ACTIVE → PAST_DUE → GRACE (7–14 g) → PAUSED → CANCELLED → OFFBOARDING (30–90 g dışa aktarma penceresi) → DELETED. Silme: DB, replika, arama, önbellek, dosya deposu, log, yedek; **silme sertifikası** üretilir.
4. **Ortak şemada (pooled) tenant yedek/geri yükleme zordur** (AWS matrisi); tenant bazlı ayıklama+yeniden oynatma aracı gerekir. Gürültülü komşu: tenant başına hız/kota, statement timeout, 429 + Retry-After.
5. **Impersonation (destek oturumu):** çift kimlik (`sub`/`act`), 10–60 dk, gerekçe/bilet zorunlu, banner, ağırlıklı salt-okunur, engelli işlemler (parola/MFA sıfırlama, dışa aktarma, silme), şirket bazlı "destek erişimine izin verme" bayrağı, değiştirilemez denetim 24–36 ay.
6. **Yönetici konsol güvenliği:** MFA zorunlu, IP izin listesi, ayrı hesaplar, 2 break-glass hesap, JIT yetki, dönemsel erişim gözden geçirme (ISO 27001 A.8.2).
7. **Denetim günlüğü:** aktör/grup/konum/zaman/hedef/eylem/açıklama; değiştirilemez, tenant-izole, dışa aktarılabilir, müşteri yöneticisi de kendi şirketinin günlüğünü görür; sıcak saklama ≥6 ay.
8. **Kullanım analitiği:** giriş sıklığı, modül benimseme genişliği, aktif koltuk oranı; 0–100 kural tabanlı skor. Microsoft 365 gibi kullanıcı adı varsayılan gizli. Ekran süresi: Page Visibility + etkinlik tabanlı boşta tespiti (Idle Detection API izin ister, desteği sınırlı).
9. **KVKK:** izlemeden önce aydınlatma, ölçülülük/meşru menfaat (Kurul 2023/86), veri işleyen sözleşmesi m.12 (talimat, gizlilik, alt işleyen, denetim, ihlal bildirimi ≤24 sa, silme/iade); log ≥1 yıl; 5651 log 6 ay–2 yıl, zaman damgası.
10. **Bakım duyurusu:** etki analizi, önceden bildirim (etkiye göre), 1 saat kala hatırlatma, kanal çeşitliliği (uygulama içi + e-posta), bitiş mesajı.
11. **Türkiye:** e-fatura kontörü ön ödemeli; düşük bakiye uyarısı; bitince gönderim durur. Logo/Netsis lisansları kullanıcı+modül+süre bazlı.
12. **Veri yerleşimi:** bölge kararı tenancy kararından bağımsız; şirket kaydında `region` alanı ileriye dönük tutulur.

## 3. Mevcut durum → boşluk
Var: `web/src/platform/*` (Dashboard, CompanyManage, Users, RoleTemplates, Audit), destek oturumu, platform kullanıcı/rol ekranları, süperadmin.
Eksik: paket/modül/ekran entitlement, kurulum sihirbazı, şablonlar, faaliyet/ekran ziyareti günlüğü, sağlık skoru, abonelik/kontör, duyuru-bakım, kota, dışa aktarma/silme, şirket içinden platforma taşınacak sayfalar.

## 4. Faz planı
**Faz P1 — Entitlement çekirdeği (temel)**
- Tablolar: `plans`, `plan_modules`, `company_subscriptions`, `company_entitlement_overrides` (modül/ekran/akış, `enabled`, `reason`, `changed_by`), `entitlement_change_log`.
- `EntitlementService`: paket + istisna → etkin ekran/modül kümesi (önbellekli); `RbacGuardInterceptor`'a "şirket bu uç noktaya sahip mi" kontrolü; `PermissionCatalog` modül/ekran eşlemesi; `/api/me` yanıtına etkin kümeler; web menü/route filtreleme.
- Testler: kapalı modülde 403, istisna açma/kapama, `RbacCatalogCoverageTest`.

**Faz P2 — Kurulum sihirbazı + şablonlar**
- Sihirbaz: firma bilgisi → paket → modül/ekran ince ayar → sektör şablonu (perakende/üretim/hizmet) → yönetici kullanıcı → hesap planı/parametre tohumu → özet.
- `company_templates` (sürümlü), "şablondan sapma" göstergesi, şirket kopyalama.

**Faz P3 — Faaliyet ve ekran izleme**
- `activity_events` (şirket, kullanıcı, olay tipi ekle/değiştir/sil/giriş, varlık, özet, zaman) — mevcut denetim izinden beslenir; `screen_visits` (rota, başlangıç, süre, boşta düşülmüş).
- İstemci: rota değişimi + görünürlük/etkinlik ile süre ölçümü, toplu gönderim.
- Platform ekranı: şirket → son giriş, kim ne yaptı, hangi ekranlar, süre; kullanıcı adı maskeli, "göster" gerekçeli ve denetimli.
- KVKK: aydınlatma metni şirket ayarı, saklama süresi (varsayılan 12 ay) ve temizleme işi.

**Faz P4 — Sağlık skoru + abonelik/kontör**
- Günlük skor işi (giriş sıklığı, modül benimseme, aktif kullanıcı oranı, hata oranı); segment/etiket/not.
- Abonelik durum makinesi (PAST_DUE/GRACE/PAUSED/CANCELLED), kontör bakiyesi ve düşük bakiye uyarısı, erişim kısıtlama.

**Faz P5 — Duyuru/bakım + kota**
- Şirket/segment hedefli duyuru, bakım penceresi, uygulama içi banner.
- Şirket başına kullanıcı/depolama/API limitleri, 429 hız sınırı, statement timeout.

**Faz P6 — Dışa aktarma/kapatma + sertleştirme**
- Şirket verisini dışa aktarma (tenant ayıklama), OFFBOARDING penceresi, silme + sertifika.
- Destek oturumu: gerekçe/bilet zorunlu, banner, engelli işlemler, şirket bazlı opt-out; platform yöneticisi IP izin listesi, break-glass, dönemsel erişim raporu.

## 5. Araştırmadan eklenen ek yetenekler (önerilen)
- Şirket sağlık ve **entegrasyon durumu** panosu (GİB/e-Defter/banka hataları).
- **Sürüm/özellik yayın halkaları** (flag'le kademeli açma, şirket bazlı).
- **Veri içe aktarma/geçiş** takibi (Logo/Netsis/Excel).
- **Destek notları, etiket, segment**, müşteri sorumlusu.
- **Şirket bazlı yedek/geri yükleme talebi** iş akışı.
- **Kullanım/lisans raporu** (aktif koltuk, faturalanabilir kalem).
- Platform **değişiklik onayı (dört göz)** hassas işlemler için (silme, paket düşürme).

## 6. Şirket uygulamasından platforma taşınacak adaylar
Şirketler arası etkisi olan/ürün sahibine ait ayarlar: parola politikası varsayılanları, lisans/paket bilgisi, e-fatura entegratör kimlik varsayılanları, rol şablonları, sistem duyuruları, kontör yönetimi. Kesin liste P1 sonunda ekran envanteriyle çıkarılır (öneri: her ekrana `scope: PLATFORM|COMPANY` etiketi).

## 7. Riskler
Şablon sürüklenmesi; ekran izleme KVKK riski (ölçülülük, aydınlatma); ortak şemada tenant yedeği; entitlement önbellek tutarsızlığı (sert limit anlık).

## 8. Sıradaki adım
Onayınızla **Faz P1** (entitlement çekirdeği) başlar; `PROGRESS.md`'ye Faz P1–P6 maddeleri eklenir.

## 9. Güncelleme (2026-09-27) — Ayar sahipliği kararı
- Kontrol Paneli, İş Akışı, Numaratör gibi yapılandırma ekranları **şirketin kontrolünde olmaz**: kurulumda platform tarafından bir kez ayarlanır; müşteri değişiklik isterse platform ekibine başvurur ve platform değiştirir.
- Şirket uygulamasında bu ekranlar kaldırılır (veya en fazla salt okunur görünür); düzenleme yalnızca platform panelinde, seçilen şirket bağlamında yapılır. Backend'de ilgili uçlar platform yetkisine alınır (`PermissionCatalog` scope: PLATFORM).
- **Sektörel Profil Sihirbazı (`SYSTEM.PRESET_WIZARD`) tamamen silinir** (ekran, API, servis); kurulumun şablon işi P2 sihirbazında yapılır.
- Taşınacak ekran listesi kullanıcı onayına bağlı (bkz. sohbet).

## 10. Kesinleşen ekran dağılımı (kullanıcı kararı, 2026-09-27)
**Sistem modülü şirket uygulamasından komple kaldırılır** (menü + API). Şirket görünürlüğü: hiç.
| Ekran | Yeni yer |
|---|---|
| Kontrol Paneli + alan tanımları (Excel, veri denetimi dahil) | Platform paneli (şirket bağlamında) |
| İş Akışı + onay kuralları | Platform paneli |
| Numaratör + Belge Şablonları | Platform paneli |
| Entegrasyonlar + E-Mail (SMTP) + SMS | Platform paneli (kimlik bilgileri şifreli kalır) |
| Sektörel Profil Sihirbazı | **Silinir** (kurulum şablonu P2 sihirbazında) |
| Ödeme Koşulları | Finans > Tanımlamalar altına taşınır (şirkette düzenlenir) |
| Şirket Profili | Sidebar en altında modüllerden bağımsız tek sayfa; **belge görünümünde salt okunur** (form alanı/Düzenle yok); değişiklik yalnızca platformdan |

Uygulama notları: `PermissionCatalog`'da `SYSTEM.*` sayfaları platform scope'una alınır (RbacCatalogCoverageTest güncellenir); şirket menüsü/route'ları kaldırılır; `PresetWizardService` + controller + web sayfası + testleri silinir; platformda seçili şirket için bu ayar ekranları açılır (mevcut `/api/...` uçları company_id bağlamıyla platform yetkisi üzerinden). Bu iş P1'den önce **Faz P0 (ekran taşıma)** olarak yapılır.

## 11. Uygulama durumu (2026-09-27)
Tüm fazlar (P0–P6) uygulandı ve commit edildi. Özet:
- **P0:** Sistem modülü şirketlerden kalktı; ayar ekranları yalnızca destek oturumunda düzenlenir (`RbacGuardInterceptor` PLATFORM_ONLY); Sektörel Profil Sihirbazı silindi; Ödeme Koşulları Finans'a taşındı; Şirket Profili sidebar altında salt okunur belge sayfası.
- **P1:** `plans`/`company_screen_entitlements`/`entitlement_change_log` (V280); platformda "Paket & Erişim" sekmesi.
- **P2:** 4 adımlı kurulum sihirbazı; `company_templates` (V281, sürümlü); "Şablondan Sapma" görünümü.
- **P3:** `screen_visits` (V282); `useScreenTracking`; platformda "Faaliyet" sekmesi (ad maskeli, gerekçeli açma, KVKK notu).
- **P4:** kural tabanlı sağlık skoru; abonelik durum makinesi (V283); segment/not; "Sağlık & Abonelik" sekmesi.
- **P5:** `platform_announcements` (V284) + banner + platform "Duyurular" sayfası; şirket başına istek kotası (`TenantRateLimitInterceptor`).
- **P6:** `CompanyExportService`/`CompanyPurgeService` (V285), silme sertifikası; destek oturumu kısıtları; erişim gözden geçirme raporu.

**Bilinen açık işler:** IP izin listesi, break-glass hesaplar, JIT erişim; e-fatura kontör mevcut ekranla entegre ama ayrı bir "düşük bakiye uyarısı" akışı eklenmedi; PDF/kağıt KVKK aydınlatma metni sadece kısa not olarak eklendi, ayrı bir hukuki metin sayfası yazılmadı.
