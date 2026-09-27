package com.serp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Yeni şirketlerin (roller, hesap planı, master data, numaratör, rol şablonları) klonlandığı kaynak şirketin kimliği.
 * Önceden kodun birden çok yerine gömülü sabit ({@code 1L}) idi (bkz. denetim bulgusu - ERP mimarisi: tek şirkete
 * bağımlılık riski, ortam değiştiğinde/o şirket kimliği farklı bir kuruluma taşındığında sessizce kırılır).
 * Ortam değişkeniyle geçersiz kılınabilir; varsayılan davranış AYNI kalır.
 */
@Component
public class TemplateCompanyProperties {

    private final Long id;

    public TemplateCompanyProperties(@Value("${serp.template-company-id:1}") Long id) {
        this.id = id;
    }

    public Long id() {
        return id;
    }
}
