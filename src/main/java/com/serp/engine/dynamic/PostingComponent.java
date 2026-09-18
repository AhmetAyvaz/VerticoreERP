package com.serp.engine.dynamic;

import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - "Bileşen Tabanlı Dinamik Muhasebe Motoru". Yevmiye Otomasyonu'nun
 * (statik `posting_rules` kural şablonu, insan elinden çıkan "hangi olayda kaç satır olsun"
 * kararı) yerini alan yapı taşı: bir belgenin taşıdığı TEK bir muhasebe boyutunu (KDV, ÖTV,
 * tevkifat, cari, ürün/kategori...) temsil eder.
 *
 * <p><b>Tasarım kararı (bkz. plan dosyası "Mimari Karar" bölümü)</b>: her bileşen SAF, BAĞIMSIZ
 * bir fonksiyondur - {@link PostingContext}'i okur, kendi satır(lar)ını üretir, BAŞKA hiçbir
 * bileşenin çıktısını okumaz/değiştirmez (örn. tevkifat bileşeni kendi 360.03 satırını üretir
 * VE karşı taraf bileşeni {@code GRAND_MINUS_WITHHOLDING} tutar bazını kullanarak KENDİ
 * tutarını zaten tevkifat düşülmüş hesaplar - ikisi birbirine dokunmadan, PostingContext'in
 * ZATEN taşıdığı isimlendirilmiş alanları okuyarak doğru sonuca ulaşır). Bu, bileşenler arası
 * sıralama/durum bağımlılığı riskini TAMAMEN ortadan kaldırır - motor sadece "geçerli olan
 * bileşenleri çağır, satırları birleştir" yapar (bkz. {@link DynamicPostingEngine}).
 */
public interface PostingComponent {

    /** Bu bileşenin bu belge için katkısı var mı (tetikleyici alan sıfırdan farklı mı). */
    boolean appliesTo(PostingContext context);

    /** {@link #appliesTo} true ise çağrılır - bu bileşenin ürettiği satır(lar). */
    List<ResolvedPostingLine> contribute(PostingContext context);
}
