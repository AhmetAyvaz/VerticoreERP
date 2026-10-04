package com.serp.domain.storefront;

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

/** bkz. Faz S / S2c - içerik sayfası. Zorunlu (hukuki) sayfalar vitrin açılırken oluşturulur, silinemez; gövde düz metindir. */
@Entity
@Table(name = "storefront_pages")
@Getter
@Setter
@NoArgsConstructor
public class StorefrontPage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "storefront_id", nullable = false)
    private Long storefrontId;

    @Column(name = "page_type", nullable = false, length = 30)
    private String pageType;

    @Column(nullable = false, length = 100)
    private String slug;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String body;

    @Column(name = "is_published", nullable = false)
    private Boolean isPublished = false;

    @Column(name = "show_in_footer", nullable = false)
    private Boolean showInFooter = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "is_required", nullable = false)
    private Boolean isRequired = false;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
