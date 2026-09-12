package com.serp.repository;

import com.serp.domain.deliverynote.DeliveryNoteItem;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 162 FAZ 4 - `SalesOrderItemRepository`/`PurchaseOrderItemRepository` ile
 * AYNI amaç: `findAllById` ile toplu (N+1 önleyici) kalem→üst-belge id çözümü (lazy proxy'nin
 * id'si - ek sorgu GEREKMEZ), fatura kalemlerindeki `sourceDeliveryNoteItemId`'den kaynak
 * İrsaliye numarasını çözmek için ("Bağlı Belgeler" rozet etiketi). */
public interface DeliveryNoteItemRepository extends JpaRepository<DeliveryNoteItem, Long> {}
