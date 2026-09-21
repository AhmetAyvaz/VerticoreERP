package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). Ürün
 * formundaki serbest-metin birim kodu girişlerinin (Alternatif Birimler tablosu, eski sabit
 * İkincil Birim listesi) yerini alan merkezi katalog. Yapısal desen {@link ProductType} ile AYNI.
 */
@Entity
@Table(name = "units")
@Getter
@Setter
@NoArgsConstructor
public class Unit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** Kullanıcının gördüğü Birim Kodu (BR-0001, Numaratör Yönetimi'nden). Otomatik üretilir, değişmez. */
    @Column(name = "unit_no", nullable = false, length = 50, updatable = false)
    private String unitNo;

    /** Teknik bağlantı anahtarı: ürün/fatura/irsaliye kayıtları bunu saklar (Aşama 2'de unit_id'ye geçilecek).
     * Eski birimlerde ADET/KG..., yeni birimlerde Birim Kodu (BR-0001). Ekranda GÖSTERİLMEZ. */
    @Column(nullable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    /** GİB Birim Kodu (UN/ECE Rec 20: C62, KGM...) - e-Fatura XML'ine doğrudan yazılır; şirkette benzersiz. */
    @Column(name = "gib_code", length = 10)
    private String gibCode;

    /** Görünüm sembolü (ad., kg, m²...). */
    @Column(length = 20)
    private String symbol;

    /** Seed edilen baseline birimler (ADET/KG/KOLI vb.) silinemez, yalnızca pasife alınabilir. */
    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
