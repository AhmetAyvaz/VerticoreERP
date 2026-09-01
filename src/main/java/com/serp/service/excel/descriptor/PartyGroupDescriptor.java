package com.serp.service.excel.descriptor;

import com.serp.domain.common.PartyType;
import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.service.excel.ExcelLookups;
import com.serp.web.dto.PartyGroupDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - Müşteri/Tedarikçi Grup Listesi (tek `party_groups` tablosu,
 * `PartyType` ile ayrılır). 2 bean olarak kaydedilir (bkz. ExcelDescriptorConfig).
 */
public class PartyGroupDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final String key;
    private final String sheetName;
    private final PartyType type;
    private final Supplier<List<PartyGroupDto>> lister;
    private final Consumer<PartyGroupDto> creator;
    private final ExcelLookups lookups;

    public PartyGroupDescriptor(String key, String sheetName, PartyType type,
            Supplier<List<PartyGroupDto>> lister, Consumer<PartyGroupDto> creator, ExcelLookups lookups) {
        this.key = key;
        this.sheetName = sheetName;
        this.type = type;
        this.lister = lister;
        this.creator = creator;
        this.lookups = lookups;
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
        return 30;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(ExcelColumn.req("Grup Adı"), ExcelColumn.opt("Üst Grup (isim)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (PartyGroupDto d : lister.get()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Grup Adı", str(d.getName()));
            r.put("Üst Grup (isim)", str(d.getParentName()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        PartyGroupDto dto = new PartyGroupDto();
        dto.setName(s(row, "Grup Adı"));
        dto.setParentId(lookups.partyGroupId(companyId, type, s(row, "Üst Grup (isim)")));
        creator.accept(dto);
    }
}
