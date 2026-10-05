package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.domain.storefront.StorefrontAccount;
import com.serp.repository.StorefrontAccountRepository;
import com.serp.repository.StorefrontRepository;
import com.serp.security.SecretCodec;
import com.serp.security.TotpService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5 - Faz S / S3a. Vitrin hesapları: B2C üyelik, e-posta doğrulama, giriş + kilit, oturum, parola sıfırlama.
 *
 * <p>Güvenlik: parola BCrypt; doğrulama/sıfırlama jetonları ve oturum anahtarı 256 bit rastgele, veritabanında yalnız SHA-256 özeti;
 * girişte hesap yoksa da bcrypt karşılaştırması yapılır (zamanlama farkıyla hesap keşfi olmaz) ve hata mesajı hep aynıdır; her şey
 * {@code storefront_id} (dolayısıyla şirket) ile kapsanır. Jeton/oturum değerleri log'a yazılmaz.
 */
@Service
public class StorefrontAccountService {

    /** Oturum değeri ve (e-posta ile gönderilmek üzere) jeton; yalnız çağıran (Store API / bildirim) görür. */
    public record Issued(String rawToken, LocalDateTime expiresAt) {}

    public record Registration(Long accountId, String verificationToken) {}

    public record SessionPrincipal(Long sessionId, Long accountId, Long companyId, Long storefrontId, String accountType, String dealerRole,
            Long customerId, String email, String fullName, Long impersonatedBy) {

        /** Plasiyer bayi adına işlem yapıyorsa true: parola/2FA/kullanıcı yönetimi/hesap silme gibi hesap sahibine özel işlemler YAPILAMAZ (Store API zorunlu kılar). */
        public boolean impersonated() {
            return impersonatedBy != null;
        }

        public void requireDirect() {
            if (impersonated()) {
                throw new BusinessRuleViolationException("Bu işlem bayi adına yapılamaz; yalnızca hesap sahibi yapabilir.");
            }
        }
    }

