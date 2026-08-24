package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.web.dto.BulkActionFailureDto;
import com.serp.web.dto.BulkActionResultDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * İrsaliye Listesi "Toplu İşlemler". {@link BulkInvoiceActionsService#runPerId} ile AYNI
 * ilke: her kayıt bağımsız denenir, biri başarısız olursa diğerleri etkilenmez. */
@Service
public class BulkDeliveryNoteActionsService {

    private final DeliveryNoteService deliveryNoteService;
    private final DeliveryNoteRepository deliveryNoteRepository;

    public BulkDeliveryNoteActionsService(DeliveryNoteService deliveryNoteService, DeliveryNoteRepository deliveryNoteRepository) {
        this.deliveryNoteService = deliveryNoteService;
        this.deliveryNoteRepository = deliveryNoteRepository;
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

    /** bkz. GÖREV bölüm 8 - "Toplu İrsaliye Onaylama": yalnızca ONAY_BEKLIYOR durumundaki
     * kayıtlar için anlamlıdır - state machine guard'ı (bkz. DeliveryNoteStateMachine)
     * zaten diğerlerini kendiliğinden 400 ile reddeder, burada AYRICA tekrarlanmaz. */
    public BulkActionResultDto bulkApprove(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::approveInternal);
    }

    public BulkActionResultDto bulkSendToGib(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::sendToGib);
    }

    public BulkActionResultDto bulkCancel(List<Long> ids) {
        return runPerId(ids, deliveryNoteService::cancel);
    }

    /** bkz. GÖREV bölüm 8 - "Toplu GİB Durum Sorgulama": bu ekranda GİB durumu zaten
     * `state` alanının kendisidir (bkz. DeliveryNoteState) - YOLDA_ALICI_ONAYI_BEKLENIYOR
     * durumundaki kayıtlar için gerçek `sorgula()` (ağırlıklı simülasyon sonucu) tetiklenir,
     * diğerleri için mevcut state olduğu gibi raporlanır (sahte bir sorgu UYDURULMAZ). */
    public BulkActionResultDto bulkGibStatusQuery(List<Long> ids) {
        Map<Long, DeliveryNoteState> currentStates = new HashMap<>();
        for (DeliveryNote note : deliveryNoteRepository.findAllById(ids)) {
            currentStates.put(note.getId(), note.getState());
        }
        return runPerId(ids, id -> {
            DeliveryNoteState state = currentStates.get(id);
            if (state == DeliveryNoteState.YOLDA_ALICI_ONAYI_BEKLENIYOR) {
                return deliveryNoteService.sorgula(id);
            }
            return state;
        });
    }
}
