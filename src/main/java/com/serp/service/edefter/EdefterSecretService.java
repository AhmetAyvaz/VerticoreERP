package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterSecret;
import com.serp.repository.edefter.EdefterSecretRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - spec §26. e-Defter kimlik bilgisi (entegratör API token,
 * sertifika PIN, HSM şifresi) deposu. PLAINTEXT SAKLANMAZ: AES-256-GCM (JDK {@code javax.crypto},
 * yeni bağımlılık YOK), 12-baytlık rastgele IV, 128-bit tag.
 *
 * <p>Master anahtar {@code SERP_SECRET_KEY} ortam değişkeninden gelir (Base64, 32 bayt). Ayar
 * YOKSA sabit bir tuz'dan türetilmiş bir GELİŞTİRME anahtarı kullanılır ve <b>uyarı loglanır</b>
 * - üretimde {@code SERP_SECRET_KEY} MUTLAKA ayarlanmalıdır. Şifre çözülmüş değer HİÇBİR ZAMAN
 * loglanmaz / DTO'ya konmaz. Üretimde bu servisin önüne OS/bulut secret store konması önerilir
 * (arayüz değişmeden).
 */
@Service
public class EdefterSecretService {

    private static final Logger log = LoggerFactory.getLogger(EdefterSecretService.class);
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final String ALGO = "AES/GCM/NoPadding";

    private final EdefterSecretRepository secretRepository;
    private final SecretKeySpec masterKey;
    private final SecureRandom random = new SecureRandom();

    public EdefterSecretService(EdefterSecretRepository secretRepository,
            @Value("${SERP_SECRET_KEY:}") String configuredKey) {
        this.secretRepository = secretRepository;
        this.masterKey = deriveKey(configuredKey);
    }

    private SecretKeySpec deriveKey(String configuredKey) {
        try {
            byte[] keyBytes;
            if (configuredKey != null && !configuredKey.isBlank()) {
                keyBytes = Base64.getDecoder().decode(configuredKey.trim());
                if (keyBytes.length != 32) {
                    keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
                }
            } else {
                log.warn("SERP_SECRET_KEY ayarlı DEĞİL - e-Defter sırları için GELİŞTİRME anahtarı kullanılıyor. "
                        + "ÜRETİMDE SERP_SECRET_KEY (Base64, 32 bayt) MUTLAKA ayarlanmalıdır (spec §26).");
                keyBytes = MessageDigest.getInstance("SHA-256")
                        .digest("verticore-edefter-dev-secret-key-v1".getBytes(StandardCharsets.UTF_8));
            }
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("e-Defter master anahtarı türetilemedi", e);
        }
    }

    @Transactional
    public void store(Long companyId, String secretKey, String plaintext) {
        if (plaintext == null) {
            throw EdefterException.badRequest("SECRET_EMPTY", "Boş sır saklanamaz: " + secretKey);
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, masterKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            EdefterSecret secret = secretRepository.findByCompanyIdAndSecretKey(companyId, secretKey)
                    .orElseGet(EdefterSecret::new);
            secret.setCompanyId(companyId);
            secret.setSecretKey(secretKey);
            secret.setCiphertext(Base64.getEncoder().encodeToString(ct));
            secret.setIv(Base64.getEncoder().encodeToString(iv));
            secret.setAlgorithm("AES-256-GCM");
            secret.setKeyVersion(1);
            if (secret.getId() != null) {
                secret.setRotatedAt(LocalDateTime.now());
            }
            secretRepository.save(secret);
        } catch (Exception e) {
            throw EdefterException.conflict("SECRET_ENCRYPT_FAILED", "Sır şifrelenemedi: " + secretKey);
        }
    }

    @Transactional(readOnly = true)
    public Optional<String> resolve(Long companyId, String secretKey) {
        return secretRepository.findByCompanyIdAndSecretKey(companyId, secretKey).map(s -> {
            try {
                byte[] iv = Base64.getDecoder().decode(s.getIv());
                byte[] ct = Base64.getDecoder().decode(s.getCiphertext());
                Cipher cipher = Cipher.getInstance(ALGO);
                cipher.init(Cipher.DECRYPT_MODE, masterKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
                return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw EdefterException.conflict("SECRET_DECRYPT_FAILED",
                        "Sır çözülemedi (master anahtar değişmiş olabilir): " + secretKey);
            }
        });
    }

    @Transactional(readOnly = true)
    public boolean exists(Long companyId, String secretKey) {
        return secretRepository.findByCompanyIdAndSecretKey(companyId, secretKey).isPresent();
    }
}
