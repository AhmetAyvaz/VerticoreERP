package com.serp.service;

import com.serp.web.dto.BulkActionFailureDto;
import com.serp.web.dto.BulkActionResultDto;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * İrsaliye Listesi "Toplu İşlemler". {@link BulkInvoiceActionsService#runPerId} ile AYNI
 * ilke: her kayıt bağımsız denenir, biri başarısız olursa diğerleri etkilenmez. */
@Service
public class BulkDeliveryNoteActionsService {

    private final DeliveryNoteService deliveryNoteService;

    public BulkDeliveryNoteActionsService(DeliveryNoteService deliveryNoteService) {
        this.deliveryNoteService = deliveryNoteService;
    }

    private BulkActionResultDto runPerId(List<Long> ids, Function<Long, Object> action) {
        List<Long> succeeded = new ArrayList<>();
        List<BulkActionFailureDto> failed = new ArrayList<>();
        for (Long id : ids) {
            try {
                action.apply(id);
                succeeded.add(id);
            } catch (Exception e) {
                failed.add(new BulkActionFailureDto(id, e.getMessage()));
            }
        }
        return new BulkActionResultDto(succeeded, failed);
    }

    /** bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1 - "Toplu İrsaliye
     * Onaylama" artık TASLAK->GONDERIME_HAZIR'ı TEK adımda yapan {@link
     * DeliveryNoteService#submitForApproval}i çağırır (eski ayrı "Onaya Gönder"+"Onayla" iki
     * adımı BİRLEŞTİRİLDİ) - state machine guard'ı (bkz. WorkflowEngine, DELIVERY_NOTE) zaten uygun
     * olmayan kayıtları kendiliğinden 400 ile reddeder, burada AYRICA tekrarlanmaz. */
    public BulkActionResultDto bulkApprove(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::submitForApproval);
    }

    /** bkz. sınıf yorumu - "Toplu GİB'e Gönder" artık SENKRON sonucu (KESINLESTI/REDDEDILDI)
     * DA üretir (eski ayrı "Toplu GİB Durum Sorgulama" aksiyonu bu yüzden TAMAMEN KALDIRILDI -
     * bkz. DeliveryNoteService#sendToGib, artık ayrı bir "bekleyen" ara-durum YOK). */
    public BulkActionResultDto bulkSendToGib(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::sendToGib);
    }

    public BulkActionResultDto bulkCancel(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::cancel);
    }
}
