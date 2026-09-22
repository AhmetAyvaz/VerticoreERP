package com.serp.web;

import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.MasterDataItemRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.MasterDataItemDto;
import com.serp.web.dto.MasterDataItemMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS.md madde 38 - "Sistem Tanimlamalari" Kurulum ekranlarinin
 * tam CRUD uc noktasi (Musteri/Tedarikci Grubu, Vergi Dairesi, Para Birimi,
 * KDV Orani, Fatura Senaryosu, Fatura Tipi, Odeme Tipi). FieldDefinitionController
 * ile AYNI desen: Kurulum tam listeyi (aktif+pasif) gorur, gercek formlar
 * MasterDataConfigController'daki (/api/config/master-data) salt-okunur,
 * yalnizca-aktif uc noktasini kullanir.
 *
 * Kritik Veri Guvenligi Kurali: kasitli olarak hicbir DELETE eslemesi (mapping)
 * YOKTUR - kayitlar yalnizca update() ile isActive alani degistirilerek
 * Aktif/Pasif yapilabilir. Bu, gecmis fatura/cari kayitlarinin iliskisel
 * bütünlüğünü (bu tabloya FK ile degil gevsek/kod bazli baglandigi icin
 * zaten risk altinda olmayan) korumanin yaninda, kullanicinin yanlislikla
 * hala kullanilan bir parametreyi silmesini de yapisal olarak engeller.
 */
@RestController
@RequestMapping("/api/master-data")
public class MasterDataController {

    private final MasterDataItemRepository repository;

    public MasterDataController(MasterDataItemRepository repository) {
        this.repository = repository;
    }

    /** Para Birimi Ekle formundaki ISO 4217 seçim listesi (bkz. IsoCurrencyCodes) - kullanıcı
     * artık ISO kodunu ezbere bilmek zorunda değil, listeden seçer; ad/sembol otomatik dolar. */
    @GetMapping("/currency-codes")
    public List<com.serp.domain.parameter.IsoCurrencyCodes.Entry> currencyCodes() {
        return com.serp.domain.parameter.IsoCurrencyCodes.ALL;
    }

