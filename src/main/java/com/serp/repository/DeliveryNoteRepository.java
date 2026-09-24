package com.serp.repository;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryNoteRepository extends JpaRepository<DeliveryNote, Long> {
    /** Tedarikçinin irsaliye numarasıyla açık (faturalanmamış) gelen irsaliyeyi bulur (e-fatura XML'indeki irsaliye referansı için). */
    java.util.List<DeliveryNote> findByCompanyIdAndDirectionAndPartyIdAndDeliveryNoteNumberAndStatusAndIsDeletedFalse(
            Long companyId, com.serp.domain.common.Direction direction, Long partyId, String deliveryNoteNumber, DeliveryNoteStatus status);

    java.util.List<DeliveryNote> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    List<DeliveryNote> findByPartyIdAndDirectionAndStatusAndDeliveryDateBefore(
            Long partyId, Direction direction, DeliveryNoteStatus status, LocalDate date);

    List<DeliveryNote> findByCompanyIdAndStatusAndDeliveryDateBefore(Long companyId, DeliveryNoteStatus status, LocalDate date);

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) - dönem sonu toplu faturalama. */
    List<DeliveryNote> findByCompanyIdAndDirectionAndStatusAndIsDeletedFalseAndDeliveryDateBetween(
            Long companyId, Direction direction, DeliveryNoteStatus status, LocalDate from, LocalDate to);

    /** bkz. InvoiceRepository#findByEfaturaUuid ile AYNI (E-Dönüşüm master promptu bölüm 4). */
    java.util.Optional<DeliveryNote> findByEttn(String ettn);

    /** bkz. PROGRESS madde 162 FAZ 1 - {@code SalesOrderRepository#findOrderIdsByItemIds} ile AYNI
     * desen: Fatura kalemindeki {@code sourceDeliveryNoteItemId}'lerden kaynak irsaliyelerin
     * id'lerini çözer ({@code DeliveryNoteInvoiceLinkService}). */
    @Query("SELECT DISTINCT i.deliveryNote.id FROM DeliveryNoteItem i WHERE i.id IN :itemIds")
    List<Long> findDeliveryNoteIdsByItemIds(@Param("itemIds") List<Long> itemIds);
}
