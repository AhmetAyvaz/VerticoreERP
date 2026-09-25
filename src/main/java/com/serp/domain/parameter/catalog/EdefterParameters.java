package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.EDEFTER;

import java.util.List;

/**
 * bkz. test.md FP-01 - EDEFTER modülü parametre kataloğu (Sistem Kontrol Paneli'nden yönetilir).
 *
 * <p>bkz. kullanıcı talebi ("e-imza entegrasyonunu Entegrasyonlar sayfasından yönetelim, veri
 * tekrarı olmasın") - imza/gönderim entegratörüyle ilgili TÜM parametreler (sağlayıcı seçimi,
 * uç noktalar, zaman aşımı, ortam, sırlar) buradan Sistem > Entegrasyonlar'a ({@code
 * IntegrationCategory.EDEFTER}, {@code EdefterIntegratorProviderHandler}) TAŞINDI - artık iki
 * ayrı yerde aynı bilgi tutulmuyor. Burada yalnızca entegratörden BAĞIMSIZ, gerçekten "sistem
 * parametresi" olan ayarlar kalır: yerel dosya yolları (arşiv dizini, XSD yolları) ve şirketin
 * kendi yasal sınıflandırması (mükellef tipi).
 */
final class EdefterParameters {

    private EdefterParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("EDEFTER_STUCK_JOB_MINUTES", EDEFTER, INTEGER, "30").title("Takılı İş Zaman Aşımı").unit("dakika").range("5", "1440")
            .desc("Çalışıyor durumunda bu süreden uzun kalan e-Defter işi takılı sayılıp Başarısız yapılır.")
            .consumedBy("service.edefter.EdefterJobService").build(),

        of("EDEFTER_SECONDARY_STORAGE_ROOT", EDEFTER, STRING, "").title("e-Defter İkincil Arşiv Dizini").advanced()
            .desc("e-Defter arşivinin ikincil kopyasının yazılacağı kök dizin. Boşsa ikincil kopya oluşturulmaz.")
            .consumedBy("service.edefter.EdefterArchiveService").build(),

        of("EDEFTER_TAXPAYER_TYPE", EDEFTER, ENUM, "CORPORATE").enumOpts("CORPORATE,INDIVIDUAL").title("e-Defter Mükellef Tipi")
            .desc("e-Defter berat yükleme son tarihi hesabında kullanılan mükellef tipi.")
            .consumedBy("service.edefter.EdefterPeriodService").build(),

        // bkz. kullanıcı talebi ("gerçek GİB XSD/Schematron doğrulaması") - gerçek GİB XBRL-GL XSD
        // dosyaları elde edilince buraya (sunucudaki bir dosya yolu) verilir; boşken sistem yalnızca
        // well-formedness (JAXP) kontrolü yapar (bkz. EdefterOutputValidator). Claude/geliştirici bu
        // dosyaları İCAT EDEMEZ - gerçek GİB teknik kılavuzundan temin edilmesi gerekir.
        of("EDEFTER_XSD_JOURNAL_PATH", EDEFTER, STRING, "").title("e-Defter Yevmiye XSD Dosya Yolu").advanced()
            .desc("Gerçek GİB XBRL-GL Yevmiye Defteri XSD dosyasının sunucudaki tam yolu. Boşsa yalnızca "
                    + "well-formedness (biçimsel geçerlilik) kontrol edilir, gerçek şema doğrulaması YAPILMAZ.")
            .consumedBy("service.edefter.EdefterOutputValidator").build(),

        of("EDEFTER_XSD_GENERAL_LEDGER_PATH", EDEFTER, STRING, "").title("e-Defter Kebir XSD Dosya Yolu").advanced()
            .desc("Gerçek GİB XBRL-GL Defter-i Kebir XSD dosyasının sunucudaki tam yolu. Boşsa yalnızca "
                    + "well-formedness (biçimsel geçerlilik) kontrol edilir, gerçek şema doğrulaması YAPILMAZ.")
            .consumedBy("service.edefter.EdefterOutputValidator").build()
    );
}
