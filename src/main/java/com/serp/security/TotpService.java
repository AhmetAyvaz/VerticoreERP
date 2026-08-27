package com.serp.security;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C/9.E - "2FA / MFA: TOTP (Authenticator App)". RFC 6238 (TOTP) + RFC
 * 4226 (HOTP) standart algoritmasının, HARİCİ bir kütüphane (bu projede yok, bkz. pom.xml)
 * EKLEMEDEN, saf Java (`javax.crypto.Mac`, HmacSHA1) ile kendi içinde tam bir uygulaması -
 * ToastContainer.tsx'in kendi progress-bar'ını/PortalMenu.tsx'in kendi konumlandırmasını
 * elle yazdığı "gereksiz bağımlılık ekleme" karşıtı ilkeyle AYNI. Google Authenticator/Microsoft
 * Authenticator gibi standart uygulamalarla BİREBİR uyumludur (30 saniyelik pencere, 6 hane,
 * Base32 gizli anahtar - `otpauth://totp/...` URI şeması).
 */
@Service
public class TotpService {

    private static final int TIME_STEP_SECONDS = 30;
    private static final int CODE_DIGITS = 6;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    /** Yeni bir kullanıcı için rastgele, 160-bit (20 byte) ham gizli anahtar üretir - RFC 4226
     * madde 4 önerisi. */
    public byte[] generateSecretBytes() {
        byte[] bytes = new byte[20];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    public String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int bits = 0;
        int value = 0;
        for (byte b : data) {
            value = (value << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                sb.append(BASE32_ALPHABET.charAt((value >> (bits - 5)) & 0x1F));
                bits -= 5;
            }
        }
        if (bits > 0) {
            sb.append(BASE32_ALPHABET.charAt((value << (5 - bits)) & 0x1F));
        }
        return sb.toString();
    }

    private byte[] decodeBase32(String encoded) {
        String clean = encoded.trim().toUpperCase().replace("=", "");
        int bits = 0;
        int value = 0;
        List<Byte> out = new ArrayList<>();
        for (char c : clean.toCharArray()) {
            int idx = BASE32_ALPHABET.indexOf(c);
            if (idx < 0) continue;
            value = (value << 5) | idx;
            bits += 5;
            if (bits >= 8) {
                out.add((byte) ((value >> (bits - 8)) & 0xFF));
                bits -= 8;
            }
        }
        byte[] result = new byte[out.size()];
        for (int i = 0; i < out.size(); i++) result[i] = out.get(i);
        return result;
    }

    /** Authenticator uygulamalarının QR koddan okuduğu standart URI (bkz. frontend'in mevcut
     * `qrcode` paketiyle - EDespatchOfficialTemplate.tsx'te zaten kullanılan AYNI paket - bu
     * URI'yi karekoda çevirmesi, yeni bir bağımlılık GEREKMEZ). */
    public String buildOtpAuthUri(String base32Secret, String accountLabel, String issuer) {
        String encodedLabel = java.net.URLEncoder.encode(issuer + ":" + accountLabel, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        String encodedIssuer = java.net.URLEncoder.encode(issuer, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + encodedLabel + "?secret=" + base32Secret + "&issuer=" + encodedIssuer
                + "&algorithm=SHA1&digits=" + CODE_DIGITS + "&period=" + TIME_STEP_SECONDS;
    }

    /** bkz. sınıf yorumu - şu anki 30sn'lik pencere +/- 1 pencere (saat kayması toleransı,
     * standart authenticator uygulamalarının davranışıyla TUTARLI) içinde 6 haneli kodu
     * doğrular. */
    public boolean verifyCode(String base32Secret, String code) {
        if (code == null || !code.matches("\\d{6}")) {
            return false;
        }
        long currentWindow = Instant.now().getEpochSecond() / TIME_STEP_SECONDS;
        byte[] key = decodeBase32(base32Secret);
        for (long window = currentWindow - 1; window <= currentWindow + 1; window++) {
            if (generateCode(key, window).equals(code)) {
                return true;
            }
        }
        return false;
    }

    private String generateCode(byte[] key, long counter) {
        try {
            byte[] counterBytes = ByteBuffer.allocate(8).putLong(counter).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(counterBytes);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % (int) Math.pow(10, CODE_DIGITS);
            return String.format("%0" + CODE_DIGITS + "d", otp);
        } catch (Exception e) {
            throw new IllegalStateException("TOTP kodu üretilemedi", e);
        }
    }

    /** GÖREV bölüm 9.E "acil durum yedek kurtarma kodları" - 10 adet, insan tarafından
     * okunabilir (XXXX-XXXX) tek-kullanımlık kod. Çağıran taraf bunları HASH'leyip
     * saklamalıdır (bkz. UserService#enableTotp) - ham hâlleri yalnızca BİR KEZ, üretim
     * anında kullanıcıya gösterilir. */
    public List<String> generateBackupCodes() {
        SecureRandom random = new SecureRandom();
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int a = random.nextInt(10000);
            int b = random.nextInt(10000);
            codes.add(String.format("%04d-%04d", a, b));
        }
        return codes;
    }
}
