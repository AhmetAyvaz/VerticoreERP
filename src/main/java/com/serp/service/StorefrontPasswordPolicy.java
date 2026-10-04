package com.serp.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - vitrin hesap parolası: en az 8 karakter, bileşim kuralı YOK; yaygın ve sızıntıda geçen
 * parolalar reddedilir. Sızıntı denetimi Have I Been Pwned "range" API'sidir (k-anonymity: parolanın SHA-1 özetinin yalnızca ilk 5
 * karakteri gider; parola ya da tam özet hiçbir zaman gönderilmez). Servise ulaşılamazsa kayıt engellenmez (fail-open).
 */
@Component
public class StorefrontPasswordPolicy {

    static final int MIN_LENGTH = 8;
    /** BCrypt yalnızca ilk 72 baytı kullanır; fazlası sessizce yok sayılırdı. */
    static final int MAX_BYTES = 72;

    private static final Logger log = LoggerFactory.getLogger(StorefrontPasswordPolicy.class);

    /** En sık kullanılan (genel + Türkçe) parolalar; yalnız küçük harfle karşılaştırılır. */
    private static final Set<String> COMMON = Set.of(
            "12345678", "123456789", "1234567890", "12345678910", "password", "password1", "password123", "passw0rd", "qwertyui",
            "qwerty123", "qwertyuiop", "11111111", "00000000", "88888888", "123123123", "1q2w3e4r", "1q2w3e4r5t", "iloveyou", "sunshine",
            "princess", "football", "baseball", "welcome1", "admin123", "administrator", "letmein1", "monkey123", "dragon123", "abc12345",
            "abcd1234", "asdfghjk", "asdf1234", "zxcvbnm1", "trustno1", "superman", "michael1", "shadow12", "master123", "123qweasd",
            "sifre123", "sifre1234", "parola123", "parola1234", "sifreniz", "turkiye1", "turkiye123", "istanbul", "istanbul34", "ankara06",
            "ankara1923", "izmir3535", "ataturk1881", "ataturk1923", "ataturk123", "galatasaray", "galatasaray1905", "fenerbahce",
            "fenerbahce1907", "besiktas1903", "besiktas", "trabzonspor", "trabzon61", "kocaeli41", "bursa1630", "adana0101", "mehmet123",
            "ahmet123", "mustafa123", "ali123456", "fatma123", "ayse1234", "hayat123", "sevgi123", "askim123", "canim123", "kardesim",
            "sanane123", "kimsenbilmez", "123456aa", "aa123456", "a1234567", "a12345678", "q1w2e3r4", "q1w2e3r4t5", "1qaz2wsx", "zaq12wsx",
            "pass1234", "test1234", "deneme123", "deneme1234", "merhaba123", "merhaba1", "selam123", "sevgilim", "benimsifrem", "default1");

    private final String hibpUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public StorefrontPasswordPolicy(@Value("${serp.storefront.hibp-url:https://api.pwnedpasswords.com/range/}") String hibpUrl) {
        this.hibpUrl = hibpUrl;
    }

    /** Parola kurala uymuyorsa kullanıcıya gösterilecek ilk ihlali, uyuyorsa {@code null} döner. {@code identity}: e-posta/ad (parolada geçmemeli). */
    public String violation(String password, String... identity) {
        if (password == null || password.length() < MIN_LENGTH) {
            return "Parola en az " + MIN_LENGTH + " karakter olmalıdır.";
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return "Parola en fazla " + MAX_BYTES + " bayt (yaklaşık 72 karakter) olabilir.";
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower) || lower.chars().distinct().count() <= 2 || isSequence(lower)) {
            return "Bu parola çok yaygın; tahmin edilmesi kolay olmayan bir parola seçin.";
        }
        for (String id : identity) {
            String local = id == null ? "" : id.toLowerCase(Locale.ROOT).split("@")[0];
            if (local.length() >= 4 && lower.contains(local)) {
                return "Parola e-posta adresinizi ya da adınızı içermemelidir.";
            }
        }
        if (isBreached(password)) {
            return "Bu parola veri sızıntılarında görülmüş; başka bir parola seçin.";
        }
        return null;
    }

    private static boolean isSequence(String s) {
        boolean asc = true;
        boolean desc = true;
        for (int i = 1; i < s.length(); i++) {
            asc &= s.charAt(i) == s.charAt(i - 1) + 1;
            desc &= s.charAt(i) == s.charAt(i - 1) - 1;
        }
        return asc || desc;
    }

    /** k-anonymity sorgusu; hata/zaman aşımında false (fail-open). */
    boolean isBreached(String password) {
        if (hibpUrl == null || hibpUrl.isBlank()) {
            return false;
        }
        try {
            String sha1 = HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-1").digest(password.getBytes(StandardCharsets.UTF_8)));
            HttpRequest req = HttpRequest.newBuilder(URI.create(hibpUrl + sha1.substring(0, 5))).timeout(Duration.ofSeconds(2))
                    .header("Add-Padding", "true").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                return false;
            }
            String suffix = sha1.substring(5);
            return res.body().lines().map(l -> l.split(":")).anyMatch(p -> p.length == 2 && p[0].trim().equalsIgnoreCase(suffix) && !p[1].trim().equals("0"));
        } catch (Exception e) {
            log.warn("Parola sızıntı denetimi atlandı: {}", e.toString());
            return false;
        }
    }
}
