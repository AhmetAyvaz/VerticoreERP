package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 - Faz S / S2b. Vitrin kaydı + ayarları. Her sorgu company_id ile süzülür; bağlı kayıtlar
 * (depo, fiyat listesi, ödeme koşulu, cari grubu, ödeme entegrasyonu) aynı şirkete ait olmalıdır. Durum geçişlerinden LIVE/SUSPENDED
 * yalnız platform ekibine aittir ({@link #setStatusByPlatform}).
 */
@Service
public class StorefrontService {

    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_-]{2,30}");
    private static final Pattern DOMAIN = Pattern.compile("(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");
    private static final Pattern TEMP_ADDRESS = Pattern.compile("(?=.{4,60}$)[a-z0-9]([a-z0-9.-]*[a-z0-9])?:[0-9]{2,5}");
    private static final Pattern COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final Set<String> FONTS = Set.of("INTER", "ROBOTO", "OPEN_SANS", "LATO", "POPPINS", "NUNITO", "MONTSERRAT", "SOURCE_SANS");
    private static final int MAX_LOGO_CHARS = 700_000;

    private final StorefrontRepository repository;
    private final JdbcTemplate jdbc;
    private final StorefrontCatalogService catalogService;
    private final CompanyEntitlementService entitlements;

    public StorefrontService(StorefrontRepository repository, JdbcTemplate jdbc, StorefrontCatalogService catalogService,
            CompanyEntitlementService entitlements) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.catalogService = catalogService;
        this.entitlements = entitlements;
    }

    @Transactional(readOnly = true)
    public List<StorefrontDto> list(Long companyId) {
        return repository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId).stream().map(StorefrontService::toDto).toList();
    }

    @Transactional(readOnly = true)
    public StorefrontDto get(Long companyId, Long id) {
        return toDto(load(companyId, id));
    }

    @Transactional
    public StorefrontDto create(Long companyId, StorefrontDto dto) {
        Storefront s = new Storefront();
        s.setCompanyId(companyId);
        s.setStorefrontType(oneOf(dto.getStorefrontType(), Set.of("B2B", "B2C"), "Vitrin tipi B2B veya B2C olmalıdır."));
        requireAllowedType(companyId, s.getStorefrontType());
        apply(s, dto, companyId, null);
        Storefront saved = repository.saveAndFlush(s);
        catalogService.seedRequiredPages(companyId, saved.getId(), saved.getStorefrontType()); // zorunlu hukuki sayfa yuvaları
        return toDto(saved);
    }

    @Transactional
    public StorefrontDto update(Long companyId, Long id, StorefrontDto dto) {
        Storefront s = load(companyId, id);
        if (dto.getVersion() != null && !dto.getVersion().equals(s.getRowVersion())) {
            throw new BusinessRuleViolationException("Vitrin başka bir kullanıcı tarafından değiştirilmiş; sayfayı yenileyip tekrar deneyin.");
        }
        boolean editableType = "DRAFT".equals(s.getStatus());
        if (dto.getStorefrontType() != null && !dto.getStorefrontType().equals(s.getStorefrontType())) {
            if (!editableType) {
                throw new BusinessRuleViolationException("Vitrin tipi yalnızca taslak durumunda değiştirilebilir.");
            }
            s.setStorefrontType(oneOf(dto.getStorefrontType(), Set.of("B2B", "B2C"), "Vitrin tipi B2B veya B2C olmalıdır."));
            requireAllowedType(companyId, s.getStorefrontType());
        }
        apply(s, dto, companyId, id);
        s.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.saveAndFlush(s));
    }

    /** Yalnız taslak vitrin silinebilir (canlıya çıkmış vitrinin siparişleri/hesapları vardır). */
    @Transactional
    public void delete(Long companyId, Long id) {
        Storefront s = load(companyId, id);
        if (!"DRAFT".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca taslak durumundaki vitrin silinebilir.");
        }
        s.setIsDeleted(true);
        s.setUpdatedAt(LocalDateTime.now());
        repository.saveAndFlush(s);
    }

    /** Platform ekibi: yayına alma / askıya alma / geri çekme. Kurum bu geçişleri yapamaz. */
    @Transactional
    public StorefrontDto setStatusByPlatform(Long companyId, Long id, String status) {
        Storefront s = load(companyId, id);
        s.setStatus(oneOf(status, Set.of("DRAFT", "TEST", "LIVE", "SUSPENDED"), "Geçersiz vitrin durumu."));
        s.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.saveAndFlush(s));
    }

    /** Şirketin açabileceği vitrin tipleri (ERP vitrin formunda yetkisiz tip listede gösterilmez). */
    public List<String> allowedTypes(Long companyId) {
        return entitlements.allowedStorefrontTypes(companyId);
    }

    private void requireAllowedType(Long companyId, String type) {
        if (!entitlements.allowedStorefrontTypes(companyId).contains(type)) {
            throw new BusinessRuleViolationException("Bu şirket için " + type + " vitrin tipi tanımlı değil; platform ekibine başvurun.");
        }
    }

    private void apply(Storefront s, StorefrontDto d, Long companyId, Long selfId) {
        long self = selfId == null ? -1L : selfId;
        String code = d.getCode() == null ? "" : d.getCode().trim();
        if (!CODE.matcher(code).matches()) {
            throw new BusinessRuleViolationException("Vitrin kodu 2-30 karakter olmalı; yalnız harf, rakam, - ve _ kullanılabilir.");
        }
        if (repository.existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalseAndIdNot(companyId, code, self)) {
            throw new BusinessRuleViolationException("Bu vitrin kodu zaten kullanılıyor: " + code);
        }
        s.setCode(code);
        if (d.getName() == null || d.getName().isBlank() || d.getName().length() > 150) {
            throw new BusinessRuleViolationException("Vitrin adı 1-150 karakter olmalıdır.");
        }
        s.setName(d.getName().trim());

        if (d.getStatus() != null && !d.getStatus().equals(s.getStatus())) {
            if (!Set.of("DRAFT", "TEST").contains(d.getStatus()) || !Set.of("DRAFT", "TEST").contains(s.getStatus())) {
                throw new BusinessRuleViolationException("Yayına alma ve askıya alma yalnızca platform ekibi tarafından yapılır; kurum taslak ↔ test arasında geçiş yapabilir.");
            }
            s.setStatus(d.getStatus());
        }

        String domain = d.getDomain() == null || d.getDomain().isBlank() ? null : d.getDomain().trim().toLowerCase(Locale.ROOT);
        if (domain != null) {
            if (!DOMAIN.matcher(domain).matches()) {
                throw new BusinessRuleViolationException("Geçerli bir alan adı girin (örn. magaza.firma.com.tr).");
            }
            if (repository.existsByDomainIgnoreCaseAndIsDeletedFalseAndIdNot(domain, self)) {
                throw new BusinessRuleViolationException("Bu alan adı başka bir vitrinde kullanılıyor.");
            }
        }
        s.setDomain(domain);

        String temp = d.getTempAddress() == null || d.getTempAddress().isBlank() ? null : d.getTempAddress().trim().toLowerCase(Locale.ROOT);
        if (temp != null) {
            if (!TEMP_ADDRESS.matcher(temp).matches()) {
                throw new BusinessRuleViolationException("Geçici adres IP:port ya da ana makine:port biçiminde olmalıdır (örn. 130.61.11.155:3100).");
            }
            if (repository.existsByTempAddressIgnoreCaseAndIsDeletedFalseAndIdNot(temp, self)) {
                throw new BusinessRuleViolationException("Bu geçici adres başka bir vitrinde kullanılıyor.");
            }
        }
        s.setTempAddress(temp);

        s.setWarehouseId(ref(d.getWarehouseId(), "warehouses", "id = ? AND company_id = ? AND is_deleted = FALSE", companyId, "Depo"));
        s.setReturnWarehouseId(ref(d.getReturnWarehouseId(), "warehouses", "id = ? AND company_id = ? AND is_deleted = FALSE", companyId, "İade deposu"));
        s.setPriceListId(ref(d.getPriceListId(), "price_lists", "id = ? AND company_id = ? AND is_deleted = FALSE", companyId, "Fiyat listesi"));
        s.setPaymentTermId(ref(d.getPaymentTermId(), "payment_terms", "id = ? AND company_id = ?", companyId, "Ödeme koşulu"));
        s.setCustomerGroupId(ref(d.getCustomerGroupId(), "party_groups", "id = ? AND company_id = ? AND party_type = 'CUSTOMER'", companyId, "Müşteri grubu"));
        s.setPaymentIntegrationId(ref(d.getPaymentIntegrationId(), "integration_configs", "id = ? AND company_id = ? AND category = 'PAYMENT_GATEWAY'", companyId, "Ödeme entegrasyonu"));

        BigDecimal risk = d.getDefaultRiskLimit() == null ? BigDecimal.ZERO : d.getDefaultRiskLimit();
        if (risk.signum() < 0) {
            throw new BusinessRuleViolationException("Varsayılan risk limiti negatif olamaz.");
        }
        s.setDefaultRiskLimit(risk);

        boolean b2b = "B2B".equals(s.getStorefrontType());
        s.setShowPrices(d.getShowPrices() == null || d.getShowPrices());
        s.setStockDisplay(oneOf(d.getStockDisplay() == null ? (b2b ? "QUANTITY" : "STATUS") : d.getStockDisplay(),
                Set.of("NONE", "STATUS", "QUANTITY"), "Stok gösterimi NONE, STATUS veya QUANTITY olmalıdır."));
        s.setOutOfStockAction(oneOf(d.getOutOfStockAction() == null ? "CLOSE_SALE" : d.getOutOfStockAction(),
                Set.of("CLOSE_SALE", "HIDE", "PREORDER"), "Stok bitince davranışı CLOSE_SALE, HIDE veya PREORDER olmalıdır."));
        Integer lead = d.getPreorderLeadDays();
        if ("PREORDER".equals(s.getOutOfStockAction()) && (lead == null || lead < 1 || lead > 365)) {
            throw new BusinessRuleViolationException("Ön sipariş için teslim süresi (1-365 gün) zorunludur.");
        }
        s.setPreorderLeadDays("PREORDER".equals(s.getOutOfStockAction()) ? lead : null);
        s.setVatDisplay(oneOf(d.getVatDisplay() == null ? (b2b ? "EXCLUDED" : "INCLUDED") : d.getVatDisplay(),
                Set.of("INCLUDED", "EXCLUDED"), "KDV gösterimi INCLUDED veya EXCLUDED olmalıdır."));
        s.setOrderApproval(b2b ? oneOf(d.getOrderApproval() == null ? "AUTO" : d.getOrderApproval(), Set.of("AUTO", "MANUAL"),
                "Sipariş onayı AUTO veya MANUAL olmalıdır.") : "AUTO");
        s.setCheckoutMode(b2b ? oneOf(d.getCheckoutMode() == null ? "ORDER" : d.getCheckoutMode(), Set.of("ORDER", "QUOTE"),
                "Sepet modu ORDER veya QUOTE olmalıdır.") : "ORDER");
        int days = d.getCartRetentionDays() == null ? 30 : d.getCartRetentionDays();
        if (days < 1 || days > 365) {
            throw new BusinessRuleViolationException("Sepet saklama süresi 1-365 gün olmalıdır.");
        }
        s.setCartRetentionDays(days);
        s.setFreeShippingThreshold(nonNegative(d.getFreeShippingThreshold(), "Ücretsiz kargo eşiği"));
        s.setShippingRatesJson(StoreShippingService.validatedJson(d.getShippingRates()));
        s.setGa4Id(analyticsId(d.getGa4Id(), "G-[A-Z0-9]{4,15}", "GA4 ölçüm kimliği 'G-XXXXXXX' biçiminde olmalıdır."));
        s.setGtmId(analyticsId(d.getGtmId(), "GTM-[A-Z0-9]{4,10}", "GTM kimliği 'GTM-XXXXXX' biçiminde olmalıdır."));
        s.setPixelId(analyticsId(d.getPixelId(), "[0-9]{8,20}", "Meta Pixel kimliği 8-20 haneli sayı olmalıdır."));
        s.setTransferAccountIds(transferAccounts(d.getTransferAccountIds(), companyId));
        s.setInvoiceMoment(oneOf(d.getInvoiceMoment() == null ? "NONE" : d.getInvoiceMoment(), Set.of("NONE", "ON_SHIPMENT"), "Fatura zamanı NONE ya da ON_SHIPMENT olmalıdır."));
        s.setRequireDealerTotp(b2b && Boolean.TRUE.equals(d.getRequireDealerTotp()));

        String logo = d.getLogoDataUri() == null || d.getLogoDataUri().isBlank() ? null : d.getLogoDataUri();
        if (logo != null && (!logo.startsWith("data:image/") || logo.length() > MAX_LOGO_CHARS)) {
            throw new BusinessRuleViolationException("Logo geçerli bir görsel olmalı ve en fazla ~500 KB olabilir.");
        }
        s.setLogoDataUri(logo);
        s.setPrimaryColor(color(d.getPrimaryColor()));
        s.setSecondaryColor(color(d.getSecondaryColor()));
        String font = d.getFontKey() == null || d.getFontKey().isBlank() ? null : d.getFontKey().trim().toUpperCase(Locale.ROOT);
        if (font != null && !FONTS.contains(font)) {
            throw new BusinessRuleViolationException("Yazı tipi şunlardan biri olmalıdır: " + new java.util.TreeSet<>(FONTS));
        }
        s.setFontKey(font);
        String gid = d.getGoogleClientId() == null || d.getGoogleClientId().isBlank() ? null : d.getGoogleClientId().trim();
        if (gid != null && !gid.matches("[0-9]{6,}-[a-z0-9]{6,}\\.apps\\.googleusercontent\\.com")) {
            throw new BusinessRuleViolationException("Google istemci kimliği '123456-abc.apps.googleusercontent.com' biçiminde olmalıdır.");
        }
        s.setGoogleClientId(gid);
    }

    /** Bağlı kaydın aynı şirkete ait olduğunu doğrular (tablo/koşul sabittir, kullanıcı girdisi değildir). */
    private Long ref(Long id, String table, String where, Long companyId, String label) {
        if (id == null) {
            return null;
        }
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Integer.class, id, companyId);
        if (n == null || n == 0) {
            throw new BusinessRuleViolationException(label + " bulunamadı: id=" + id);
        }
        return id;
    }

    /** Havale hesapları: şirkete ait, silinmemiş BANKA hesabı ve IBAN'ı dolu olmalı (müşteriye gösterilir). */
    private String transferAccounts(List<Long> ids, Long companyId) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        if (ids.size() > 5) {
            throw new BusinessRuleViolationException("En fazla 5 havale hesabı seçilebilir.");
        }
        for (Long id : ids) {
            Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM cash_bank_accounts WHERE id = ? AND company_id = ? AND is_deleted = FALSE AND account_type = 'BANKA' AND iban IS NOT NULL AND iban <> ''", Integer.class, id, companyId);
            if (ok == null || ok == 0) {
                throw new BusinessRuleViolationException("Havale hesabı geçersiz (IBAN'lı, şirkete ait banka hesabı olmalı): id=" + id);
            }
        }
        return String.join(",", ids.stream().map(String::valueOf).toList());
    }

    /** Analitik kimliği sayfaya betik olarak gömüldüğü için biçimi sıkı doğrulanır (betik enjeksiyonu engeli). */
    private static String analyticsId(String v, String regex, String message) {
        if (v == null || v.isBlank()) {
            return null;
        }
        if (!v.trim().matches(regex)) {
            throw new BusinessRuleViolationException(message);
        }
        return v.trim();
    }

    private static BigDecimal nonNegative(BigDecimal v, String label) {
        if (v != null && v.signum() < 0) {
            throw new BusinessRuleViolationException(label + " negatif olamaz.");
        }
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static String color(String c) {
        if (c == null || c.isBlank()) {
            return null;
        }
        if (!COLOR.matcher(c.trim()).matches()) {
            throw new BusinessRuleViolationException("Renk #RRGGBB biçiminde olmalıdır.");
        }
        return c.trim().toUpperCase(Locale.ROOT);
    }

    private static String oneOf(String value, Set<String> allowed, String message) {
        if (value == null || !allowed.contains(value)) {
            throw new BusinessRuleViolationException(message);
        }
        return value;
    }

    private Storefront load(Long companyId, Long id) {
        return repository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı: id=" + id));
    }

    static StorefrontDto toDto(Storefront s) {
        StorefrontDto d = new StorefrontDto();
        d.setId(s.getId());
        d.setCode(s.getCode());
        d.setName(s.getName());
        d.setStorefrontType(s.getStorefrontType());
        d.setStatus(s.getStatus());
        d.setDomain(s.getDomain());
        d.setTempAddress(s.getTempAddress());
        d.setReturnWarehouseId(s.getReturnWarehouseId());
        d.setPublicUrl(s.publicBaseUrl());
        d.setWarehouseId(s.getWarehouseId());
        d.setPaymentIntegrationId(s.getPaymentIntegrationId());
        d.setCustomerGroupId(s.getCustomerGroupId());
        d.setPriceListId(s.getPriceListId());
        d.setPaymentTermId(s.getPaymentTermId());
        d.setDefaultRiskLimit(s.getDefaultRiskLimit());
        d.setShowPrices(s.getShowPrices());
        d.setStockDisplay(s.getStockDisplay());
        d.setOutOfStockAction(s.getOutOfStockAction());
        d.setPreorderLeadDays(s.getPreorderLeadDays());
        d.setVatDisplay(s.getVatDisplay());
        d.setOrderApproval(s.getOrderApproval());
        d.setCheckoutMode(s.getCheckoutMode());
        d.setCartRetentionDays(s.getCartRetentionDays());
        d.setFreeShippingThreshold(s.getFreeShippingThreshold());
        d.setShippingRates(StoreShippingService.rates(s.getShippingRatesJson()));
        d.setRequireDealerTotp(s.getRequireDealerTotp());
        d.setInvoiceMoment(s.getInvoiceMoment());
        d.setTransferAccountIds(s.getTransferAccountIds() == null || s.getTransferAccountIds().isBlank() ? List.of()
                : java.util.Arrays.stream(s.getTransferAccountIds().split(",")).map(Long::valueOf).toList());
        d.setGa4Id(s.getGa4Id());
        d.setGtmId(s.getGtmId());
        d.setPixelId(s.getPixelId());
        d.setLogoDataUri(s.getLogoDataUri());
        d.setPrimaryColor(s.getPrimaryColor());
        d.setSecondaryColor(s.getSecondaryColor());
        d.setFontKey(s.getFontKey());
        d.setGoogleClientId(s.getGoogleClientId());
        d.setVersion(s.getRowVersion());
        d.setCreatedAt(s.getCreatedAt());
        return d;
    }
}
