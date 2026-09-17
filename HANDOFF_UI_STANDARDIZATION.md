# DEVİR NOTU — UI Standardizasyon Turu (kullanıcı screenshot taraması, 2026-09-17)

**DURUM: KAPANDI (PROGRESS madde 236).** Tüm 9 madde uygulandı, `tsc`/`build`/`mvn -o clean test`
temiz, canlı tarayıcıda tek tek doğrulandı. Bonus: madde 6 canlı testinde gerçek, önceden var
olan bir backend hatası bulunup düzeltildi (`ParameterValueRepository.findCompanyScopedByPrefix`
JPQL `LIKE` ifadesi Hibernate 6'nın otomatik `ESCAPE ''` davranışı yüzünden hiçbir zaman
eşleşmiyordu - `ESCAPE '\'` eklendi). Bu dosya artık yalnızca referans/arşiv amaçlı tutuluyor.

---

Bu dosya, kullanıcının 12 ekran görüntüsü üzerinden verdiği toplu geri bildirimi ve netleştirme
sorularına verdiği kesin cevapları içerir. Amaç: yeni bir agent bu dosyayı okuyup HİÇBİR ek
araştırma/soru olmadan doğrudan uygulamaya başlayabilsin.

**Genel tasarım standardı (hepsinde referans):** Sales/Purchase Invoice liste ekranları
("fatura ekranı") — `DataTable` bileşeni (`web/src/components/DataTable.tsx`) + arama kutusu +
"Diğer Filtreler" satırı + İşlemler kolonunda SADECE ikon tetikli aksiyonlar (satıra/hücreye
tıklamak HİÇBİR ŞEY yapmaz) + oluşturma/düzenleme Modal içinde (`web/src/components/Modal.tsx`)
— İSTİSNA: Personel Listesi (madde 6) tam sayfa form kullanır, modal DEĞİL (bkz. o bölümdeki not).
Referans desen: `web/src/pages/accounting/AccountMappingRuleListPage.tsx` (madde 234/235'te
kanıtlanmış, en güncel örnek).

---

## 1. Sidebar ikon eksikleri (frontend-only)

**Dosya:** `web/src/layout/AppLayout.tsx`, `ROUTE_ICONS` sözlüğü (~117. satır, `Record<string,
LucideIcon>`). Route bu sözlükte yoksa `FolderCog` fallback'e düşüyor (~682. satır: `const Icon =
ROUTE_ICONS[item.route] ?? FolderCog`). Sibling Hesap Bağlantısı örnekleri ~239-242. satırlarda
(`Link2`, `Receipt`, `Landmark`).

Eklenecek 3 route:
- `/accounting/setup/product-account-mappings` (Stok Hesap Bağlantısı) — örn. `Package` veya `Boxes` ikonu.
- `/inventory/consignment-settlement-purchase` (Konsinye Al) — örn. `PackageOpen` veya `Handshake`.
- `/inventory/consignment-settlement` (Konsinye Sat) — örn. `PackageCheck` veya `Handshake`.

İkon seçimi kullanıcı tarafından netleştirilmedi (düşük riskli, uygulayan agent lucide-react'ten
anlamlı bir ikon seçebilir — grup içindeki diğer ikonlarla çakışmasın yeter).

---

## 2. Plasiyer / Satış Temsilcisi lookup (frontend-only, backend alanları ZATEN var)

**Backend doğrulandı — değişiklik GEREKMİYOR:** `src/main/java/com/serp/domain/sales/
SalesRepresentative.java` zaten `code`, `region`, `firstName`/`lastName` alanlarına sahip.
`web/src/api/types.ts:2631` TS arayüzü bunları (+ `fullName`) zaten yansıtıyor.

**Kullanıcı onayı:** ID kolonu = ham DB id (`r.id`) yeterli, ayrı bir "Plasiyer Kodu" alanı
İSTENMEDİ.

**3 kolon:** ID (`id`) · Ad Soyad (`fullName`) · Bölge (`region`).

**Değiştirilecek 2 dosya (plain `<select>` → `LookupField`):**
- `web/src/pages/orders/OrderFormPage.tsx:494` — `<select value={salesRepId}
  onChange={(e) => setSalesRepId(e.target.value)} disabled={readOnly || hasImported}>` +
  `{salesReps.map((r) => ...)}` (~496. satır). State: `salesReps: SalesRepresentative[]`
  (satır 118), `salesRepId: string` (satır 119).
- `web/src/pages/offers/OfferFormPage.tsx:360` — aynı desen. State: `salesReps`/`salesRepId`
  (satır 95-96).

**Yapılacak:** `web/src/components/lookupColumns.tsx`'e yeni `salesRepresentativeLookupColumns:
LookupColumn<SalesRepresentative>[]` + `salesRepDisplayLabel`/`salesRepSearchText` ekle (madde
234'teki `productLookupColumns` deseniyle AYNI), sonra bu 2 dosyada `<select>`'i `LookupField`
ile değiştir (`getId={(r) => r.id!}`, `onChange={(id) => setSalesRepId(String(id))}`).

Not: `OfferListPage.tsx:145` ve `OrderListPage.tsx:98`'deki `salesRep` alanları sadece
salt-okunur DataTable KOLONU (liste görünümünde plasiyer adını gösteriyor) — bunlar bir seçici
DEĞİL, dokunulmayacak.

---

## 3. Şoför lookup (frontend-only, backend alanları ZATEN var)

**Backend doğrulandı — değişiklik GEREKMİYOR:** `src/main/java/com/serp/domain/logistics/
Driver.java` zaten `driverFullName`, `defaultPlate` (plaka), `carrierTitle` (firma),
`carrierTaxOrNationalId` (TCKN/VKN) alanlarına sahip. `web/src/api/types.ts:2058` TS arayüzü
tüm bunları (zorunlu/required alanlar olarak) yansıtıyor.

**4 kolon:** Ad Soyad (`driverFullName`) · Araç Plakası (`defaultPlate`) · Firması
(`carrierTitle`) · TCKN/VKN (`carrierTaxOrNationalId`).

**Değiştirilecek TEK dosya:** `web/src/pages/delivery-notes/DeliveryNoteFormPage.tsx:753` —
```tsx
<select value={driverId} onChange={(e) => onDriverSelect(e.target.value)} disabled={isReadOnly}>
  ...
  {drivers.map((d) => (
    ... {d.driverFullName} ({d.defaultPlate}) ...
  ))}
