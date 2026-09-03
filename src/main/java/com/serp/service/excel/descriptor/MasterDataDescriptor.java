package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.MasterDataController;
import com.serp.web.dto.MasterDataItemDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - Vergi Daireleri, Para Birimleri, KDV Oranları, Fatura
 * Senaryoları/Tipleri, Ödeme Tipleri VE HR Departman/Ünvan/Çalışma-Türü/İzin-Türü sayfalarının
 * TAMAMI tek `master_data_items` tablosudur ({@link MasterDataController}, `?category=`). Bu
 * descriptor kategori-parametriktir - 10 bean olarak kaydedilir (bkz. ExcelDescriptorConfig).
 */
public class MasterDataDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private static final ExcelColumn C_CODE = ExcelColumn.opt("Kod");
    private static final ExcelColumn C_NAME = ExcelColumn.req("Ad");
    private static final ExcelColumn C_EXTRA = ExcelColumn.opt("Ek Bilgi");
    private static final ExcelColumn C_ORDER = ExcelColumn.opt("Sıra No");
    private static final ExcelColumn C_ACTIVE = ExcelColumn.opt("Aktif (Evet/Hayır)");

    private final String key;
    private final String category;
    private final String sheetName;
    private final int stage;
    private final MasterDataController controller;

    public MasterDataDescriptor(String key, String category, String sheetName, int stage, MasterDataController controller) {
        this.key = key;
        this.category = category;
        this.sheetName = sheetName;
        this.stage = stage;
        this.controller = controller;
    }

    @Override
    public String key() {
        return key;
    }

    @Override
    public String sheetName() {
        return sheetName;
    }

    @Override
    public int dependencyStage() {
        return stage;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(C_CODE, C_NAME, C_EXTRA, C_ORDER, C_ACTIVE);
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (MasterDataItemDto d : controller.list(category)) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put(C_CODE.header(), str(d.getCode()));
            r.put(C_NAME.header(), str(d.getName()));
            r.put(C_EXTRA.header(), str(d.getExtraText()));
            r.put(C_ORDER.header(), str(d.getDisplayOrder()));
            r.put(C_ACTIVE.header(), yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        MasterDataItemDto dto = new MasterDataItemDto();
        dto.setCategory(category);
        dto.setCode(s(row, C_CODE.header()));
        dto.setName(s(row, C_NAME.header()));
        dto.setExtraText(s(row, C_EXTRA.header()));
        dto.setDisplayOrder(intg(row, C_ORDER.header()));
        Boolean active = bool(row, C_ACTIVE.header());
        dto.setIsActive(active == null ? Boolean.TRUE : active);
        // bkz. PROGRESS madde 130 (test.md BUG-L-002) - idempotent: aynı kod/ad varsa güncelle.
        controller.upsertFromImport(dto);
    }
}
