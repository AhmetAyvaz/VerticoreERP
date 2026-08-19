package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.engine.PostingContext;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CreditNoteRepository;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satis/alis iadesi onay akisi (bkz. serp-spec.md SS1.13, SS2.8 ve SS15
 * madde 4d): stok hareketi (IADE_GIRIS/IADE_CIKIS) + otomatik yevmiye
 * kaydi. Bu servis yalnizca SALES_RETURN_DOCUMENT_MODE / PURCH_RETURN_
 * DOCUMENT_MODE = CREDIT_NOTE iken kullanilir; NEGATIVE_INVOICE modunda
 * iade ayri bir belge uretmez, mevcut Sales/PurchaseInvoiceService.approve()
 * negatif miktar/tutarla tekrar calisarak dogal bir ters kayit olusturur
 * (bkz. SS9.3 "Not").
 */
@Service
public class ReturnService {

    private final CreditNoteRepository creditNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final DomainEventDispatcher domainEventDispatcher;

    public ReturnService(
            CreditNoteRepository creditNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            DomainEventDispatcher domainEventDispatcher) {
        this.creditNoteRepository = creditNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.domainEventDispatcher = domainEventDispatcher;
    }

    @Transactional
    public CreditNote approve(Long creditNoteId, Long approvedByUserId) {
        CreditNote creditNote = creditNoteRepository
                .findById(creditNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Iade belgesi bulunamadi: id=" + creditNoteId));
        if (creditNote.getStatus() != DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki iade onaylanabilir: id=" + creditNoteId);
        }

        StockMovementType movementType =
                creditNote.getDirection() == Direction.SALES ? StockMovementType.IADE_GIRIS : StockMovementType.IADE_CIKIS;
        for (CreditNoteItem item : creditNote.getItems()) {
            if (creditNote.getDirection() == Direction.SALES) {
                stockMovementService.recordIn(
                        creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                        creditNote.getId(), item.getQuantity(), item.getUnitPrice());
            } else {
                stockMovementService.recordOut(
                        creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                        creditNote.getId(), item.getQuantity(), item.getUnitPrice());
            }
        }

        creditNote.setStatus(DocumentStatus.APPROVED);
        creditNoteRepository.save(creditNote);

        PostingEventType eventType = creditNote.getDirection() == Direction.SALES
                ? PostingEventType.SALES_RETURN_APPROVED
                : PostingEventType.PURCHASE_RETURN_APPROVED;

        PostingContext context = PostingContext.builder()
                .companyId(creditNote.getCompanyId())
                .eventType(eventType)
                .sourceDocumentId(creditNote.getId())
                .netTotal(creditNote.getNetTotal())
                .vatTotal(creditNote.getVatTotal())
                .grandTotal(creditNote.getGrandTotal())
                .entryDate(creditNote.getCreditNoteDate())
                .createdBy(approvedByUserId)
                .description("Iade No: " + creditNote.getCreditNoteNumber())
                .build();
        journalPostingService.post(context);

        domainEventDispatcher.publish(DomainEvent.of(
                DomainEventType.RETURN_APPROVED,
                creditNote.getCompanyId(),
                Map.of(
                        "creditNoteId", creditNote.getId(),
                        "creditNoteNumber", creditNote.getCreditNoteNumber(),
                        "direction", creditNote.getDirection().name(),
                        "grandTotal", creditNote.getGrandTotal())));

        return creditNote;
    }
}
