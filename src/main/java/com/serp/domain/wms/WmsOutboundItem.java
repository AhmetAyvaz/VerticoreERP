package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi kalemi. */
@Entity
@Table(name = "wms_outbound_items")
@Getter
@Setter
@NoArgsConstructor
public class WmsOutboundItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "header_id", nullable = false)
    private WmsOutboundHeader header;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "expected_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal expectedQty = BigDecimal.ZERO;

    @Column(name = "shipped_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal shippedQty = BigDecimal.ZERO;

    @Column(length = 20)
    private String unit;

    /** bkz. PROGRESS madde 168 - canlı bulgu: kullanıcı önceden Lot No belirttiyse (opsiyonel,
     * boşsa {@link WmsOutboundService#dispatch} FEFO uygular) buraya taşınır; sevk tamamlanınca
     * fiilen TÜKETİLEN ilk lotun bilgisiyle üzerine yazılır (İrsaliye/Fatura kalemleriyle AYNI
     * "ilk tüketilen lot" basitleştirmesi - çoklu lot bölünmesi burada da izlenmez). */
    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "serial_no", length = 60)
    private String serialNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    /** bkz. PROGRESS madde 196 - {@code DeliveryNoteItem.sourceOrderItemId} ile AYNI: bu kalem bir
     * Satış Siparişi kalemine bağlıysa (WmsAutoDraftListener taslağı doğururken kaynak İrsaliye
     * kaleminden taşır), fiili sevkiyat ({@link WmsOutboundService#dispatch}) anında sipariş
     * rezervasyonunu/dispatched_quantity'sini GERÇEK fiziksel harekete göre günceller (İrsaliye
     * onayında DEĞİL - staging açık depoda ikisi farklı anlardır). */
    @Column(name = "source_order_item_id")
    private Long sourceOrderItemId;

    @Column(name = "picked_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal pickedQty = BigDecimal.ZERO;

    @Column(name = "packed_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal packedQty = BigDecimal.ZERO;
}