    @GetMapping
    public List<MasterDataItemDto> list(@RequestParam String category) {
        Long companyId = CurrentUser.get().companyId();
        // bkz. test.md OBS-A - tarihsel mükerrer kayıtlara karşı savunma: aynı (büyük harf) kod
        // birden fazla kez varsa listede TEK kez görünür (aktif kopya, yoksa ilk). V133 verinin
        // kendisini de temizler ama bu, ileride oluşabilecek çift-import'lara karşı da korur.
        java.util.Set<String> seenCodes = new java.util.HashSet<>();
        return repository.findByCompanyIdAndCategoryOrderByDisplayOrderAscNameAsc(companyId, category).stream()
                .sorted(java.util.Comparator.comparing(
                        (com.serp.domain.parameter.MasterDataItem m) -> Boolean.TRUE.equals(m.getIsActive()) ? 0 : 1))
                .filter(m -> m.getCode() == null || m.getCode().isBlank()
                        || seenCodes.add(m.getCode().trim().toUpperCase()))
                .sorted(java.util.Comparator
                        .comparing((com.serp.domain.parameter.MasterDataItem m) -> m.getDisplayOrder() == null ? 0 : m.getDisplayOrder())
                        .thenComparing(com.serp.domain.parameter.MasterDataItem::getName))
                .map(MasterDataItemMapper::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<MasterDataItemDto> create(@RequestBody MasterDataItemDto req) {
        Long companyId = CurrentUser.get().companyId();
        if (req.getCategory() == null || req.getCategory().isBlank()) {
            throw new IllegalArgumentException("Kategori zorunludur");
        }
        if (req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("Ad zorunludur");
        }
        validateCategoryRules(req.getCategory(), req.getCode());

        MasterDataItem item = new MasterDataItem();
        item.setCompanyId(companyId);
        item.setCategory(req.getCategory());
        item.setCode(req.getCode());
        item.setName(req.getName().trim());
        item.setExtraText(req.getExtraText());
        item.setIsActive(req.getIsActive() == null || req.getIsActive());
        item.setDisplayOrder(req.getDisplayOrder() == null ? 0 : req.getDisplayOrder());
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());

        return ResponseEntity.status(HttpStatus.CREATED).body(MasterDataItemMapper.toDto(repository.save(item)));
    }

    /**
     * bkz. PROGRESS madde 130 (test.md BUG-L-002) - Excel / Şirket Kurulum import'unun
     * ÇAĞIRDIĞI idempotent yükleme: aynı kod (kod yoksa aynı ad) zaten varsa YENİ satır
     * yaratmaz, mevcut kaydı günceller. Eskiden import her çalıştırıldığında katalog
     * duplike/çöp kayıtlarla şişiyordu ({@code KDV-01..50} vb.). Mapping DEĞİLDİR;
     * {@code MasterDataDescriptor.importRow}'dan doğrudan çağrılır (aynı authenticated thread).
     */
    public MasterDataItemDto upsertFromImport(MasterDataItemDto req) {
        Long companyId = CurrentUser.get().companyId();
        if (req.getCategory() == null || req.getCategory().isBlank()) {
            throw new IllegalArgumentException("Kategori zorunludur");
        }
        if (req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("Ad zorunludur");
        }
        validateCategoryRules(req.getCategory(), req.getCode());

        java.util.Optional<MasterDataItem> existing = (req.getCode() != null && !req.getCode().isBlank())
                ? repository.findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(companyId, req.getCategory(), req.getCode().trim())
                : repository.findFirstByCompanyIdAndCategoryAndNameIgnoreCase(companyId, req.getCategory(), req.getName().trim());

        MasterDataItem item = existing.orElseGet(MasterDataItem::new);
        if (existing.isEmpty()) {
            item.setCompanyId(companyId);
            item.setCategory(req.getCategory());
            item.setCreatedAt(LocalDateTime.now());
        }
        item.setCode(req.getCode());
        item.setName(req.getName().trim());
        item.setExtraText(req.getExtraText());
        item.setIsActive(req.getIsActive() == null || req.getIsActive());
        if (req.getDisplayOrder() != null) {
            item.setDisplayOrder(req.getDisplayOrder());
        } else if (existing.isEmpty()) {
            item.setDisplayOrder(0);
        }
        item.setUpdatedAt(LocalDateTime.now());
        return MasterDataItemMapper.toDto(repository.save(item));
    }

    @PutMapping("/{id}")
    public ResponseEntity<MasterDataItemDto> update(@PathVariable Long id, @RequestBody MasterDataItemDto req) {
        Long companyId = CurrentUser.get().companyId();
        return repository
                .findByIdAndCompanyId(id, companyId)
                .map(item -> {
                    // bkz. V228 - Fatura Tipi/Ödeme Tipi'nin çekirdek satırları (SATIS/NAKIT vb.) ve
                    // Para Birimi'nin sistem para birimi (TRY) kodu değiştirilemez/silinemez -
                    // ~19 dosyada bu TAM kod değeriyle karşılaştırma yapılıyor (bkz. tasarım notu).
                    boolean isSystemRow = Boolean.TRUE.equals(item.getIsSystem()) || Boolean.TRUE.equals(item.getIsSystemCurrency());
                    if (isSystemRow) {
                        if (req.getCode() != null && !req.getCode().trim().equalsIgnoreCase(nullToEmpty(item.getCode()))) {
                            throw new BusinessRuleViolationException(
                                    "'" + item.getName() + "' bir çekirdek tanımdır, kodu değiştirilemez - yalnızca adı ve "
                                            + "aktif/pasif durumu düzenlenebilir.");
                        }
                        if (Boolean.TRUE.equals(item.getIsSystemCurrency()) && Boolean.FALSE.equals(req.getIsActive())) {
                            throw new BusinessRuleViolationException("Sistem para birimi (TRY) pasife alınamaz.");
                        }
                    } else {
                        validateCategoryRules(item.getCategory(), req.getCode());
                        item.setCode(req.getCode());
                    }
                    if (req.getName() != null && !req.getName().isBlank()) {
                        item.setName(req.getName().trim());
                    }
                    item.setExtraText(req.getExtraText());
                    if (req.getIsActive() != null) {
                        item.setIsActive(req.getIsActive());
                    }
                    if (req.getDisplayOrder() != null) {
                        item.setDisplayOrder(req.getDisplayOrder());
                    }
                    item.setUpdatedAt(LocalDateTime.now());
                    return ResponseEntity.ok(MasterDataItemMapper.toDto(repository.save(item)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * bkz. PROGRESS madde 115 QA bulgusu (FINDING-14) - jenerik Kurulum formu her kategori
     * için serbest metin kod kabul ediyordu; "Para Birimleri"ne kodu/adı "p" olan bir kayıt
     * eklenmiş ve tüm Müşteri/Fatura/Ödeme dropdown'larını kirletmişti. Para Birimi kodu
     * ISO 4217 (3 harf) olmak zorundadır.
     */
    private void validateCategoryRules(String category, String code) {
        if ("CURRENCY".equals(category)) {
            if (code == null || !code.trim().matches("[A-Za-z]{3}")) {
                throw new IllegalArgumentException(
                        "Para Birimi kodu ISO 4217 standardında 3 harf olmalıdır (ör. TRY, USD, EUR).");
            }
        }
    }
}
