package com.serp.service;

import com.serp.domain.storefront.StorefrontAccount;
import com.serp.repository.StorefrontAccountRepository;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S3d. Telefon doğrulama (SMS OTP). Kod 6 haneli, 5 dakika geçerli, hesap başına en çok
 * 5 yanlış deneme; SMS istismarını (maliyet/spam) sınırlamak için hesap başına 60 sn bekleme + günde 5 gönderim, aynı numaraya günde 5 gönderim.
 * Kod özetlenerek saklanır ve hiçbir yerde log'a yazılmaz. Numara yalnızca Türkiye cep numarasıdır (905XXXXXXXXX).
 */
@Service
public class StorefrontPhoneService {

    static final int CODE_MINUTES = 5;
    static final int MAX_ATTEMPTS = 5;
    static final int COOLDOWN_SECONDS = 60;
    static final int MAX_PER_DAY = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StorefrontAccountRepository accounts;
    private final SmsGateway sms;
    private final JdbcTemplate jdbc;

    public StorefrontPhoneService(StorefrontAccountRepository accounts, SmsGateway sms, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.sms = sms;
        this.jdbc = jdbc;
    }

    /** 05xx / +90 5xx / 905xx biçimlerini "905XXXXXXXXX"e çevirir; cep numarası değilse hata. */
    static String normalize(String raw) {
        String d = raw == null ? "" : raw.replaceAll("[\\s()\\-.]", "");
        if (d.startsWith("+")) {
            d = d.substring(1);
        }
        if (d.startsWith("0")) {
            d = "9" + d;
        } else if (d.length() == 10 && d.startsWith("5")) {
            d = "90" + d;
        }
        if (!d.matches("905\\d{9}")) {
            throw new BusinessRuleViolationException("Geçerli bir Türkiye cep telefonu numarası girin (örn. 0532 123 45 67).");
        }
        return d;
    }

    /** Kodu gönderir. Hesap önce e-postasını doğrulamış (ACTIVE) olmalıdır. */
    @Transactional
    public void sendCode(Long companyId, Long accountId, String phone, String storefrontName) {
        accounts.findByIdAndCompanyId(accountId, companyId).filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
        String number = normalize(phone);
        LocalDateTime now = LocalDateTime.now();

        List<LocalDateTime> last = jdbc.query("SELECT created_at FROM storefront_phone_otps WHERE account_id = ? ORDER BY id DESC LIMIT 1",
                (rs, i) -> rs.getTimestamp(1).toLocalDateTime(), accountId);
        if (!last.isEmpty() && last.get(0).plusSeconds(COOLDOWN_SECONDS).isAfter(now)) {
            throw new BusinessRuleViolationException("Yeni kod için lütfen " + COOLDOWN_SECONDS + " saniye bekleyin.");
        }
        LocalDateTime since = now.minusHours(24);
        Integer byAccount = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_phone_otps WHERE account_id = ? AND created_at > ?", Integer.class, accountId, since);
        Integer byPhone = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_phone_otps WHERE phone = ? AND created_at > ?", Integer.class, number, since);
        if (byAccount != null && byAccount >= MAX_PER_DAY || byPhone != null && byPhone >= MAX_PER_DAY) {
            throw new BusinessRuleViolationException("Günlük doğrulama kodu sınırına ulaşıldı; yarın tekrar deneyin.");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String salt = HexFormat.of().formatHex(randomBytes(8));
        // eski kod geçersiz olur ama SATIR KALIR: günlük gönderim sayacı bu satırlara dayanır
        jdbc.update("UPDATE storefront_phone_otps SET used_at = ? WHERE account_id = ? AND used_at IS NULL", now, accountId);
        Long otpId = jdbc.queryForObject("INSERT INTO storefront_phone_otps (account_id, phone, code_hash, salt, expires_at, created_at) VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, accountId, number, hash(salt, code), salt, now.plusMinutes(CODE_MINUTES), now);
        String text = (storefrontName == null || storefrontName.isBlank() ? "Doğrulama" : storefrontName) + " doğrulama kodunuz: " + code + ". Kimseyle paylaşmayın.";
        if (!sms.send(companyId, number, text)) {
            // gönderilemeyen kod kullanıcıya hak yakmasın: yalnız bu satırı geri al ve açık hata ver
            jdbc.update("DELETE FROM storefront_phone_otps WHERE id = ?", otpId);
            throw new BusinessRuleViolationException("SMS gönderilemedi; lütfen daha sonra tekrar deneyin.");
        }
    }

    /** Kodu doğrular; doğruysa numara hesabın doğrulanmış telefonu olur. Yanlış denemeler sayılır (en çok 5). */
    @Transactional(noRollbackFor = BusinessRuleViolationException.class)
    public void verifyCode(Long companyId, Long accountId, String code) {
        StorefrontAccount a = accounts.findByIdAndCompanyId(accountId, companyId).filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
        String bad = "Kod hatalı ya da süresi dolmuş.";
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, phone, code_hash, salt, attempts FROM storefront_phone_otps "
                + "WHERE account_id = ? AND used_at IS NULL AND expires_at > ? ORDER BY id DESC LIMIT 1", accountId, LocalDateTime.now());
        if (rows.isEmpty() || code == null || !code.matches("\\d{6}")) {
            throw new BusinessRuleViolationException(bad);
        }
        Map<String, Object> otp = rows.get(0);
        long id = ((Number) otp.get("id")).longValue();
        int attempts = ((Number) otp.get("attempts")).intValue();
        if (attempts >= MAX_ATTEMPTS) {
            throw new BusinessRuleViolationException("Çok fazla hatalı deneme; yeni kod isteyin.");
        }
        boolean ok = MessageDigest.isEqual(hash((String) otp.get("salt"), code).getBytes(), ((String) otp.get("code_hash")).getBytes());
        if (!ok) {
            jdbc.update("UPDATE storefront_phone_otps SET attempts = attempts + 1 WHERE id = ?", id);
            throw new BusinessRuleViolationException(bad);
        }
        jdbc.update("UPDATE storefront_phone_otps SET used_at = ? WHERE id = ?", LocalDateTime.now(), id);
        a.setPhone((String) otp.get("phone"));
        a.setPhoneVerifiedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        accounts.save(a);
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static String hash(String salt, String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((salt + ":" + code).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 kullanılamıyor", e);
        }
    }
}
