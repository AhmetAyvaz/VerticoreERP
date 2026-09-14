package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "stock_transfer_items")
@Getter
@Setter
@NoArgsConstructor
public class StockTransferItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_transfer_id")
    private StockTransfer stockTransfer;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    /** bkz. StockTransfer sınıf yorumu / GÖREV bölüm 3.5 "Maliyet Eşitliği" - çıkış VE giriş
     * hareketine yazılan unit_cost BİREBİR bu değerden türer. */
    @Column(name = "unit_cost", precision = 18, scale = 2)
    private BigDecimal unitCost;

    /** bkz. PROGRESS madde 190 - canlı bulgu: lot takipli üründe transferde GERÇEKTEN taşınan
     * parti (kullanıcı belirttiyse onunla, yoksa FEFO ile seçilen) - iptalde AYNI partiyi geri
     * almak için burada saklanır (StockVoucherService'in TRANSFER'daki AYNI deseni, madde 188). */
    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;
}
