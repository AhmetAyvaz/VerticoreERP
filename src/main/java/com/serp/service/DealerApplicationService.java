package com.serp.service;

import com.serp.domain.sales.Customer;
import com.serp.domain.storefront.DealerApplication;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DealerApplicationRepository;
import com.serp.repository.PaymentTermRepository;
import com.serp.repository.StorefrontRepository;
import com.serp.web.CustomerController;
import com.serp.web.dto.CustomerDto;
import com.serp.web.dto.PartyAddressDto;
import com.serp.web.dto.PartyContactDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S3b. B2B bayi başvurusu → kurum onayı → otomatik cari.
 *
 * <p>Onayda aynı VKN'li cari varsa ona bağlanır (mevcut cariye dokunulmaz); yoksa cari, ERP'nin kendi cari oluşturma kuralları
 * ({@link CustomerController#create}: alan tanımları, VKN doğrulaması/tekilliği, otomatik kod, 120.xx alt hesap, adres/kişi) birebir
 * çalıştırılarak açılır - vitrin ERP mantığını ikinci kez yazmaz. Bu çağrı onaylayan ERP kullanıcısının oturumu içinde yapılır.
 * Yönetici hesabı parolasız açılır; davet bağlantısıyla bayi parolasını kendisi belirler.
 */
@Service
public class DealerApplicationService {

    public record SubmitRequest(String companyName, String taxNumber, String taxOffice, String address, String city, String district,
            String phone, String contactName, String contactEmail, String contactPhone, String bankReference, String tradeReference,
            boolean kvkkNotice, String clientIp) {}

    public record DocumentUpload(String fileName, String contentType, byte[] data) {}

    public record DocumentInfo(Long id, String fileName, String contentType, Integer sizeBytes) {}

    public record ApplicationDto(Long id, Long storefrontId, String status, String companyName, String taxNumber, String taxOffice, String address,
            String city, String district, String phone, String contactName, String contactEmail, String contactPhone, String bankReference,
            String tradeReference, String rejectReason, Long customerId, Boolean linkedExistingCustomer, LocalDateTime decidedAt,
            LocalDateTime createdAt, LocalDateTime kvkkAcceptedAt, List<DocumentInfo> documents) {}

    /** Boş bırakılan alan vitrin cari şablonundan alınır. */
    public record ApprovalOptions(Long customerGroupId, Long priceListId, Long paymentTermId, BigDecimal riskLimit, String salesmanCode, Long taxOfficeId) {}

    public record ApprovalResult(Long customerId, boolean linkedExistingCustomer, Long accountId, String inviteToken, LocalDateTime inviteExpiresAt) {}

    public record DocumentContent(String fileName, String contentType, byte[] data) {}

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9.-]{1,190}\\.[A-Za-z]{2,24}");
    private static final int MAX_DOCUMENTS = 5;
    private static final int MAX_DOCUMENT_BYTES = 2 * 1024 * 1024;
    private static final Set<String> DOCUMENT_TYPES = Set.of("application/pdf", "image/png", "image/jpeg");

    private final DealerApplicationRepository applications;
    private final StorefrontRepository storefronts;
    private final StorefrontAccountService accountService;
    private final CustomerRepository customers;
    private final CustomerController customerController;
    private final PaymentTermRepository paymentTerms;
    private final MasterDataLinkResolver masterData;
    private final JdbcTemplate jdbc;
    private final StorefrontConsentService consents;

    public DealerApplicationService(DealerApplicationRepository applications, StorefrontRepository storefronts,
            StorefrontAccountService accountService, CustomerRepository customers, CustomerController customerController,
            PaymentTermRepository paymentTerms, MasterDataLinkResolver masterData, JdbcTemplate jdbc, StorefrontConsentService consents) {
        this.applications = applications;
        this.storefronts = storefronts;
        this.accountService = accountService;
        this.customers = customers;
        this.customerController = customerController;
        this.paymentTerms = paymentTerms;
        this.masterData = masterData;
        this.jdbc = jdbc;
        this.consents = consents;
    }

    // ───────────────────────────── bayi (herkese açık) ─────────────────────────────

    @Transactional
    public Long submit(Long companyId, Long storefrontId, SubmitRequest r, List<DocumentUpload> documents) {
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(storefrontId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        if (!"B2B".equals(sf.getStorefrontType()) || !Set.of("TEST", "LIVE").contains(sf.getStatus())) {
            throw new BusinessRuleViolationException("Bu vitrin bayi başvurusu almıyor.");
        }
        if (!r.kvkkNotice()) {
            throw new BusinessRuleViolationException("Başvuru için KVKK aydınlatma metnini okuduğunuzu onaylamanız gerekir.");
        }
        var legal = consents.publishedLegalVersion(companyId, storefrontId, "LEGAL_PRIVACY");
        String name = text(r.companyName(), 200, "Unvan", true);
        String tax = r.taxNumber() == null ? "" : r.taxNumber().trim();
        if (!tax.chars().allMatch(Character::isDigit) || !(tax.length() == 10 || tax.length() == 11) || !TcknValidator.isValidTcknOrVkn(tax)) {
            throw new BusinessRuleViolationException("Vergi numarası (VKN/TCKN) geçersiz.");
        }
        String email = r.contactEmail() == null ? "" : r.contactEmail().trim().toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(email).matches()) {
            throw new BusinessRuleViolationException("Yetkili e-posta adresi geçersiz.");
        }
        List<DocumentUpload> docs = documents == null ? List.of() : documents;
        validateDocuments(docs);
        if (applications.existsByStorefrontIdAndTaxNumberAndStatus(storefrontId, tax, "SUBMITTED")) {
            throw new BusinessRuleViolationException("Bu vergi numarasıyla bekleyen bir başvuru zaten var.");
        }
        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_accounts WHERE storefront_id = ? AND lower(email) = ? AND status <> 'DELETED'",
                Integer.class, storefrontId, email);
        if (existing != null && existing > 0) {
            throw new BusinessRuleViolationException("Bu e-posta adresiyle zaten bir bayi hesabı var.");
        }

        DealerApplication a = new DealerApplication();
        a.setCompanyId(companyId);
        a.setStorefrontId(storefrontId);
        a.setCompanyName(name);
        a.setTaxNumber(tax);
        a.setTaxOffice(text(r.taxOffice(), 100, "Vergi dairesi", false));
        a.setAddress(text(r.address(), 500, "Adres", false));
        a.setCity(text(r.city(), 100, "İl", false));
        a.setDistrict(text(r.district(), 100, "İlçe", false));
        a.setPhone(text(r.phone(), 30, "Telefon", false));
        a.setContactName(text(r.contactName(), 150, "Yetkili adı", true));
        a.setContactEmail(email);
        a.setContactPhone(text(r.contactPhone(), 30, "Yetkili telefonu", false));
        a.setBankReference(text(r.bankReference(), 1000, "Banka referansı", false));
        a.setTradeReference(text(r.tradeReference(), 1000, "Ticari referans", false));
        a.setKvkkAcceptedAt(LocalDateTime.now());
        a.setKvkkTextHash(legal.textHash());
        a.setKvkkIp(r.clientIp() == null ? null : r.clientIp().substring(0, Math.min(r.clientIp().length(), 45)));
        DealerApplication saved = applications.saveAndFlush(a);
        for (DocumentUpload d : docs) {
            jdbc.update("INSERT INTO dealer_application_documents (application_id, file_name, content_type, size_bytes, data) VALUES (?, ?, ?, ?, ?)",
                    saved.getId(), safeFileName(d.fileName()), d.contentType(), d.data().length, d.data());
        }
        return saved.getId();
    }

    // ───────────────────────────── kurum (ERP) ─────────────────────────────

    @Transactional(readOnly = true)
    public List<ApplicationDto> list(Long companyId, String status, Long storefrontId) {
        return applications.search(companyId, status == null || status.isBlank() ? null : status, storefrontId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public ApplicationDto get(Long companyId, Long id) {
        return toDto(load(companyId, id));
    }

    @Transactional(readOnly = true)
    public DocumentContent document(Long companyId, Long applicationId, Long documentId) {
        load(companyId, applicationId);
        List<DocumentContent> rows = jdbc.query("SELECT file_name, content_type, data FROM dealer_application_documents WHERE id = ? AND application_id = ?",
                (rs, i) -> new DocumentContent(rs.getString(1), rs.getString(2), rs.getBytes(3)), documentId, applicationId);
        return rows.stream().findFirst().orElseThrow(() -> new BusinessRuleViolationException("Belge bulunamadı."));
    }

    @Transactional
    public ApprovalResult approve(Long companyId, Long id, ApprovalOptions o, Long actorUserId) {
        DealerApplication a = load(companyId, id);
        requireSubmitted(a);
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(a.getStorefrontId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        ApprovalOptions opt = o == null ? new ApprovalOptions(null, null, null, null, null, null) : o;

        List<Customer> sameTax = customers.findByCompanyIdAndTaxNumberAndIsDeletedFalse(companyId, a.getTaxNumber());
        boolean linked = !sameTax.isEmpty();
        Long customerId = linked ? sameTax.get(0).getId() : createCustomer(companyId, a, sf, opt);

        var account = accountService.createAccount(sf, "B2B_USER", "ADMIN", a.getContactEmail(), null, a.getContactName(), a.getContactPhone(), "PENDING");
        account.setCustomerId(customerId);
        var invite = accountService.issueInvite(account.getId());

        a.setStatus("APPROVED");
        a.setCustomerId(customerId);
        a.setLinkedExistingCustomer(linked);
        a.setDecidedBy(actorUserId);
        a.setDecidedAt(LocalDateTime.now());
        applications.saveAndFlush(a);
        return new ApprovalResult(customerId, linked, account.getId(), invite.rawToken(), invite.expiresAt());
    }

    @Transactional
    public ApplicationDto reject(Long companyId, Long id, String reason, Long actorUserId) {
        DealerApplication a = load(companyId, id);
        requireSubmitted(a);
        String why = text(reason, 500, "Ret nedeni", true);
        a.setStatus("REJECTED");
        a.setRejectReason(why);
        a.setDecidedBy(actorUserId);
        a.setDecidedAt(LocalDateTime.now());
        return toDto(applications.saveAndFlush(a));
    }

    // ───────────────────────────── iç ─────────────────────────────

    private Long createCustomer(Long companyId, DealerApplication a, Storefront sf, ApprovalOptions o) {
        CustomerDto dto = new CustomerDto();
        dto.setCompanyName(a.getCompanyName());
        dto.setTaxNumber(a.getTaxNumber());
        // Vergi dairesi ERP'de ana veri listesinden seçilir: onaylayan seçtiyse o, yoksa başvurudaki metin ad/koda göre eşlenir
        var office = masterData.resolve(companyId, "TAX_OFFICE", o.taxOfficeId(), a.getTaxOffice());
        if (office != null) {
            dto.setTaxOfficeId(office.getId());
            dto.setTaxOffice(MasterDataLinkResolver.textOf(office));
        } else {
            dto.setTaxOffice(a.getTaxOffice());
        }
        dto.setEmail(a.getContactEmail());
        dto.setPhone(a.getPhone() != null ? a.getPhone() : a.getContactPhone());
        dto.setSalesChannel("B2B");
        dto.setCustomerGroupId(o.customerGroupId() != null ? o.customerGroupId() : sf.getCustomerGroupId());
        dto.setDefaultPriceListId(o.priceListId() != null ? o.priceListId() : sf.getPriceListId());
        Long termId = o.paymentTermId() != null ? o.paymentTermId() : sf.getPaymentTermId();
        if (termId != null) {
            dto.setPaymentTermDays(paymentTerms.findById(termId).filter(t -> companyId.equals(t.getCompanyId())).map(t -> t.getTermDays())
                    .orElseThrow(() -> new BusinessRuleViolationException("Ödeme koşulu bulunamadı: id=" + termId)));
        }
        BigDecimal risk = o.riskLimit() != null ? o.riskLimit() : sf.getDefaultRiskLimit();
        if (risk.signum() < 0) {
            throw new BusinessRuleViolationException("Risk limiti negatif olamaz.");
        }
        dto.setRiskLimit(risk);
        dto.setSalesmanCode(o.salesmanCode() == null || o.salesmanCode().isBlank() ? null : o.salesmanCode().trim());
        if (a.getAddress() != null || a.getCity() != null) {
            PartyAddressDto addr = new PartyAddressDto();
            addr.setTitle("Fatura Adresi");
            addr.setAddressType("BILLING");
            addr.setCountry("Türkiye");
            addr.setCity(a.getCity());
            addr.setDistrict(a.getDistrict());
            addr.setFullAddress(a.getAddress());
            addr.setIsDefaultBilling(true);
            addr.setIsDefaultShipping(true);
            dto.setAddresses(new ArrayList<>(List.of(addr)));
        }
        PartyContactDto contact = new PartyContactDto();
        contact.setFullName(a.getContactName());
        contact.setEmail(a.getContactEmail());
        contact.setPhone(a.getContactPhone());
        contact.setJobTitle("Bayi Yetkilisi");
        contact.setIsPrimary(true);
        dto.setContacts(new ArrayList<>(List.of(contact)));
        return customerController.create(dto).getId();
    }

    private void requireSubmitted(DealerApplication a) {
        if (!"SUBMITTED".equals(a.getStatus())) {
            throw new BusinessRuleViolationException("Başvuru zaten sonuçlandırılmış.");
        }
    }

    private void validateDocuments(List<DocumentUpload> docs) {
        if (docs.size() > MAX_DOCUMENTS) {
            throw new BusinessRuleViolationException("En fazla " + MAX_DOCUMENTS + " belge yüklenebilir.");
        }
        for (DocumentUpload d : docs) {
            if (d.data() == null || d.data().length == 0 || d.data().length > MAX_DOCUMENT_BYTES) {
                throw new BusinessRuleViolationException("Belge boş olamaz ve en fazla 2 MB olabilir.");
            }
            if (!DOCUMENT_TYPES.contains(d.contentType()) || !magicMatches(d.contentType(), d.data())) {
                throw new BusinessRuleViolationException("Yalnızca PDF, PNG ve JPEG belgeler kabul edilir (dosya içeriği türüyle uyuşmalı).");
            }
        }
    }

    /** Dosya türü başlığına güvenilmez; ilk baytlar (imza) beyan edilen türle uyuşmalı. */
    private static boolean magicMatches(String type, byte[] d) {
        return switch (type) {
            case "application/pdf" -> d.length > 4 && d[0] == '%' && d[1] == 'P' && d[2] == 'D' && d[3] == 'F';
            case "image/png" -> d.length > 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G';
            case "image/jpeg" -> d.length > 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF;
            default -> false;
        };
    }

    private static String safeFileName(String name) {
        String n = name == null ? "belge" : name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        return n.isEmpty() ? "belge" : n.substring(0, Math.min(n.length(), 200));
    }

    private static String text(String v, int max, String label, boolean required) {
        if (v == null || v.isBlank()) {
            if (required) {
                throw new BusinessRuleViolationException(label + " zorunludur.");
            }
            return null;
        }
        if (v.length() > max) {
            throw new BusinessRuleViolationException(label + " en fazla " + max + " karakter olabilir.");
        }
        return v.trim();
    }

    private DealerApplication load(Long companyId, Long id) {
        return applications.findByIdAndCompanyId(id, companyId).orElseThrow(() -> new BusinessRuleViolationException("Başvuru bulunamadı: id=" + id));
    }

    private ApplicationDto toDto(DealerApplication a) {
        List<DocumentInfo> docs = jdbc.query("SELECT id, file_name, content_type, size_bytes FROM dealer_application_documents WHERE application_id = ? ORDER BY id",
                (rs, i) -> new DocumentInfo(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)), a.getId());
        return new ApplicationDto(a.getId(), a.getStorefrontId(), a.getStatus(), a.getCompanyName(), a.getTaxNumber(), a.getTaxOffice(), a.getAddress(),
                a.getCity(), a.getDistrict(), a.getPhone(), a.getContactName(), a.getContactEmail(), a.getContactPhone(), a.getBankReference(),
                a.getTradeReference(), a.getRejectReason(), a.getCustomerId(), a.getLinkedExistingCustomer(), a.getDecidedAt(), a.getCreatedAt(), a.getKvkkAcceptedAt(), docs);
    }
}
