package com.serp.service;

import com.serp.domain.parameter.NumeratorObjectType;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 115 (Numaratör Konsolidasyonu) - Fatura / İrsaliye / Yevmiye / Cari-kod
 * üretimi için TEK KAYNAK (Single Source of Truth): önce Numaratör Yönetimi
 * ({@link NumeratorService} - {@code numerators} tablosu, ATOMİK {@code incrementAndGet}
 * sayacı) denenir; ilgili {@code object_type} için numaratör tanımlı DEĞİLSE ({@link
 * IllegalStateException}) eski {@link DocumentNumberingService} + {@link DocumentSequenceService}
 * (yine atomik) yoluna GRACEFUL olarak düşülür.
 *
 * <p>Yan fayda: eski akışların bir kısmı ({@code SalesInvoiceController} vb.)
 * {@code repository.count() + 1} ile numara üretiyordu (klasik yarış durumu - bkz.
 * {@link DocumentSequenceService} javadoc). Bu sarmalayıcı hem birincil hem de fallback
 * yolda atomik sayaç kullandığından o hatayı da kapatır.
 */
@Service
public class DocumentNumberGenerator {

    private final NumeratorService numeratorService;
    private final DocumentNumberingService documentNumberingService;
    private final DocumentSequenceService documentSequenceService;

    public DocumentNumberGenerator(
            NumeratorService numeratorService,
            DocumentNumberingService documentNumberingService,
            DocumentSequenceService documentSequenceService) {
        this.numeratorService = numeratorService;
        this.documentNumberingService = documentNumberingService;
        this.documentSequenceService = documentSequenceService;
    }

    /**
     * @param companyId         şirket
     * @param type              Numaratör Yönetimi nesne türü
     * @param fallbackFormatKey numaratör tanımlı değilse okunacak eski {@code system_parameters}
     *                          format anahtarı (ör. {@code "ACCT_JOURNAL_NUMBERING_FORMAT"}); null olabilir
     * @param fallbackPrefix    format param da yoksa {@code PREFIX-YIL-000001} için önek
     * @param sequenceKey       fallback yolunda atomik sayaç anahtarı (ör. {@code "SALES_INVOICE"})
     */
    public String generate(
            Long companyId, NumeratorObjectType type, String fallbackFormatKey, String fallbackPrefix, String sequenceKey) {
        // bkz. PROGRESS madde 138 - önce fırlatmadan kontrol: numaratör tanımsızken doğrudan
        // fallback'e düş (çevreleyen transaction'ı "rollback-only" işaretlememek için).
        if (numeratorService.isDefined(companyId, type)) {
            try {
                return numeratorService.generate(companyId, type, null);
            } catch (IllegalStateException numeratorRaceRemoved) {
                // kontrol ile üretim arasında numaratör silindiyse fallback'e düş.
            }
        }
        long sequence = documentSequenceService.next(companyId, sequenceKey);
        return documentNumberingService.generate(companyId, fallbackFormatKey, fallbackPrefix, sequence);
    }
}
