package com.serp.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 sonrası UX denetimi - {@code VatRateAccountRouter}/{@code
 * SpecialTaxAccountRouter} gibi router'lar bir hesap eşleştirmesi TANIMLI DEĞİLSE ya da hesap
 * planında YOKSA sessizce formül-tabanlı bir hesaba (ör. {@code 600.01}) düşüyordu - fiş yine
 * dengeli/geçerli üretiliyordu ama kullanıcı bunu YALNIZCA backend log'unda görebiliyordu, UI'da
 * hiçbir iz kalmıyordu.
 *
 * <p>Bu ThreadLocal koleksiyoncu, TEK bir istek (bir {@code resolve()} çağrısı) sırasında
 * toplanan bu tür uyarıları taşır - {@code JournalPostingService} bunları drain edip oluşturduğu
 * fişin açıklamasına ekler, böylece ~20 çağıran servisin (SalesInvoiceService, PaymentController,
 * StockVoucherService vb.) HİÇBİRİNİN kodu değişmeden uyarı, fişin kendisinde KALICI ve
 * görünür hale gelir (bir toast'tan farklı olarak sonradan Yevmiye Defteri'nde de okunabilir).
 */
public final class PostingWarningCollector {

    private static final ThreadLocal<List<String>> WARNINGS = ThreadLocal.withInitial(ArrayList::new);

    private PostingWarningCollector() {}

    public static void add(String message) {
        WARNINGS.get().add(message);
    }

    /** Toplanan uyarıları döner VE thread-local durumu temizler (thread-pool'da bir sonraki
     * isteğe SIZMASIN diye - {@code remove()}, sadece boşaltma DEĞİL). */
    public static List<String> drainAndClear() {
        List<String> collected = List.copyOf(WARNINGS.get());
        WARNINGS.remove();
        return collected;
    }
}
