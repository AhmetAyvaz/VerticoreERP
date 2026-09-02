package com.serp.service.edefter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 - spec §24. SHA-256 hash yardımcısı (JDK {@code MessageDigest}, yeni
 * bağımlılık YOK). Deterministik: aynı bayt → aynı hash (spec §38).
 *
 * <p><b>KRİTİK (spec §24):</b> {@code sha256Hex} bir HASH üretir - elektronik imza / Mali Mühür
 * DEĞİLDİR. İmzalama {@code SignerProvider} soyutlamasının işidir (FAZ 7).
 */
@Service
public class EdefterCryptoService {

    public String sha256Hex(byte[] content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(content);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algoritması bulunamadı", e);
        }
    }

    public String sha256Hex(String content) {
        return sha256Hex(content.getBytes(StandardCharsets.UTF_8));
    }

    /** İki hash'i sabit-zamanlı karşılaştırır (timing sızıntısı önleme). */
    public boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
