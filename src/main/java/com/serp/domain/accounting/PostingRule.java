package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "posting_rules")
@Getter
@Setter
@NoArgsConstructor
public class PostingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** bkz. "YEVMİYE OTOMASYONU MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)" master promptu
     * bölüm 1/3 (V54 migration) - Faz 1'in salt-okunur görünümünde kural adı YOKTU (kart
     * başlığında ham `event_type` gösteriliyordu); artık kullanıcı tarafından girilen,
     * zorunlu bir isim. */
    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 50)
    private PostingEventType eventType;

    /** Raw JSON text, e.g. {"all":[{"field":"payment_type","operator":"EQUALS","value":"CREDIT"}]} */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "condition_json")
    private String conditionJson;

    @Column(nullable = false)
    private Integer priority = 0;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "postingRule", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineOrder ASC")
    private List<PostingRuleLine> lines = new ArrayList<>();
}
