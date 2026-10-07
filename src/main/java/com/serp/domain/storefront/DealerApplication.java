package com.serp.domain.storefront;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Faz S / S3b - B2B bayi başvurusu. Onayda ERP'de cari açılır (aynı VKN varsa mevcut cariye bağlanır) ve yönetici hesabı davet edilir. */
@Entity
@Table(name = "dealer_applications")
@Getter
@Setter
@NoArgsConstructor
public class DealerApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "storefront_id", nullable = false)
    private Long storefrontId;

    /** SUBMITTED | APPROVED | REJECTED. */
    @Column(nullable = false, length = 10)
    private String status = "SUBMITTED";

    @Column(name = "company_name", nullable = false, length = 200)
    private String companyName;

    @Column(name = "tax_number", nullable = false, length = 11)
    private String taxNumber;

    @Column(name = "tax_office", length = 100)
    private String taxOffice;

    @Column(length = 500)
    private String address;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String district;

    @Column(length = 30)
    private String phone;

    @Column(name = "contact_name", nullable = false, length = 150)
    private String contactName;

    @Column(name = "contact_email", nullable = false, length = 254)
    private String contactEmail;

    @Column(name = "contact_phone", length = 30)
    private String contactPhone;

    @Column(name = "bank_reference", length = 1000)
    private String bankReference;

    @Column(name = "trade_reference", length = 1000)
    private String tradeReference;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "linked_existing_customer", nullable = false)
    private Boolean linkedExistingCustomer = false;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /** KVKK aydınlatma metni onayı: zaman, metnin sürümü (SHA-256) ve istemci IP'si. */
    @Column(name = "kvkk_accepted_at")
    private LocalDateTime kvkkAcceptedAt;

    @Column(name = "kvkk_text_hash", length = 64)
    private String kvkkTextHash;

    @Column(name = "kvkk_ip", length = 45)
    private String kvkkIp;

    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;
}
