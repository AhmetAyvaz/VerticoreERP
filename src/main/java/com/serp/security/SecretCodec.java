package com.serp.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * bkz. test.md SEC-01-R - {@code system_parameters} sır değerlerini at-rest AES-GCM ile
 * şifreler/çözer ({@link SecretCrypto} sarmalayıcısı). {@code SystemParameterService.getString}
 * okurken şeffaf çözer; {@code SystemParameterController} yazarken sır key'leri şifreler.
 */
@Component
public class SecretCodec {

    private static final Logger log = LoggerFactory.getLogger(SecretCodec.class);

    private final SecretCrypto crypto;

    public SecretCodec(@Value("${SERP_SECRET_KEY:}") String configuredKey) {
        this.crypto = new SecretCrypto(configuredKey);
        if (!crypto.isProductionKey(configuredKey)) {
            log.warn("SERP_SECRET_KEY ayarlı DEĞİL - system_parameters sırları için GELİŞTİRME anahtarı "
                    + "kullanılıyor. ÜRETİMDE SERP_SECRET_KEY (Base64, 32 bayt) MUTLAKA ayarlanmalıdır (test.md SEC-01-R).");
        }
    }

    public String encrypt(String plaintext) {
        return crypto.encrypt(plaintext);
    }

    /** Şifreliyse çözer; düz metin (eski satır) ise aynen döner. */
    public String decryptIfNeeded(String stored) {
        if (!SecretCrypto.isEncrypted(stored)) {
            return stored;
        }
        return crypto.decrypt(stored);
    }

    public boolean isEncrypted(String value) {
        return SecretCrypto.isEncrypted(value);
    }
}
