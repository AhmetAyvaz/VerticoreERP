package com.serp.domain.accounting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Şirket başına "rol → hesap kodu" ataması (bkz. {@link AccountRole}). Unique (company_id, role_key). */
@Entity
@Table(name = "accounting_account_roles")
@Getter
@Setter
@NoArgsConstructor
public class AccountRoleAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "role_key", nullable = false, length = 60)
    private String roleKey;

    @Column(name = "account_code", nullable = false, length = 20)
    private String accountCode;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
