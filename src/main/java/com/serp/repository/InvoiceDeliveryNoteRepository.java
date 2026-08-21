package com.serp.repository;

import com.serp.domain.deliverynote.InvoiceDeliveryNote;
import com.serp.domain.deliverynote.InvoiceDeliveryNoteId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceDeliveryNoteRepository extends JpaRepository<InvoiceDeliveryNote, InvoiceDeliveryNoteId> {

    List<InvoiceDeliveryNote> findByIdInvoiceId(Long invoiceId);

    /** bkz. GÖREV bölüm 3 (madde 48) - İrsaliye Detayı'ndaki "Bağlı Fatura" cross-navigation
     * linki için TERS yönde arama (bir irsaliyeden hangi faturaya dönüştürüldüğünü bulur). */
    List<InvoiceDeliveryNote> findByIdDeliveryNoteId(Long deliveryNoteId);
}
