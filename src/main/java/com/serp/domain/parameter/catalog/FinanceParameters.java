package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.FINANCE;

import java.util.List;

/** bkz. test.md FP-01 - FINANCE modülü parametre kataloğu. */
final class FinanceParameters {

    private FinanceParameters() {}

    private static final String DELETE_ACTION = "BLOCK,WARN_AND_ALLOW,ALLOW";

    static final List<ParameterDefinition> LIST = List.of(
        of("FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION", FINANCE, ENUM, "WARN_AND_ALLOW").enumOpts(DELETE_ACTION)
            .title("Geçmişi Olan Hesap Silinmek İstendiğinde")
            .desc("Tahsilat/ödeme, çek/senet veya iç transfer geçmişi olan bir Kasa/Banka/POS hesabı silinmek istendiğinde davranış.")
            .consumedBy("web.CashBankAccountController").build(),

        of("FIN_CHECK_DUE_REMINDER_DAYS", FINANCE, INTEGER, "5").title("Vade Uyarı Süresi").unit("Gün").range("0", "365")
            .desc("Bir çek/senedin vadesine kaç gün kala hatırlatma/uyarı gösterilsin.")
            .consumedBy("events.webhook.ScheduledWebhookEvents").build(),

        of("FIN_CHECK_NOTE_TRACKING_ENABLED", FINANCE, BOOLEAN, "true").title("Çek/Senet Takibi Aktif mi?")
            .desc("Çek/Senet Listesi menüsü ve takip akışı kullanıma açılsın mı?")
            .consumedBy("web.CheckNoteController", "service.PresetWizardService").build(),

        of("FIN_ENABLE_INTERNAL_TRANSFER", FINANCE, BOOLEAN, "true").title("Kasa/Banka İç Transfer (Virman) Aktif mi?")
            .desc("Virman modülü Tahsilat/Ödeme Girişi ekranında bir seçenek olarak sunulsun mu?")
            .consumedBy("service.InternalTransferService").build(),

        of("FIN_MATCH_INVOICE_MANDATORY", FINANCE, BOOLEAN, "false").title("Fatura Eşleştirme Zorunlu mu?")
            .desc("Bir tahsilat/ödeme kaydedilirken ilgili faturaya eşleştirilmesi zorunlu olsun mu?")
            .consumedBy("web.PaymentController").build()
    );
}
