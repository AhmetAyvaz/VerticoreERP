package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.EDEFTER;

import java.util.List;

/** bkz. test.md FP-01 - EDEFTER modülü parametre kataloğu (e-Defter Ayarları ekranından yönetilir). */
final class EdefterParameters {

    private EdefterParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("EDEFTER_ENVIRONMENT", EDEFTER, ENUM, "TEST").enumOpts("TEST,SANDBOX,PRODUCTION")
            .title("e-Defter Ortamı").desc("e-Defter gönderim ortamı (audit + submission kaydında saklanır).")
            .consumedBy("service.edefter.SubmissionProviderRegistry").build(),

        of("EDEFTER_SECONDARY_STORAGE_ROOT", EDEFTER, STRING, "").title("e-Defter İkincil Arşiv Dizini").advanced()
            .desc("e-Defter arşivinin ikincil kopyasının yazılacağı kök dizin. Boşsa ikincil kopya oluşturulmaz.")
            .consumedBy("service.edefter.EdefterArchiveService").build(),

        of("EDEFTER_SIGN_ENDPOINT", EDEFTER, STRING, "").title("e-Defter İmza Uç Noktası").advanced()
            .desc("INTEGRATOR imza sağlayıcısının HTTP uç noktası. Boşsa imzalama 'yapılandırılmadı' hatası verir.")
            .consumedBy("service.edefter.IntegratorSignerProvider").build(),

        of("EDEFTER_SIGN_PROVIDER", EDEFTER, ENUM, "NOT_CONFIGURED").enumOpts("NOT_CONFIGURED,INTEGRATOR")
            .title("e-Defter İmza Sağlayıcı")
            .desc("e-Defter berat imzalama sağlayıcısı. NOT_CONFIGURED = imzalama devre dışı.")
            .consumedBy("service.edefter.SignerProviderRegistry").build(),

        of("EDEFTER_SIGN_TIMEOUT_MS", EDEFTER, INTEGER, "20000").title("e-Defter İmza Zaman Aşımı").unit("ms").min("1000").advanced()
            .desc("İmza/zaman damgası HTTP çağrısı zaman aşımı (ms).")
            .consumedBy("service.edefter.IntegratorSignerProvider", "service.edefter.IntegratorSubmissionProvider",
                "service.edefter.EdefterTimestampService").build(),

        of("EDEFTER_STATUS_ENDPOINT", EDEFTER, STRING, "").title("e-Defter Durum Sorgu Uç Noktası").advanced()
            .desc("GİB gönderim durumu sorgu uç noktası.")
            .consumedBy("service.edefter.IntegratorSubmissionProvider").build(),

        of("EDEFTER_SUBMIT_ENDPOINT", EDEFTER, STRING, "").title("e-Defter Gönderim Uç Noktası").advanced()
            .desc("PRIVATE_INTEGRATOR/GIB_DIRECT gönderim uç noktası. Boşsa gönderim 'yapılandırılmadı' hatası verir.")
            .consumedBy("service.edefter.IntegratorSubmissionProvider").build(),

        of("EDEFTER_SUBMIT_MAX_RETRY", EDEFTER, INTEGER, "5").title("e-Defter Maks. Yeniden Deneme").range("0", "20").advanced()
            .desc("Geçici hata durumunda otomatik yeniden deneme sayısı. (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("EDEFTER_SUBMIT_PROVIDER", EDEFTER, ENUM, "NOT_CONFIGURED")
            .enumOpts("NOT_CONFIGURED,MOCK,PRIVATE_INTEGRATOR,GIB_DIRECT").title("e-Defter Gönderim Sağlayıcı")
            .desc("e-Defter berat gönderim sağlayıcısı. NOT_CONFIGURED = gönderim devre dışı.")
            .consumedBy("service.edefter.SubmissionProviderRegistry").build(),

        of("EDEFTER_TAXPAYER_TYPE", EDEFTER, ENUM, "CORPORATE").enumOpts("CORPORATE,INDIVIDUAL").title("e-Defter Mükellef Tipi")
            .desc("e-Defter berat yükleme son tarihi hesabında kullanılan mükellef tipi.")
            .consumedBy("service.edefter.EdefterPeriodService").build(),

        of("EDEFTER_TIMESTAMP_ENDPOINT", EDEFTER, STRING, "").title("e-Defter Zaman Damgası Uç Noktası").advanced()
            .desc("Zaman damgası (TSA) uç noktası - GİB erişilemediğinde. Boşsa zaman damgası akışı devre dışı.")
            .consumedBy("service.edefter.EdefterTimestampService").build(),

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
