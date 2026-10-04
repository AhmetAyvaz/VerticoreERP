package com.serp.service;

import com.serp.domain.storefront.StorefrontPage;
import com.serp.repository.StorefrontPageRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 / §7 - Faz S / S3c. KVKK aydınlatma / üyelik koşulları onayı ve ticari elektronik ileti izni
 * (kanal başına ayrı: e-posta, SMS, arama) için EKLEMELİ ispat defteri. Rızalar ayrı ayrıdır ve hiçbir zaman önceden işaretli ya da
 * üyeliğin koşulu değildir. Her kayıt, onaylanan metnin sürümünü (sayfa + gövde SHA-256) ve istemci bilgisini taşır.
 */
@Service
public class StorefrontConsentService {

    public record ClientInfo(String ip, String userAgent) {
        public static final ClientInfo NONE = new ClientInfo(null, null);
    }

    public record ConsentState(String consentType, String channel, boolean granted, String source, LocalDateTime createdAt) {}

    public record LegalVersion(Long pageId, String textHash) {}

    private static final Set<String> CHANNELS = Set.of("EMAIL", "SMS", "CALL");

    private final JdbcTemplate jdbc;
    private final StorefrontPageRepository pages;

    public StorefrontConsentService(JdbcTemplate jdbc, StorefrontPageRepository pages) {
        this.jdbc = jdbc;
        this.pages = pages;
    }

    /** Vitrinin YAYINDAKİ hukuki sayfasının sürümü; sayfa yayında değilse kayıt/onay yapılamaz (kullanıcı görmediği metni onaylayamaz). */
    @Transactional(readOnly = true)
    public LegalVersion publishedLegalVersion(Long companyId, Long storefrontId, String pageType) {
        StorefrontPage p = pages.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, storefrontId).stream()
                .filter(x -> pageType.equals(x.getPageType())).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrinin hukuki metinleri tanımlı değil."));
        if (!Boolean.TRUE.equals(p.getIsPublished()) || p.getBody() == null || p.getBody().isBlank()) {
            throw new BusinessRuleViolationException("Üyelik şu anda alınamıyor: '" + p.getTitle() + "' henüz yayınlanmamış.");
        }
        return new LegalVersion(p.getId(), StorefrontAccountService.sha256(p.getBody()));
    }

    @Transactional
    public void record(Long companyId, Long storefrontId, Long accountId, String type, String channel, boolean granted, LegalVersion version,
            String source, ClientInfo client) {
        if (channel != null && !CHANNELS.contains(channel)) {
            throw new BusinessRuleViolationException("Geçersiz ileti kanalı.");
        }
        ClientInfo c = client == null ? ClientInfo.NONE : client;
        jdbc.update("INSERT INTO storefront_consents (company_id, storefront_id, account_id, consent_type, channel, granted, page_id, text_hash, source, ip_address, user_agent, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", companyId, storefrontId, accountId, type, channel, granted,
                version == null ? null : version.pageId(), version == null ? null : version.textHash(), source,
                clip(c.ip(), 45), clip(c.userAgent(), 300), LocalDateTime.now());
    }

    /** Hesap ayarlarından ticari ileti iznini değiştirir; durum değişmediyse yeni satır eklemez. */
    @Transactional
    public void setCommercialConsent(Long companyId, Long storefrontId, Long accountId, String channel, boolean granted, String source, ClientInfo client) {
        if (channel == null || !CHANNELS.contains(channel)) {
            throw new BusinessRuleViolationException("Ticari ileti izni için kanal EMAIL, SMS veya CALL olmalıdır.");
        }
        Optional<Boolean> current = current(accountId, "COMMERCIAL_MESSAGE", channel);
        if (current.isPresent() && current.get() == granted) {
            return;
        }
        record(companyId, storefrontId, accountId, "COMMERCIAL_MESSAGE", channel, granted, null, source, client);
    }

    /** (tür, kanal) için geçerli rıza; hiç kayıt yoksa boş (= izin verilmemiş sayılır). */
    @Transactional(readOnly = true)
    public Optional<Boolean> current(Long accountId, String type, String channel) {
        List<Boolean> rows = jdbc.queryForList("SELECT granted FROM storefront_consents WHERE account_id = ? AND consent_type = ? "
                + "AND channel IS NOT DISTINCT FROM ? ORDER BY id DESC LIMIT 1", Boolean.class, accountId, type, channel);
        return rows.stream().findFirst();
    }

    /** Her (tür, kanal) için en güncel durum. */
    @Transactional(readOnly = true)
    public List<ConsentState> currentStates(Long accountId) {
        return jdbc.query("SELECT DISTINCT ON (consent_type, channel) consent_type, channel, granted, source, created_at FROM storefront_consents "
                + "WHERE account_id = ? ORDER BY consent_type, channel, id DESC",
                (rs, i) -> new ConsentState(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getTimestamp(5).toLocalDateTime()), accountId);
    }

    @Transactional(readOnly = true)
    public List<ConsentState> history(Long accountId) {
        return jdbc.query("SELECT consent_type, channel, granted, source, created_at FROM storefront_consents WHERE account_id = ? ORDER BY id",
                (rs, i) -> new ConsentState(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getTimestamp(5).toLocalDateTime()), accountId);
    }

    /** Hesap anonimleştirildiğinde ispat satırları KALIR (yasal dayanak); yalnızca kişisel veri sayılan IP ve tarayıcı bilgisi silinir. */
    @Transactional
    public void scrubClientData(Long accountId) {
        jdbc.update("UPDATE storefront_consents SET ip_address = NULL, user_agent = NULL WHERE account_id = ?", accountId);
    }

    private static String clip(String v, int max) {
        return v == null ? null : v.substring(0, Math.min(v.length(), max));
    }
}
