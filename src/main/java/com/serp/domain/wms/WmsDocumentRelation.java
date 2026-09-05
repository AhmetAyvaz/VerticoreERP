package com.serp.domain.wms;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS fişini (Kabul/Sevkiyat) mevcut Sipariş/İrsaliye/Fatura belgesine
 * bağlar. {@link com.serp.service.DocumentChainService}'in WMS_INBOUND/WMS_OUTBOUND düğümlerinin
 * "Bağlı Belgeler" kenarları BU tablodan okunur; {@code relatedDocumentType} DocumentChainService
 * sabitleriyle (PURCHASE_ORDER/PURCHASE_INVOICE/SALES_ORDER/SALES_INVOICE/DELIVERY_NOTE) AYNI
 * string'leri kullanır. Tam olarak biri (inbound XOR outbound) dolu olur (bkz. DB CHECK kısıtı). */
@Entity
@Table(name = "wms_document_relations")
@Getter
@Setter
@NoArgsConstructor
public class WmsDocumentRelation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "inbound_id")
    private Long inboundId;

    @Column(name = "outbound_id")
    private Long outboundId;

    @Column(name = "related_document_type", nullable = false, length = 20)
    private String relatedDocumentType;

    @Column(name = "related_document_id", nullable = false)
    private Long relatedDocumentId;
}
