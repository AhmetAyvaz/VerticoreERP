package com.serp.repository;

import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote;
import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNoteId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseInvoiceDeliveryNoteRepository
        extends JpaRepository<PurchaseInvoiceDeliveryNote, PurchaseInvoiceDeliveryNoteId> {

    List<PurchaseInvoiceDeliveryNote> findByIdPurchaseInvoiceId(Long purchaseInvoiceId);

    /** bkz. GÖREV bölüm 3 (madde 48) - bkz. InvoiceDeliveryNoteRepository.findByIdDeliveryNoteId ile AYNI. */
    List<PurchaseInvoiceDeliveryNote> findByIdDeliveryNoteId(Long deliveryNoteId);
}
