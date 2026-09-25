package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Koli: sevkiyatın toplanmış kalemlerinin paketlendiği birim; {@code packageNo} etiket/barkod numarasıdır. */
@Entity
@Table(name = "wms_packages")
@Getter
@Setter
@NoArgsConstructor
public class WmsPackage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "outbound_id", nullable = false)
    private Long outboundId;

    @Column(name = "package_no", nullable = false, length = 60)
    private String packageNo;

    @Column(name = "weight_kg", precision = 12, scale = 3)
    private BigDecimal weightKg;

    @Column(length = 200)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "package_id", nullable = false)
    private List<WmsPackageItem> items = new ArrayList<>();
}
