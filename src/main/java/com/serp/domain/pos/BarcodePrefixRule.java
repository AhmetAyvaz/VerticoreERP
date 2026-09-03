package com.serp.domain.pos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 ([TC-POS-002]) - ağırlıklı barkod (embedded weight/price). Market
 * terazisinden çıkan 28/29 ile başlayan EAN-13 barkodunda ürün kodu + ağırlık/fiyat gömülüdür.
 */
@Entity
@Table(name = "barcode_prefix_rules")
@Getter
@Setter
@NoArgsConstructor
public class BarcodePrefixRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 4)
    private String prefix;

    /** EMBEDDED_WEIGHT | EMBEDDED_PRICE */
    @Column(nullable = false, length = 20)
    private String format;

    @Column(name = "product_code_start", nullable = false)
    private Integer productCodeStart = 1;

    @Column(name = "product_code_len", nullable = false)
    private Integer productCodeLen = 6;

    @Column(name = "value_start", nullable = false)
    private Integer valueStart = 7;

    @Column(name = "value_len", nullable = false)
    private Integer valueLen = 5;

    @Column(name = "value_decimals", nullable = false)
    private Integer valueDecimals = 3;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