    static final int MAX_FAILED_ATTEMPTS = 5;
    static final int LOCKOUT_MINUTES = 15;
    static final int SESSION_DAYS = 14;
    static final int VERIFY_HOURS = 48;
    static final int RESET_HOURS = 2;
    static final int INVITE_DAYS = 7;
    /** Plasiyerin bayi adına açtığı oturum kısa ömürlüdür ve kayan süreyle uzamaz. */
    static final int IMPERSONATION_HOURS = 4;
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9.-]{1,190}\\.[A-Za-z]{2,24}");
    private static final String BAD_LOGIN = "E-posta veya parola hatalı ya da hesap etkin değil.";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StorefrontAccountRepository accounts;
    private final StorefrontRepository storefronts;
    private final StorefrontPasswordPolicy policy;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final StorefrontConsentService consents;
    private final GoogleIdTokenVerifier google;
    private final TotpService totp;
    private final SecretCodec secrets;
    /** Hesap yokken de aynı maliyette karşılaştırma yapmak için. */
    private final String dummyHash;

    public StorefrontAccountService(StorefrontAccountRepository accounts, StorefrontRepository storefronts, StorefrontPasswordPolicy policy,
            PasswordEncoder encoder, JdbcTemplate jdbc, StorefrontConsentService consents, GoogleIdTokenVerifier google, TotpService totp, SecretCodec secrets) {
        this.accounts = accounts;
        this.storefronts = storefronts;
        this.policy = policy;
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.consents = consents;
        this.google = google;
        this.totp = totp;
        this.secrets = secrets;
        this.dummyHash = encoder.encode("dummy-password-for-timing-" + RANDOM.nextLong());
    }

    // ───────────────────────────── kayıt ve doğrulama ─────────────────────────────

    /** Üyelik formundaki rızalar. Üyelik koşulları + KVKK aydınlatma zorunludur; ticari ileti izinleri AYRI, isteğe bağlıdır ve kanal başınadır. */
    public record ConsentSubmission(boolean membershipTerms, boolean kvkkNotice, boolean commercialEmail, boolean commercialSms, boolean commercialCall) {}

    /**
     * Herkese açık B2C üyelik (Store API bunu çağırır): koşullar + KVKK onayı ZORUNLU ve yalnızca YAYINDAKİ metne verilebilir; rızalar,
     * metin sürümü ve istemci bilgisiyle eklemeli deftere yazılır. Ticari ileti izni üyeliğin koşulu değildir.
     */
    @Transactional
    public Registration register(Long companyId, Long storefrontId, String email, String password, String fullName, String phone,
            ConsentSubmission c, StorefrontConsentService.ClientInfo client) {
        if (c == null || !c.membershipTerms() || !c.kvkkNotice()) {
            throw new BusinessRuleViolationException("Üyelik koşullarını ve KVKK aydınlatma metnini okuduğunuzu onaylamanız gerekir.");
        }
        var terms = consents.publishedLegalVersion(companyId, storefrontId, "LEGAL_TERMS");
        var privacy = consents.publishedLegalVersion(companyId, storefrontId, "LEGAL_PRIVACY");
        Registration reg = registerMember(companyId, storefrontId, email, password, fullName, phone);
        recordRegistrationConsents(companyId, storefrontId, reg.accountId(), c, terms, privacy, client);
        return reg;
    }

    private void recordRegistrationConsents(Long companyId, Long storefrontId, Long accountId, ConsentSubmission c,
            StorefrontConsentService.LegalVersion terms, StorefrontConsentService.LegalVersion privacy, StorefrontConsentService.ClientInfo client) {
        consents.record(companyId, storefrontId, accountId, "MEMBERSHIP_TERMS", null, true, terms, "REGISTRATION", client);
        consents.record(companyId, storefrontId, accountId, "KVKK_NOTICE", null, true, privacy, "REGISTRATION", client);
        if (c.commercialEmail()) {
            consents.record(companyId, storefrontId, accountId, "COMMERCIAL_MESSAGE", "EMAIL", true, null, "REGISTRATION", client);
        }
        if (c.commercialSms()) {
            consents.record(companyId, storefrontId, accountId, "COMMERCIAL_MESSAGE", "SMS", true, null, "REGISTRATION", client);
        }
        if (c.commercialCall()) {
            consents.record(companyId, storefrontId, accountId, "COMMERCIAL_MESSAGE", "CALL", true, null, "REGISTRATION", client);
        }
    }

    /**
     * Google ile giriş/üyelik (yalnız B2C, vitrinde Google istemci kimliği tanımlıysa). Kimlik Google'ın imzalı ID token'ından gelir (e-posta Google
     * tarafından doğrulanmış olmalı). Hesap yoksa açılır — bunun için üyelik koşulları + KVKK onayı gerekir; yoksa {@link ConsentRequiredException}
     * fırlar ve arayüz onay adımını gösterip aynı token'la tekrar dener. Bayi (B2B) hesapları Google ile girmez.
     */
    @Transactional
    public Issued loginWithGoogle(Long companyId, Long storefrontId, String idToken, ConsentSubmission c, StorefrontConsentService.ClientInfo client) {
        Storefront sf = publicStorefront(companyId, storefrontId);
        if (!"B2C".equals(sf.getStorefrontType()) || sf.getGoogleClientId() == null) {
            throw new BusinessRuleViolationException("Bu vitrinde Google ile giriş kapalı.");
        }
        var identity = google.verify(idToken, sf.getGoogleClientId());
        String mail = normalize(identity.email());
        Optional<StorefrontAccount> found = accounts.findLive(sf.getId(), mail);
        StorefrontAccount a;
        if (found.isPresent()) {
            a = found.get();
            if (!"B2C_MEMBER".equals(a.getAccountType()) || "DISABLED".equals(a.getStatus())) {
                throw new BusinessRuleViolationException(BAD_LOGIN);
            }
            if ("PENDING".equals(a.getStatus())) { // e-postayı Google doğruladı
                a.setStatus("ACTIVE");
                a.setEmailVerifiedAt(LocalDateTime.now());
            }
        } else {
            if (c == null || !c.membershipTerms() || !c.kvkkNotice()) {
                throw new ConsentRequiredException();
            }
            var terms = consents.publishedLegalVersion(companyId, storefrontId, "LEGAL_TERMS");
            var privacy = consents.publishedLegalVersion(companyId, storefrontId, "LEGAL_PRIVACY");
            a = create(sf, "B2C_MEMBER", null, mail, null, identity.name(), null, "ACTIVE");
            a.setEmailVerifiedAt(LocalDateTime.now());
            recordRegistrationConsents(companyId, storefrontId, a.getId(), c, terms, privacy, client);
        }
        a.setLastLoginAt(LocalDateTime.now());
        accounts.save(a);
        return newSession(sf, a.getId(), null);
    }

    /** Rıza kaydı OLMADAN hesap açar: yalnızca iç kullanım ve testler içindir (paket-özel); herkese açık uç {@link #register} kullanır. */
    @Transactional
    Registration registerMember(Long companyId, Long storefrontId, String email, String password, String fullName, String phone) {
        Storefront sf = publicStorefront(companyId, storefrontId);
        if (!"B2C".equals(sf.getStorefrontType())) {
            throw new BusinessRuleViolationException("Bu vitrinde herkese açık üyelik yoktur; bayi başvurusu yapın.");
        }
        StorefrontAccount a = create(sf, "B2C_MEMBER", null, email, password, fullName, phone, "PENDING");
        return new Registration(a.getId(), issueToken(a.getId(), "EMAIL_VERIFY", VERIFY_HOURS).rawToken());
    }

    /** İç kullanım (bayi onayı, S3b): herkese açık kayıt kurallarını atlamadan hesap oluşturur; e-posta doğrulaması bayi daveti ile yapılır. */
    @Transactional
    public StorefrontAccount createAccount(Storefront sf, String accountType, String dealerRole, String email, String password, String fullName,
            String phone, String status) {
        return create(sf, accountType, dealerRole, email, password, fullName, phone, status);
    }

    @Transactional
    public void verifyEmail(Long storefrontId, String rawToken) {
        TokenHit hit = findToken(storefrontId, rawToken, "EMAIL_VERIFY");
        StorefrontAccount a = hit.account();
        markUsed(hit.tokenId());
        a.setStatus("ACTIVE");
        a.setEmailVerifiedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
    }

    /** Bayi yöneticisi/kullanıcısı daveti: bağlantıyı alan kişi ilk parolasını belirler (e-posta sahipliği de böylece doğrulanır). */
    @Transactional
    public Issued issueInvite(Long accountId) {
        return issueToken(accountId, "INVITE", INVITE_DAYS * 24);
    }

    @Transactional
    public void acceptInvite(Long storefrontId, String rawToken, String password) {
        TokenHit hit = findToken(storefrontId, rawToken, "INVITE");
        StorefrontAccount a = hit.account();
        if (!"PENDING".equals(a.getStatus())) {
            throw new BusinessRuleViolationException("Bağlantı geçersiz ya da süresi dolmuş.");
        }
        applyPassword(a, password); // zayıf parola jetonu tüketmez
        markUsed(hit.tokenId());
        a.setStatus("ACTIVE");
        a.setEmailVerifiedAt(LocalDateTime.now());
        accounts.save(a);
    }

    // ───────────────────────────── giriş / oturum ─────────────────────────────

    public Issued login(Long storefrontId, String email, String password) {
        return login(storefrontId, email, password, null);
    }

    /** İki adımlı doğrulaması açık hesapta parola doğruysa kod gerekir: kod yoksa {@link TotpRequiredException}, yanlışsa hatalı deneme sayılır. */
    @Transactional(noRollbackFor = BusinessRuleViolationException.class)
    public Issued login(Long storefrontId, String email, String password, String totpCode) {
        Storefront sf = storefronts.findById(storefrontId).filter(s -> !Boolean.TRUE.equals(s.getIsDeleted()))
                .orElseThrow(() -> new BusinessRuleViolationException(BAD_LOGIN));
        Optional<StorefrontAccount> found = accounts.findLive(storefrontId, normalize(email));
        String hash = found.map(StorefrontAccount::getPasswordHash).orElse(dummyHash);
        boolean matches = password != null && hash != null && encoder.matches(password, hash);
        StorefrontAccount a = found.orElse(null);
        if (a == null || !"ACTIVE".equals(a.getStatus())) {
            throw new BusinessRuleViolationException(BAD_LOGIN);
        }
        if (a.getLockedUntil() != null && a.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new BusinessRuleViolationException("Çok fazla hatalı deneme; hesap geçici olarak kilitlendi. Daha sonra tekrar deneyin.");
        }
        boolean totpOk = true;
        if (matches && Boolean.TRUE.equals(a.getTotpEnabled())) {
            if (totpCode == null || totpCode.isBlank()) {
                throw new TotpRequiredException();
            }
            totpOk = totp.verifyCode(secrets.decryptIfNeeded(a.getTotpSecret()), totpCode.trim());
        }
        if (!matches || !totpOk) {
            int failed = a.getFailedAttempts() + 1;
            a.setFailedAttempts(failed);
            if (failed >= MAX_FAILED_ATTEMPTS) {
                a.setLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
                a.setFailedAttempts(0);
            }
            accounts.save(a);
            throw new BusinessRuleViolationException(BAD_LOGIN);
        }
        if (a.getCustomerId() != null && jdbc.queryForObject("SELECT COUNT(*) FROM customers WHERE id = ? AND is_active = TRUE AND is_deleted = FALSE", Integer.class, a.getCustomerId()) == 0) {
            // parola doğru: hesap sahibine durumu söylemek güvenlidir (cari pasif/bloke; var olup olmadığı sızmaz)
            throw new BusinessRuleViolationException("Bayi hesabınız şu an kullanıma kapalı; lütfen firma ile iletişime geçin.");
        }
        a.setFailedAttempts(0);
        a.setLockedUntil(null);
        a.setLastLoginAt(LocalDateTime.now());
        accounts.save(a);
        return newSession(sf, a.getId(), null);
    }

    /** Plasiyer "bayi adına" girişi için (S3e) kullanılır; oturum {@code impersonatedBy} ile işaretlenir. */
    @Transactional
    public Issued newSession(Storefront sf, Long accountId, Long impersonatedBy) {
        String raw = randomToken();
        LocalDateTime expires = impersonatedBy == null ? LocalDateTime.now().plusDays(SESSION_DAYS) : LocalDateTime.now().plusHours(IMPERSONATION_HOURS);
        jdbc.update("INSERT INTO storefront_sessions (company_id, storefront_id, account_id, token_hash, expires_at, impersonated_by) VALUES (?, ?, ?, ?, ?, ?)",
                sf.getCompanyId(), sf.getId(), accountId, sha256(raw), expires, impersonatedBy);
        return new Issued(raw, expires);
    }

    /** Oturum anahtarını doğrular; süresi dolmamışsa kayan süreyle uzatır. Geçersizse boş. */
    @Transactional
    public Optional<SessionPrincipal> authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        List<SessionPrincipal> rows = jdbc.query("SELECT s.id, a.id, s.company_id, s.storefront_id, a.account_type, a.dealer_role, a.customer_id, a.email, a.full_name, s.impersonated_by "
                + "FROM storefront_sessions s JOIN storefront_accounts a ON a.id = s.account_id "
                + "WHERE s.token_hash = ? AND s.expires_at > ? AND a.status = 'ACTIVE' "
                + "AND (a.customer_id IS NULL OR EXISTS (SELECT 1 FROM customers c WHERE c.id = a.customer_id AND c.is_active = TRUE AND c.is_deleted = FALSE))",
                (rs, i) -> new SessionPrincipal(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getString(5), rs.getString(6),
                        rs.getObject(7) == null ? null : rs.getLong(7), rs.getString(8), rs.getString(9), rs.getObject(10) == null ? null : rs.getLong(10)),
                sha256(rawToken), LocalDateTime.now());
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        if (rows.get(0).impersonatedBy() == null) { // bayi adına açılan oturum uzamaz
            jdbc.update("UPDATE storefront_sessions SET last_seen_at = ?, expires_at = ? WHERE id = ?", LocalDateTime.now(), LocalDateTime.now().plusDays(SESSION_DAYS), rows.get(0).sessionId());
        }
        return Optional.of(rows.get(0));
    }

    /** İki adımlı doğrulama etkin mi (zorunluluk denetimi için hafif sorgu). */
    public boolean totpEnabled(Long accountId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT totp_enabled FROM storefront_accounts WHERE id = ?", Boolean.class, accountId));
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken != null) {
            jdbc.update("DELETE FROM storefront_sessions WHERE token_hash = ?", sha256(rawToken));
        }
    }

    // ───────────────────────────── KVKK: hesap kapatma ve veri indirme ─────────────────────────────

    /**
     * KVKK hesap kapatma = ANONİMLEŞTİRME (B2C üye, parolasıyla). Kişisel alanlar (e-posta, ad, telefon, parola, TOTP) silinir; oturumlar ve
     * jetonlar kapanır; rıza ispat satırları kalır ama IP/tarayıcı bilgisi temizlenir. Yasal saklama zorunlu cari/fatura kayıtları ERP'de kalır
     * (hesap yalnızca cari bağlantısını korur). Devam eden (işlenmemiş/iptal edilmemiş) siparişi olan hesap kapatılamaz.
     */
    @Transactional
    public void deleteAccount(Long companyId, Long accountId, String password) {
        StorefrontAccount a = activeAccount(companyId, accountId);
        if (!"B2C_MEMBER".equals(a.getAccountType())) {
            throw new BusinessRuleViolationException("Bayi kullanıcıları kurum tarafından yönetilir; hesabı kapatmak için kurumla iletişime geçin.");
        }
        if (password == null || a.getPasswordHash() == null || !encoder.matches(password, a.getPasswordHash())) {
            throw new BusinessRuleViolationException("Parola hatalı.");
        }
        if (a.getCustomerId() != null) {
            Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM channel_orders WHERE company_id = ? AND customer_id = ? AND status NOT IN ('PROCESSED', 'CANCELLED')",
                    Integer.class, companyId, a.getCustomerId());
            if (open != null && open > 0) {
                throw new BusinessRuleViolationException("Devam eden siparişiniz olduğu için hesap şu anda kapatılamıyor.");
            }
        }
        a.setEmail("silindi-" + a.getId() + "@anonim.invalid");
        a.setFullName(null);
        a.setPhone(null);
        a.setPasswordHash(null);
        a.setTotpSecret(null);
        a.setTotpEnabled(false);
        a.setEmailVerifiedAt(null);
        a.setStatus("DELETED");
        a.setUpdatedAt(LocalDateTime.now());
        accounts.saveAndFlush(a);
        jdbc.update("DELETE FROM storefront_sessions WHERE account_id = ?", a.getId());
        jdbc.update("DELETE FROM storefront_account_tokens WHERE account_id = ?", a.getId());
        jdbc.update("DELETE FROM storefront_account_addresses WHERE account_id = ?", a.getId()); // adres defteri kişisel veridir
        jdbc.update("DELETE FROM store_carts WHERE account_id = ?", a.getId());
        jdbc.update("UPDATE storefront_accounts SET card_user_key = NULL WHERE id = ?", a.getId());
        consents.scrubClientData(a.getId());
    }

    /** "Verilerimi indir" (KVKK m.11): hesabın kendisine ait kişisel verileri ve rıza geçmişi. Sırlar (parola, TOTP) dahil değildir. */
    @Transactional(readOnly = true)
    public Map<String, Object> exportData(Long companyId, Long accountId) {
        StorefrontAccount a = activeAccount(companyId, accountId);
        Map<String, Object> account = new LinkedHashMap<>();
        account.put("email", a.getEmail());
        account.put("fullName", a.getFullName());
        account.put("phone", a.getPhone());
        account.put("accountType", a.getAccountType());
        account.put("createdAt", a.getCreatedAt());
        account.put("emailVerifiedAt", a.getEmailVerifiedAt());
        account.put("lastLoginAt", a.getLastLoginAt());
        account.put("twoFactorEnabled", a.getTotpEnabled());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("account", account);
        out.put("consents", consents.history(accountId));
        return out;
    }

    // ───────────────────────────── iki adımlı doğrulama (isteğe bağlı) ─────────────────────────────

    public record TotpSetup(String secret, String otpauthUri) {}

    /** Kurulumu başlatır: sır şifreli saklanır ama kod doğrulanana kadar etkin olmaz. Zaten etkinse yeniden kurulamaz (önce kapatın). */
    @Transactional
    public TotpSetup beginTotp(Long companyId, Long accountId, String issuer) {
        StorefrontAccount a = activeAccount(companyId, accountId);
        if (Boolean.TRUE.equals(a.getTotpEnabled())) {
            throw new BusinessRuleViolationException("İki adımlı doğrulama zaten etkin.");
        }
        String secret = totp.encodeBase32(totp.generateSecretBytes());
        a.setTotpSecret(secrets.encrypt(secret));
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
        return new TotpSetup(secret, totp.buildOtpAuthUri(secret, a.getEmail(), issuer == null || issuer.isBlank() ? "Vitrin" : issuer));
    }

    @Transactional
    public void confirmTotp(Long companyId, Long accountId, String code) {
        StorefrontAccount a = activeAccount(companyId, accountId);
        if (a.getTotpSecret() == null || Boolean.TRUE.equals(a.getTotpEnabled())) {
            throw new BusinessRuleViolationException("Önce iki adımlı doğrulama kurulumunu başlatın.");
        }
        if (!totp.verifyCode(secrets.decryptIfNeeded(a.getTotpSecret()), code == null ? null : code.trim())) {
            throw new BusinessRuleViolationException("Doğrulama kodu hatalı.");
        }
        a.setTotpEnabled(true);
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
    }

    /** Kullanıcı kendi iki adımlı doğrulamasını parolasıyla kapatır. */
    @Transactional
    public void disableTotp(Long companyId, Long accountId, String password) {
        StorefrontAccount a = activeAccount(companyId, accountId);
        if (password == null || a.getPasswordHash() == null || !encoder.matches(password, a.getPasswordHash())) {
            throw new BusinessRuleViolationException("Parola hatalı.");
        }
        clearTotp(a);
    }

    /** Kurum (ERP) tarafından sıfırlama: telefonunu kaybeden bayi için. */
    @Transactional
    public void resetTotp(Long companyId, Long accountId) {
        clearTotp(accounts.findByIdAndCompanyId(accountId, companyId).orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı.")));
    }

    private void clearTotp(StorefrontAccount a) {
        a.setTotpEnabled(false);
        a.setTotpSecret(null);
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
    }

    private StorefrontAccount activeAccount(Long companyId, Long accountId) {
        return accounts.findByIdAndCompanyId(accountId, companyId).filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
    }

    // ───────────────────────────── parola ─────────────────────────────

    /** Parola sıfırlama isteği. Hesap varsa jeton döner (e-postayla gönderilir); yoksa boş — çağıran her durumda aynı yanıtı verir. */
    @Transactional
    public Optional<Issued> requestPasswordReset(Long storefrontId, String email) {
        return accounts.findLive(storefrontId, normalize(email)).filter(a -> "ACTIVE".equals(a.getStatus()))
                .map(a -> issueToken(a.getId(), "PASSWORD_RESET", RESET_HOURS));
    }

    @Transactional
    public void resetPassword(Long storefrontId, String rawToken, String newPassword) {
        TokenHit hit = findToken(storefrontId, rawToken, "PASSWORD_RESET");
        StorefrontAccount a = hit.account();
        applyPassword(a, newPassword); // zayıf parola jetonu tüketmez: kullanıcı aynı bağlantıyla tekrar dener
        markUsed(hit.tokenId());
        a.setFailedAttempts(0);
        a.setLockedUntil(null);
        accounts.save(a);
        jdbc.update("DELETE FROM storefront_sessions WHERE account_id = ?", a.getId()); // tüm oturumlar kapanır
    }

    @Transactional
    public void changePassword(Long companyId, Long accountId, String oldPassword, String newPassword) {
        StorefrontAccount a = accounts.findByIdAndCompanyId(accountId, companyId).filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
        if (oldPassword == null || a.getPasswordHash() == null || !encoder.matches(oldPassword, a.getPasswordHash())) {
            throw new BusinessRuleViolationException("Mevcut parola hatalı.");
        }
        applyPassword(a, newPassword);
        accounts.save(a);
        jdbc.update("DELETE FROM storefront_sessions WHERE account_id = ?", a.getId());
    }

    // ───────────────────────────── iç ─────────────────────────────

    private StorefrontAccount create(Storefront sf, String type, String dealerRole, String email, String password, String fullName, String phone, String status) {
        String mail = normalize(email);
        if (!EMAIL.matcher(mail).matches()) {
            throw new BusinessRuleViolationException("Geçerli bir e-posta adresi girin.");
        }
        if (fullName != null && fullName.length() > 150 || phone != null && phone.length() > 30) {
            throw new BusinessRuleViolationException("Ad en fazla 150, telefon en fazla 30 karakter olabilir.");
        }
        if (accounts.findLive(sf.getId(), mail).isPresent()) {
            throw new BusinessRuleViolationException("Bu e-posta adresiyle zaten bir hesap var.");
        }
        StorefrontAccount a = new StorefrontAccount();
        a.setCompanyId(sf.getCompanyId());
        a.setStorefrontId(sf.getId());
        a.setAccountType(type);
        a.setDealerRole(dealerRole);
        a.setEmail(mail);
        a.setFullName(fullName == null || fullName.isBlank() ? null : fullName.trim());
        a.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        a.setStatus(status);
        if (password != null) {
            String violation = policy.violation(password, mail, fullName);
            if (violation != null) {
                throw new BusinessRuleViolationException(violation);
            }
            a.setPasswordHash(encoder.encode(password));
        }
        return accounts.saveAndFlush(a);
    }

    private void applyPassword(StorefrontAccount a, String newPassword) {
        String violation = policy.violation(newPassword, a.getEmail(), a.getFullName());
        if (violation != null) {
            throw new BusinessRuleViolationException(violation);
        }
        a.setPasswordHash(encoder.encode(newPassword));
        a.setUpdatedAt(LocalDateTime.now());
    }

    private Issued issueToken(Long accountId, String purpose, int hours) {
        jdbc.update("DELETE FROM storefront_account_tokens WHERE account_id = ? AND purpose = ? AND used_at IS NULL", accountId, purpose);
        String raw = randomToken();
        LocalDateTime expires = LocalDateTime.now().plusHours(hours);
        jdbc.update("INSERT INTO storefront_account_tokens (account_id, purpose, token_hash, expires_at) VALUES (?, ?, ?, ?)", accountId, purpose, sha256(raw), expires);
        return new Issued(raw, expires);
    }

    private record TokenHit(Long tokenId, StorefrontAccount account) {}

    private void markUsed(Long tokenId) {
        jdbc.update("UPDATE storefront_account_tokens SET used_at = ? WHERE id = ?", LocalDateTime.now(), tokenId);
    }

    /** Geçerli tek kullanımlık jetonu bulur (tüketmez); yanlış/süresi dolmuş/kullanılmış jeton aynı hatayı verir. */
    private TokenHit findToken(Long storefrontId, String rawToken, String purpose) {
        String error = "Bağlantı geçersiz ya da süresi dolmuş.";
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleViolationException(error);
        }
        List<Long> ids = jdbc.queryForList("SELECT t.id FROM storefront_account_tokens t JOIN storefront_accounts a ON a.id = t.account_id "
                + "WHERE t.token_hash = ? AND t.purpose = ? AND t.used_at IS NULL AND t.expires_at > ? AND a.storefront_id = ? AND a.status <> 'DELETED'",
                Long.class, sha256(rawToken), purpose, LocalDateTime.now(), storefrontId);
        if (ids.isEmpty()) {
            throw new BusinessRuleViolationException(error);
        }
        Long accountId = jdbc.queryForObject("SELECT account_id FROM storefront_account_tokens WHERE id = ?", Long.class, ids.get(0));
        return new TokenHit(ids.get(0), accounts.findById(accountId).orElseThrow(() -> new BusinessRuleViolationException(error)));
    }

    /** Yalnız yayında/test vitrinde herkese açık işlem yapılabilir; taslak ve silinmiş vitrin yok sayılır. */
    private Storefront publicStorefront(Long companyId, Long storefrontId) {
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(storefrontId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        if (!Set.of("TEST", "LIVE").contains(sf.getStatus())) {
            throw new BusinessRuleViolationException("Vitrin şu anda üyelik almıyor.");
        }
        return sf;
    }

    static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    static String randomToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 kullanılamıyor", e);
        }
    }
}
