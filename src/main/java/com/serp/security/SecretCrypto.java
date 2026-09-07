package com.serp.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * bkz. test.md SEC-01-R - {@code system_parameters} sırlarının at-rest şifrelenmesi. e-Defter
 * {@code EdefterSecretService} ile AYNI şema: AES-256-GCM (JDK {@code javax.crypto}, yeni bağımlılık
 * YOK), 12-baytlık rastgele IV, 128-bit tag. Master anahtar {@code SERP_SECRET_KEY} (Base64, 32 bayt);
 * yoksa sabit tuz'dan türetilmiş GELİŞTİRME anahtarı + uyarı.
 *
 * <p>Saklama biçimi: {@code "gcm:v1:" + base64(iv) + ":" + base64(ciphertext)}. {@link #isEncrypted}
 * bu öneki tanır — düz metin (eski) değerler dokunulmadan geçer.
 *
 * <p>Bu sınıf hem {@code SecretCodec} (@Component) hem de {@code db.migration.V145} tarafından
 * kullanılır; kripto mantığı TEK yerde durur.
 */
public final class SecretCrypto {

    public static final String PREFIX = "gcm:v1:";

    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final String ALGO = "AES/GCM/NoPadding";
    private static final String DEV_SALT = "verticore-sysparam-dev-secret-key-v1";

    private final SecretKeySpec masterKey;
    private final SecureRandom random = new SecureRandom();

    public SecretCrypto(String configuredKey) {
        this.masterKey = deriveKey(configuredKey);
    }

    /** {@code SERP_SECRET_KEY} ortam değişkeninden bir örnek (migration için). */
    public static SecretCrypto fromEnv() {
        return new SecretCrypto(System.getenv("SERP_SECRET_KEY"));
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /** {@code true} ise anahtar ortam değişkeninden geldi (üretim); {@code false} = geliştirme anahtarı. */
    public boolean isProductionKey(String configuredKey) {
        return configuredKey != null && !configuredKey.isBlank();
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        if (isEncrypted(plaintext)) {
            return plaintext; // zaten şifreli
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, masterKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(ct);
        } catch (Exception e) {
            throw new IllegalStateException("Sır şifrelenemedi", e);
        }
    }

    public String decrypt(String stored) {
        if (!isEncrypted(stored)) {
            return stored; // düz metin (eski satır) - dokunma
        }
        try {
            String[] parts = stored.substring(PREFIX.length()).split(":", 2);
            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] ct = Base64.getDecoder().decode(parts[1]);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.DECRYPT_MODE, masterKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Sır çözülemedi (SERP_SECRET_KEY değişmiş olabilir)", e);
        }
    }

    private static SecretKeySpec deriveKey(String configuredKey) {
        try {
            byte[] keyBytes;
            if (configuredKey != null && !configuredKey.isBlank()) {
                keyBytes = Base64.getDecoder().decode(configuredKey.trim());
                if (keyBytes.length != 32) {
                    keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
                }
            } else {
                keyBytes = MessageDigest.getInstance("SHA-256").digest(DEV_SALT.getBytes(StandardCharsets.UTF_8));
            }
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Master anahtar türetilemedi", e);
        }
    }
}
