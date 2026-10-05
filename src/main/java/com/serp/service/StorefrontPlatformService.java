package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.web.dto.StorefrontDto;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 - Faz S / S2e. Platform ekibinin vitrin kontrolleri: modül ve vitrin tipi açma, yayına alma
 * kontrol listesi, yayına alma / askıya alma, bakım modu. Kurum bu işlemleri yapamaz.
 *
 * <p>Yayına alma kontrol listesinin ölçülebilen maddeleri {@code blocking=true} engelleyicidir (B2C için ERP'de "Nihai Tüketici" carisi dahil); kargo kuralı, SMTP/SMS ve
 * henüz kodlanmamış maddeler (İYS, SSL) {@code blocking=false} bilgi satırıdır.
 */
@Service
public class StorefrontPlatformService {

    public record Settings(boolean enabled, boolean allowB2b, boolean allowB2c) {}

    public record Check(String key, String label, boolean ok, boolean blocking, String detail) {}

    public record PlatformStorefront(StorefrontDto storefront, boolean maintenanceMode, List<Check> readiness) {}

    private final CompanyEntitlementService entitlements;
    private final StorefrontRepository repository;
    private final StorefrontService storefrontService;
    private final JdbcTemplate jdbc;
    private final EmailService email;
    private final SmsService sms;

    public StorefrontPlatformService(CompanyEntitlementService entitlements, StorefrontRepository repository,
            StorefrontService storefrontService, JdbcTemplate jdbc, EmailService email, SmsService sms) {
        this.email = email;
        this.sms = sms;
        this.entitlements = entitlements;
        this.repository = repository;
        this.storefrontService = storefrontService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Settings settings(Long companyId) {
        List<String> types = entitlements.allowedStorefrontTypes(companyId);
        return new Settings(entitlements.isEnabled(companyId, "STOREFRONT"), types.contains("B2B"), types.contains("B2C"));
    }

    /** Modülü ve satılan vitrin tiplerini ayarlar. Vitrini olan bir tip kapatılamaz; veri varken modülü kapatmak {@code force} ister. */
    @Transactional
    public Settings saveSettings(Long companyId, Settings s, Long actorId, boolean force) {
        if (!s.allowB2b() && hasStorefronts(companyId, "B2B") || !s.allowB2c() && hasStorefronts(companyId, "B2C")) {
            throw new BusinessRuleViolationException("Vitrini olan bir vitrin tipi kapatılamaz; önce vitrinleri silin.");
        }
        if (s.enabled() && !s.allowB2b() && !s.allowB2c()) {
            throw new BusinessRuleViolationException("E-Ticaret modülünü açmak için en az bir vitrin tipi (B2B veya B2C) seçin.");
        }
        entitlements.setModules(companyId, java.util.Map.of("STOREFRONT", s.enabled()), actorId, force);
        entitlements.setAllowedStorefrontTypes(companyId, s.allowB2b(), s.allowB2c());
        return settings(companyId);
    }

    @Transactional(readOnly = true)
    public List<PlatformStorefront> list(Long companyId) {
        return repository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId).stream()
                .map(s -> new PlatformStorefront(StorefrontService.toDto(s), Boolean.TRUE.equals(s.getMaintenanceMode()), readiness(s))).toList();
    }

    /** Durum geçişi. LIVE için modül açık olmalı ve engelleyici kontrol maddelerinin hepsi geçmeli. */
    @Transactional
    public StorefrontDto setStatus(Long companyId, Long id, String status) {
        Storefront s = repository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı: id=" + id));
        if ("LIVE".equals(status)) {
            if (!entitlements.isEnabled(companyId, "STOREFRONT")) {
                throw new BusinessRuleViolationException("E-Ticaret modülü bu şirkete açık değil.");
            }
            List<String> failed = readiness(s).stream().filter(c -> c.blocking() && !c.ok()).map(Check::label).toList();
            if (!failed.isEmpty()) {
                throw new BusinessRuleViolationException("Yayına alma kontrol listesi tamamlanmadı: " + String.join("; ", failed));
            }
        }
        return storefrontService.setStatusByPlatform(companyId, id, status);
    }

    @Transactional
    public void setMaintenance(Long companyId, Long id, boolean on) {
        Storefront s = repository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı: id=" + id));
        s.setMaintenanceMode(on);
        s.setUpdatedAt(LocalDateTime.now());
        repository.saveAndFlush(s);
    }

    List<Check> readiness(Storefront s) {
        Long companyId = s.getCompanyId();
        boolean b2c = "B2C".equals(s.getStorefrontType());
        List<Check> checks = new ArrayList<>();
        checks.add(new Check("DOMAIN", "Alan adı tanımlı", s.getDomain() != null, true, s.getDomain()));
        checks.add(new Check("WAREHOUSE", "Stok kaynağı deposu seçili", s.getWarehouseId() != null, true, null));
        Long published = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_products WHERE storefront_id = ? AND company_id = ? AND is_published = TRUE",
                Long.class, s.getId(), companyId);
        checks.add(new Check("PRODUCTS", "En az bir yayınlanmış ürün", published != null && published > 0, true, published + " yayında"));
        Long unpublishedLegal = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_pages WHERE storefront_id = ? AND company_id = ? "
                + "AND is_required = TRUE AND is_published = FALSE", Long.class, s.getId(), companyId);
        checks.add(new Check("LEGAL_PAGES", "Zorunlu hukuki sayfalar yayında", unpublishedLegal != null && unpublishedLegal == 0, true,
                unpublishedLegal + " sayfa yayında değil"));
        checks.add(paymentCheck(s, b2c));
        if (b2c) {
            boolean retail = jdbc.queryForObject("SELECT COUNT(*) FROM customers WHERE company_id = ? AND retail_default = TRUE AND is_deleted = FALSE", Integer.class, companyId) > 0;
            checks.add(new Check("RETAIL_CUSTOMER", "ERP'de 'Nihai Tüketici' carisi tanımlı (üye siparişleri bu cariye yazılır)", retail, true, retail ? "Tanımlı" : "Cari kartında 'Nihai Tüketici' işaretli bir cari açın"));
        }
        int rateCount = StoreShippingService.rates(s.getShippingRatesJson()).size();
        boolean shippingRule = rateCount > 0 || s.getFreeShippingThreshold() != null;
        checks.add(new Check("SHIPPING", "Kargo ücret kuralı tanımlı (yoksa kargo ücretsizdir)", shippingRule, false, shippingRule ? rateCount + " basamak" : "Tablo yok: kargo ücretsiz sayılır"));
        boolean smtp = email.readConfig(companyId).isConfigured();
        checks.add(new Check("NOTIFICATIONS", "E-posta (SMTP) yapılandırıldı - doğrulama ve sipariş e-postaları için", smtp, false, smtp ? "Yapılandırıldı" : "Ayarlar > E-Posta"));
        boolean smsOk = sms.readConfig(companyId).isConfigured();
        checks.add(new Check("SMS", "SMS yapılandırıldı (telefon doğrulama/bildirim)", smsOk, false, smsOk ? "Yapılandırıldı" : "Ayarlar > SMS"));
        checks.add(new Check("IYS", "İYS bağlantısı", false, false, "İYS entegrasyonu sonraki fazda"));
        checks.add(new Check("SSL", "Alan adı doğrulandı ve SSL aktif", false, false, "Alan adı/SSL otomasyonu sonraki fazda"));
        return checks;
    }

    /** B2C'de ödeme entegrasyonu zorunlu (canlı anahtar + sağlıklı bağlantı); B2B'de cari/vade ile çalışabildiği için isteğe bağlı. */
    private Check paymentCheck(Storefront s, boolean required) {
        if (s.getPaymentIntegrationId() == null) {
            return new Check("PAYMENT", "Ödeme entegrasyonu (canlı) hazır", !required, required, required ? "Seçilmedi" : "B2B'de isteğe bağlı");
        }
        var rows = jdbc.queryForList("SELECT is_active, is_test_mode, last_health_status FROM integration_configs WHERE id = ? AND company_id = ?",
                s.getPaymentIntegrationId(), s.getCompanyId());
        if (rows.isEmpty()) {
            return new Check("PAYMENT", "Ödeme entegrasyonu (canlı) hazır", false, true, "Entegrasyon bulunamadı");
        }
        var r = rows.get(0);
        boolean active = Boolean.TRUE.equals(r.get("is_active"));
        boolean live = Boolean.FALSE.equals(r.get("is_test_mode"));
        boolean healthy = "HEALTHY".equals(r.get("last_health_status"));
        String detail = (active ? "" : "pasif; ") + (live ? "" : "test modunda; ") + (healthy ? "" : "bağlantı testi başarılı değil");
        return new Check("PAYMENT", "Ödeme entegrasyonu (canlı) hazır", active && live && healthy, true, detail.isEmpty() ? "Hazır" : detail);
    }

    private boolean hasStorefronts(Long companyId, String type) {
        return repository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId).stream().anyMatch(s -> type.equals(s.getStorefrontType()));
    }
}
