package com.serp.domain.integration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Bir şirketin entegratörden (Uyumsoft) sorgulanan e-Fatura kontör bilgisi; her yenilemede yeni satır eklenir (kullanım grafiği için). */
@Entity
@Table(name = "company_einvoice_credit_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class CompanyEinvoiceCreditSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 30)
    private String provider;

    /** Kalan kontör (birden çok ürün varsa toplamı). */
    private Integer credits;

    @Column(name = "last_bought_quantity")
    private Integer lastBoughtQuantity;

    @Column(name = "contract_end")
    private LocalDate contractEnd;

    @Column(name = "is_prepaid")
    private Boolean isPrepaid;

    @Column(name = "need_to_buy")
    private Boolean needToBuy;

    /** Ürün bazlı döküm: "Ürün:kalan; ..." */
    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "captured_at", nullable = false)
    private LocalDateTime capturedAt = LocalDateTime.now();
}
