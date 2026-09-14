package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi kalemi. */
@Entity
@Table(name = "wms_inbound_items")
@Getter
@Setter
@NoArgsConstructor
public class WmsInboundItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "header_id", nullable = false)
    private WmsInboundHeader header;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "expected_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal expectedQty = BigDecimal.ZERO;

    @Column(name = "accepted_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal acceptedQty = BigDecimal.ZERO;

    @Column(length = 20)
    private String unit;

    /** Lokasyon Yerleştirme (/wms/putaway) tamamlanınca doldurulur; NULL = staging'de bekliyor. */
    @Column(name = "target_location_id")
    private Long targetLocationId;

    /** bkz. PROGRESS madde 168 - canlı bulgu: kaynak İrsaliye/Fatura kaleminden taşınır (biliniyorsa)
     * veya depo görevlisi Mal Kabul ekranında girer; {@link WmsInboundService#complete} bunu
     * {@code StockLotService#receive}'e uygular (eskiden bu alanlar hiç yoktu, lot bilgisi
     * staging'e ertelenen mal kabullerinde tamamen kayboluyordu). */
    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "serial_no", length = 60)
    private String serialNo;

    @Column(name = "production_date")
    private LocalDate productionDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "supplier_batch_ref", length = 60)
    private String supplierBatchRef;

    /** bkz. PROGRESS madde 196 - {@code DeliveryNoteItem.sourceOrderItemId} ile AYNI: bu kalem bir
     * Satın Alma Siparişi kalemine bağlıysa, fiili mal kabul ({@link WmsInboundService#complete})
     * anında sipariş {@code received_quantity}/{@code qty_on_way}'ini GERÇEK fiziksel harekete
     * göre günceller (İrsaliye onayında DEĞİL - staging açık depoda ikisi farklı anlardır). */
    @Column(name = "source_order_item_id")
    private Long sourceOrderItemId;
}
