package com.serp.migration;

import com.serp.security.SecretCrypto;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. test.md SEC-01-R - {@code system_parameters}'ta düz metin saklanan sırları (SMTP parolası,
 * entegratör API anahtarı / webhook sırrı, SMS API sırrı) at-rest AES-GCM ile şifreler. Aynı şema
 * {@code EdefterSecretService} + {@link SecretCrypto}; anahtar {@code SERP_SECRET_KEY} (yoksa
 * geliştirme anahtarı - runtime {@code SecretCodec} de aynısını türetir).
 *
 * <p>Spring bean olan tek Flyway Java migration'ı (Spring Boot {@code JavaMigration} bean'lerini
 * Flyway'e otomatik geçirir; SQL AES çalıştıramaz). Idempotent: {@code gcm:v1:} önekli değerler atlanır.
 */
@Component
public class V145__encrypt_system_parameter_secrets extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V145__encrypt_system_parameter_secrets.class);

    private final SecretCrypto crypto;

    public V145__encrypt_system_parameter_secrets(
            @org.springframework.beans.factory.annotation.Value("${SERP_SECRET_KEY:}") String configuredKey) {
        this.crypto = new SecretCrypto(configuredKey);
    }

    @Override
    public void migrate(Context context) throws Exception {
        int encrypted = 0;
        try (Statement select = context.getConnection().createStatement();
                ResultSet rs = select.executeQuery("SELECT id, param_key, param_value FROM system_parameters");
                PreparedStatement update = context.getConnection()
                        .prepareStatement("UPDATE system_parameters SET param_value = ? WHERE id = ?")) {
            while (rs.next()) {
                long id = rs.getLong("id");
                String key = rs.getString("param_key");
                String value = rs.getString("param_value");
                if (value == null || value.isBlank() || !isSecretKey(key) || SecretCrypto.isEncrypted(value)) {
                    continue;
                }
                update.setString(1, crypto.encrypt(value));
                update.setLong(2, id);
                update.addBatch();
                encrypted++;
            }
            update.executeBatch();
        }
        log.info("V145: {} adet system_parameters sır değeri at-rest şifrelendi (SEC-01-R).", encrypted);
    }

    /** {@code SystemParameterController.isSecretKey} ile AYNI kural (migration'da o sınıfa bağlanmamak için kopya). */
    private static boolean isSecretKey(String paramKey) {
        if (paramKey == null) {
            return false;
        }
        String k = paramKey.toUpperCase(Locale.ROOT);
        return k.endsWith("_PASSWORD")
                || k.endsWith("_SECRET")
                || k.endsWith("_API_KEY")
                || k.endsWith("_TOKEN")
                || k.endsWith("_PRIVATE_KEY");
    }
}
