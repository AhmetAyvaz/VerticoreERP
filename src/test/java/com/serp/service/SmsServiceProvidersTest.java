package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** SMS sağlayıcıları: SIMULATED anahtarsız denemede mesajı tabloya yazar; İLETİ MERKEZİ anahtar yokken "yapılandırılmadı" der, ulaşılamazsa istisna fırlatmaz. */
@SpringBootTest
@Transactional
class SmsServiceProvidersTest {

    private static final Long COMPANY = 1L;

    @Autowired SmsService sms;
    @Autowired SystemParameterService parameters;
    @Autowired JdbcTemplate jdbc;

    private void set(String key, String value) {
        // geliştirme DB'sinde bazı SMS parametre satırları olmayabilir: yoksa test işleminde oluşturulur
        if (jdbc.queryForObject("select count(*) from system_parameters where company_id = ? and param_key = ?", Integer.class, COMPANY, key) == 0) {
            jdbc.update("insert into system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label) values (?, 'SYSTEM', ?, 'STRING', '', '', true, ?, '', '')", COMPANY, key, key);
        }
        parameters.update(COMPANY, key, value, null, true);
    }

    @Test
    void simulatedProvider_recordsMessageInsteadOfSending() {
        set("SMS_PROVIDER", "SIMULATED");
        assertThat(sms.readConfig(COMPANY).isConfigured()).isTrue();
        var r = sms.send(COMPANY, "905321234567", "Doğrulama kodunuz 123456");
        assertThat(r.success()).isTrue();
        assertThat(jdbc.queryForObject("select message from simulated_sms where company_id = 1 and phone = '905321234567' order by id desc limit 1", String.class)).contains("123456");
    }

    @Test
    void iletiMerkezi_needsKeys_andFailsGracefullyWhenUnreachable() {
        set("SMS_PROVIDER", "ILETIMERKEZI");
        set("SMS_API_KEY", "");
        set("SMS_API_SECRET", "");
        assertThat(sms.readConfig(COMPANY).isConfigured()).isFalse();
        assertThat(sms.send(COMPANY, "905321234567", "x").success()).isFalse();

        // anahtar girilmiş (sahte) + ulaşılamayan adres: istisna yok, başarısız sonuç
        set("SMS_API_KEY", "dummy-key");
        set("SMS_API_SECRET", "dummy-hash");
        set("SMS_API_BASE_URL", "http://127.0.0.1:1");
        assertThat(sms.readConfig(COMPANY).isConfigured()).isTrue();
        var r = sms.send(COMPANY, "905321234567", "x");
        assertThat(r.success()).isFalse();
        assertThat(r.errorMessage()).contains("erişilemedi");
    }
}
