package com.serp.service.search;

import java.util.List;
import java.util.Map;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §2 - Faz S / S13. Vitrin arama motoru sözleşmesi. Varsayılan arama PostgreSQL'dedir (bu arayüzün bir uygulaması YOKTUR: katalog SQL yoluna gider);
 * {@code serp.search.engine=typesense} ile {@link TypesenseSearchEngine} etkinleşir. Motor YALNIZ ürün kimliklerini döndürür: fiyat, stok, yayın durumu, bayi görünürlüğü ve kategori/özellik
 * süzgeçleri her zaman ERP'den uygulanır (arama dizini bu kuralların kaynağı değildir; bayiye özel fiyat/gizli ürün kuralları bozulmaz).
 */
public interface StoreSearchEngine {

    /** Aranabilir ürün belgesi: yalnız arama için gereken metin alanları (kişisel veri/fiyat yok). */
    record Doc(long id, String name, String sku, String description) {}

    /** @return sıralı vitrin-ürün kimlikleri (en alakalı önce); en çok {@code limit} */
    List<Long> search(long storefrontId, String query, int limit);

    void upsert(long storefrontId, List<Doc> docs);

    void delete(long storefrontId, List<Long> ids);

    /** Vitrin koleksiyonunu baştan kurar (şema + boş). Tam yeniden indeksleme için. */
    void recreate(long storefrontId);

    /** Basit sağlık bilgisi (ad, bağlı mı). */
    Map<String, Object> status();
}
