package com.serp.domain.accounting;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 - Otomatik Yevmiye Kuralları motoru bugüne kadar
 * yalnızca OLAY TİPİNE göre (satış/alış/iade) sabit bir hesap kullanıyordu; bu tablo belirli bir
 * CARİ veya CARİ GRUBU için o sabit hesabın (120.01/320.01) yerine geçecek bir ÖZEL hesap kodu
 * tanımlar. {@code dimension_value_id} bilinçli olarak FK DEĞİL - {@link
 * com.serp.domain.common.PartyGroup}/PartyAddress ile AYNI polimorfik desen (customer.id/
 * supplier.id/party_groups.id aynı id uzayını paylaşabileceğinden, {@code party_type} +
 * {@code dimension_type} ikilisiyle ayırt edilir). Çözümleme: {@link
 * com.serp.service.AccountMappingResolverService}, kullanan token'lar: {@code
 * com.serp.engine.token.CustomerOverrideAccountTokenStrategy}/{@code
 * SupplierOverrideAccountTokenStrategy}.
 */
@Entity
@Table(name = "account_mapping_rules")
@Getter
@Setter
@NoArgsConstructor
public class AccountMappingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 20)
    private PartyType partyType;

    @Enumerated(EnumType.STRING)
    @Column(name = "dimension_type", nullable = false, length = 30)
    private AccountMappingDimensionType dimensionType;

    @Column(name = "dimension_value_id", nullable = false)
    private Long dimensionValueId;

    @Column(name = "target_account_code", nullable = false, length = 20)
    private String targetAccountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
