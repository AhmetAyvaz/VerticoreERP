package com.serp.service.excel;

import java.util.List;
import java.util.Map;

/**
 * bkz. PROGRESS madde 120 bölüm 3/4 - bir varlık türünün Excel şablonu, dışa aktarımı ve içe
 * aktarımını tanımlayan sözleşme. Her implementasyon mevcut REST controller bean'lerini
 * (Customer/Product/MasterData... controller) YENİDEN KULLANIR - yeni create/list mantığı yazılmaz.
 *
 * <p>{@link #dependencyStage()} Şirket Kurulumu wizard'ında sheet'lerin FK-güvenli yükleme
 * sırasını belirler (küçük önce): 10 sistem tanımları, 20 organizasyon, 30 ana varlıklar,
 * 35 kategoriler, 40 cariler, 50 ürünler.
 */
public interface ExcelEntityDescriptor {

    /** Benzersiz anahtar - `?entity=` parametresi ve frontend `entityKey` prop'u (örn. "CUSTOMERS"). */
    String key();

    /** Şirket Kurulumu master workbook'unda bu varlığın sheet adı (örn. "Müşteriler"). */
    String sheetName();

    /** Kolon tanımları (sıra = Excel sütun sırası). */
    List<ExcelColumn> columns();

    /** Şablona konacak 1-2 açıklayıcı örnek satır (opsiyonel). */
    default List<Map<String, String>> sampleRows() {
        return List.of();
    }

    /** Wizard yükleme sırası. */
    int dependencyStage();

    /** Mevcut kayıtları satır map'i (header -&gt; değer) listesine dönüştürür. */
    List<Map<String, String>> exportRows(Long companyId);

    /** Tek bir satırı içe aktarır; hata durumunda RuntimeException fırlatır (çağıran RowError'a çevirir). */
    void importRow(Long companyId, Long userId, Map<String, String> row);
}