</select>
```
State: `drivers: Driver[]` (satır 125), `driverId: string` (satır 122). ÖNEMLİ: `onDriverSelect`
fonksiyonu (satır 277-296) zaten var ve id verildiğinde `vehiclePlate`/`carrierTitle`/
`carrierTaxNumber` alanlarını OTOMATİK dolduruyor (satır 282-292) — LookupField'ın `onChange`'i
sadece `onDriverSelect(String(id))` çağırmalı, mevcut oto-doldurma mantığına DOKUNULMAYACAK.

`web/src/pages/wms/WmsOutboundListPage.tsx:67`'de `driverId` geçiyor ama bu bir seçici değil,
sadece bir değeri iletiyor (muhtemelen başka bir modaldan geliyor) — kapsam dışı, dokunulmayacak.

---

## 4. Satınalma Talepleri "+ Yeni Talep" butonu (frontend-only, tek satır)

**Dosya:** `web/src/pages/purchases/PurchaseRequisitionListPage.tsx:109`

**Bulunan kök neden:** `className="btn-primary"` yazılmış — standart pattern HER YERDE
`className="btn btn-primary"` (temel `btn` sınıfı EKSİK, bu yüzden padding/boyut/tipografi farklı
görünüyor). Tek satırlık düzeltme:
```tsx
// ÖNCESİ (satır 109):
<button type="button" className="btn-primary" onClick={() => navigate('/purchases/requisitions/new')}>
// SONRASI:
<button type="button" className="btn btn-primary" onClick={() => navigate('/purchases/requisitions/new')}>
```
Bonus (aynı dosyada, aynı bug): satır 189'daki "Reddet" onay butonu da `className="btn-primary"`
(eksik `btn` sınıfı) — aynı düzeltme oraya da uygulanmalı (kullanıcı bunu işaretlemedi ama aynı
kök hata, tutarlılık için düzeltilmeli).

---

## 5. İzin Hak Ediş Kuralları → Modal + DataTable

**Dosya:** `web/src/pages/hr/setup/LeaveTypeRulesPage.tsx` (TAM içerik okundu, aşağıda tarif
ediliyor — dosyayı tekrar okumaya GEREK YOK, direkt bu bilgiyle refactor edilebilir).

**Backend (DEĞİŞİKLİK GEREKMİYOR — zaten upsert-destekli):**
`src/main/java/com/serp/web/HrPayrollSetupController.java:119` `POST /api/hr/setup/
leave-type-rules` — `body.getId() != null` ise ID'ye göre var olan kaydı bulup GÜNCELLİYOR,
`null` ise `leaveType`'a göre upsert yapıyor (satır 126-131). Yani mevcut "satıra tıkla → formu
doldur → Kaydet" akışı zaten backend'de DOĞRU çalışıyor — sadece FRONTEND'İ modal'a taşımak
yeterli, backend'e dokunulmayacak.

**Mevcut yapı (satır satır):**
- Satır 33: `showForm` state, satır 65: `<Plus/> Yeni Kural` butonu → `setShowForm((v) => !v)`
  (TOGGLE, modal DEĞİL).
- Satır 67-92: `{showForm && <div className="card">...</div>}` — SAYFA İÇİNDE her zaman aynı
  yerde açılıp kapanan inline form (`form-grid-3` içinde 8 alan).
- Satır 93-114: plain `<table className="items-table">` (DataTable bileşeni DEĞİL), satır 100:
  `<tr onClick={() => { setForm(r); setShowForm(true) }}>` — SATIRA TIKLAMAK formu dolduruyor
  (istenmeyen davranış, kaldırılacak).
  Son kolon (satır 108) sadece `Trash2` ikonu (silme) — DÜZENLE ikonu YOK.

**Yapılacak:**
1. `showForm` state kaldır, yerine `AccountMappingRuleListPage.tsx` desenindeki `[editing,
   setEditing]` + `[modalOpen, setModalOpen]` ikilisi.
2. "+ Yeni Kural" butonu → `openNew()` → `setEditing(undefined); setModalOpen(true)`.
3. Form içeriği (satır 70-88'deki 8 alan) AYNEN korunur, sadece bir `<Modal title="..." onClose=
   {...}>` içine taşınır (kaydet sonrası `onSaved` ile `setModalOpen(false); load()`).
4. Plain `<table>` → `DataTable` bileşeni (`getRowId={(r) => r.id!}`, `onEdit={openEdit}` —
   `onEdit` DataTable'ın kendi standart "düzenle" ikonunu otomatik render eder, madde 235'teki
   `ProductAccountMappingsPage.tsx`'deki `<DataTable ... onEdit={openEdit} onDelete={onDelete}
   .../>` çağrısı BİREBİR örnek alınabilir).
5. Satır 100'deki `onClick={() => {...}}` (satıra tıklayınca form dolduran davranış) TAMAMEN
   kaldırılır — sadece DataTable'ın kendi İşlemler kolonundaki kalem/çöp ikonları aksiyon
   tetikler.
6. Arama kutusu + filtre satırı DataTable'ın kendi `searchPlaceholder`/`storageKey` prop'larıyla
   otomatik gelir, elle eklemeye gerek yok.

---

## 6. Yıl-Bazlı Bordro Parametreleri → Modal + DataTable (SADECE EKLEME, DÜZENLEME YOK)

**Dosya:** `web/src/pages/hr/setup/PayrollParametersPage.tsx` (TAM içerik okundu).
**Backend controller AYNI dosya:** `HrPayrollSetupController.java` (madde 5 ile PAYLAŞILIYOR),
`payroll-parameters` uç noktaları satır 48-111.

**ÖNEMLİ TEKNİK NOT:** Backend `saveParam` (satır 55-101) TEKNİK OLARAK `body.id()!=null` ile
mevcut bir versiyonu güncellemeyi DESTEKLİYOR (satır 78-83) — yani geçmiş versiyonları
düzenlemek backend açısından mümkün. AMA kullanıcı AÇIKÇA "geçmiş versiyonlar salt-okunur
kalsın" dedi (ÜRÜN KARARI, backend kısıtı DEĞİL). Bu yüzden:

**Yapılacak:**
1. Mevcut `showForm`/`edit(r)` (satır 34, 60, 98) mantığını kaldır — satıra tıklayınca formu
   dolduran davranış (satır 98: `<tr onClick={() => edit(r)}>`) TAMAMEN kaldırılır.
2. "+ Yeni Versiyon" butonu (satır 68) → Modal açar, AMA modal İÇİNDEKİ form SADECE "yeni
   versiyon ekle" modunda çalışır — `editing`/prefill state YOK, her zaman boş form (`empty`)
   ile açılır. Yani `AccountMappingRuleListPage`'deki gibi bir `openEdit()` fonksiyonu OLMAYACAK.
3. Plain `<table>` (satır 93-108) → `DataTable` bileşeni, AMA `onEdit` prop'u VERİLMEZ (DataTable
   muhtemelen `onEdit` verilmezse kalem ikonunu hiç render etmez — `DataTable.tsx`'i kontrol et).
   Sadece `onDelete` prop'u verilir (mevcut `remove(id)` fonksiyonu, satır 54-58, DEĞİŞMEDEN
   kullanılabilir).
4. Form alanları (satır 73-86: Parametre Anahtarı, Geçerlilik Başlangıcı, Değer, Not) AYNEN
   Modal içine taşınır.

---

## 7. Personel Listesi (KISMİ frontend, KISMİ backend — modal YOK, tam sayfa form KORUNUR)

**Dosya:** `web/src/pages/hr/PersonnelListPage.tsx` (TAM içerik okundu, 212 satır).

**‼️ MİMARİ UYARI — modal'a ÇEVİRME:** Dosyanın kendi yorum bloğu (satır 26-37) şunu açıkça
belirtiyor: *"PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
bölüm 1 - Personel Ekle/Düzenle Modal (Pop-up) mimarisi TAMAMEN kaldırıldı; artık müstakil tam
sayfa rotalar kullanılır.* Yani bu sayfa BİLİNÇLİ olarak modal'dan tam-sayfaya geçirilmiş
(`/hr/operations/employees/create` ve `/hr/operations/employees/:id/edit` → `EmployeeFormPage.tsx`).
**BU MİMARİYE DOKUNULMAYACAK** — diğer maddelerdeki "modal'a çevir" talimatı BU SAYFAYA
UYGULANMAZ. Zaten "İşlemler" kolonunda bir `Pencil` ikonu var (satır 168) ve doğru şekilde
`/hr/operations/employees/{id}/edit`'e gidiyor — bu davranış KORUNACAK.

**Kullanıcı onayı (kesinleşti):**
a. Ad Soyad hücresindeki `<a href="#" onClick={...navigate...}>{e.fullName}</a>` linki
   (satır 146-156) KALDIRILACAK — düz metin olacak (`<td>{e.fullName}</td>`). Satır 168'deki
   Pencil ikonu zaten aynı `/hr/operations/employees/{id}/edit` rotasına gittiği için TEK
   düzenleme yolu o kalacak.
b. **"Personel No" gerçekten YENİ, üçüncü bir alan** — mevcut `employeeNo` (satır 40,
   `Employee.java`, şu an listede "Sicil No" diye gösteriliyor) ve `sgkRegistrationNo` (satır
   105, `Employee.java`, SGK sicil no, şu an HİÇ listede gösterilmiyor) alanlarından TAMAMEN
   BAĞIMSIZ. Backend değişikliği GEREKİYOR:
   - Yeni Flyway migration: **`V204__<açıklayıcı_isim>.sql`** (V203 en son kullanılan, V204
     boşta — `ALTER TABLE employees ADD COLUMN personnel_no VARCHAR(...)` gibi, alan adı
     önerisi: `personnelNo` / DB kolonu `personnel_no`).
   - `src/main/java/com/serp/domain/hr/Employee.java` — yeni `private String personnelNo;` alanı.
   - `src/main/java/com/serp/web/dto/hr/EmployeeDto.java` — yeni alan eklenir.
   - `src/main/java/com/serp/service/EmployeeService.java` — create/update mapping'e eklenir.
   - `src/main/java/com/serp/web/EmployeeController.java` — DTO zaten geçiyorsa ekstra değişiklik
     gerekmeyebilir, kontrol et.
   - `web/src/api/types.ts:2105` civarı `Employee` arayüzüne `personnelNo?: string` eklenir.
   - `web/src/pages/hr/EmployeeFormPage.tsx` — yeni bir input alanı eklenir (dosya henüz
     okunmadı, uygulayan agent kendi bulup mevcut alan ekleme desenini takip etsin).
   - Listede: **salt-okunur bir kolon olarak gösterilir** (kullanıcının netleştirmesi: "o da salt
     okunur olarak bakılabilecek" — yani listede normal bir görüntüleme kolonu, inline-düzenleme
     widget'ı YOK; formda normal şekilde düzenlenebilir).
c. Kolon sırası: Sicil No (`employeeNo`) ile Ad Soyad (`fullName`) YER DEĞİŞTİRECEK + Personel No
   eklenecek. Kesinleşmemiş ama en mantıklı sıralama: **Personel No, Ad Soyad, Sicil No,
   Departman, Unvan, Çalışma Türü, İşe Giriş Tarihi, Durum, Net Maaş, İşlemler** — uygulayan
   agent bunu ekran görüntüsüyle kullanıcıya TEYİT ETTİRSİN (tek belirsiz kalan küçük detay).
d. Tablo yapısı: plain `<table className="items-table">` (satır 121-184) → `DataTable`
   bileşenine çevrilir (arama kutusu satır 112-118'deki manuel `<input>`'un yerine DataTable'ın
   kendi arama/filtre satırı geçer). `İşlemler` kolonundaki mevcut 2-3 ikon (Pencil/UserMinus/
   UserCheck, satır 167-180) DataTable'ın `render` prop'u içinde AYNEN korunur (DataTable'ın
   generic `onEdit`/`onDelete` kısayolları bu özel 3-ikonlu durumu karşılamıyorsa, madde
   234/235'teki DataTable kullanım örneklerine bakarak custom bir `render` fonksiyonu yazılır).

---

## 8. İzin Talepleri Listesi (sadece tablo stili)

**Dosya:** `web/src/pages/hr/LeaveRequestsPage.tsx` — satır 102-103: plain
`<table className="items-table">`. Sadece bu tabloyu `DataTable` bileşenine çevir (arama+filtre
satırı ekle). Satır-tıklama/modal davranışı hakkında kullanıcı ayrı bir şey söylemedi — sadece
"fatura ekranından örnek alabilirsin" (tablo yapısı). Dosyanın geri kalanı (varsa onay/red
aksiyonları) okunmadı, uygulayan agent önce dosyayı tam okusun.

---

## 9. İcra / Nafaka Dosyaları → Modal

**Dosya:** `web/src/pages/hr/GarnishmentsPage.tsx` — satır 79: `<div className="card">` (inline
"Yeni Dosya" formu, her zaman sayfada görünür) + satır 121: plain `<table className=
"items-table">`. Dosyanın TAMAMI henüz okunmadı (sadece yapı grep'lendi) — uygulayan agent önce
tam okusun, sonra:
1. Inline `<div className="card">` formunu bir "Ekle" butonu + Modal'a çevir (invoice ekranı
   deseni).
2. Plain tabloyu DataTable'a çevir.
Kullanıcı bu sayfa için düzenleme/salt-okunur ayrımı belirtmedi — mevcut "Düzenle" linki (ekran
görüntüsünde görülüyor, tablo sağında) varsa korunsun, sadece konteyner Modal'a taşınsın.

---

## Uygulama sırası önerisi

Bağımsız, birbirini etkilemeyen parçalar — istenen sırada yapılabilir. Düşük riskliden yükseğe:
1. Madde 1 (ikonlar) — 3 satırlık değişiklik.
2. Madde 4 (buton class) — 1 satırlık değişiklik.
3. Madde 2, 3 (Plasiyer/Şoför lookup) — saf frontend, backend alanları hazır.
4. Madde 5, 6, 8, 9 (tablo/modal standardizasyonu) — saf frontend, örnek desen hazır
   (`AccountMappingRuleListPage.tsx`/`ProductAccountMappingsPage.tsx`).
5. Madde 7 (Personel Listesi) — EN SON, çünkü tek gerçek backend değişikliği (yeni migration
   V204 + entity/DTO/service + form alanı) burada.

## Doğrulama

Her madde sonrası: `npx tsc --noEmit` + `npm run build` (frontend); madde 7 sonrası ayrıca
`mvn -o clean test` (backend, yeni migration + entity alanı hiçbir mevcut testi kırmamalı).
Tüm değişiklikler tamamlandığında canlı tarayıcıda (admin/admin123, http://localhost:5173)
her ekran tek tek gezilip kullanıcıya gösterilmeli.

PROGRESS.md'ye bu iş için tek bir yeni madde (bir sonraki boş numara) eklenip `[x]` ile
kapatılmalı, iş bitince bu dosya (HANDOFF_UI_STANDARDIZATION.md) silinebilir (madde 234'teki
HANDOFF_LOOKUP_GRID_AUDIT.md ile aynı gelenek — iş bitince "DURUM: KAPANDI" damgası vurulup
tutulabilir ya da silinebilir, kullanıcı tercih etsin).
