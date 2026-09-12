package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.service.excel.ExcelLookups;
import com.serp.web.ProductController;
import com.serp.web.dto.ProductBarcodeDto;
import com.serp.web.dto.ProductDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Stok/Ürün Listesi Excel descriptor'ı. */
@Component
public class ProductDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final ProductController controller;
    private final ExcelLookups lookups;

    public ProductDescriptor(ProductController controller, ExcelLookups lookups) {
        this.controller = controller;
        this.lookups = lookups;
    }

    @Override
    public String key() {
        return "PRODUCTS";
    }

    @Override
    public String sheetName() {
        return "Stoklar";
    }

    @Override
    public int dependencyStage() {
        return 50;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.opt("Stok Kodu"),
                ExcelColumn.req("Ürün Adı"),
                ExcelColumn.opt("Ürün Tipi (TICARI_MAL/HAMMADDE/YARI_MAMUL/MAMUL/HIZMET)"),
                ExcelColumn.opt("Birim"),
                ExcelColumn.opt("Kategori (isim)"),
                ExcelColumn.opt("Para Birimi"),
                ExcelColumn.opt("Alış Fiyatı"),
                ExcelColumn.opt("Satış Fiyatı"),
                ExcelColumn.opt("Alış KDV (%)"),
                ExcelColumn.opt("Satış KDV (%)"),
                ExcelColumn.opt("Varsayılan İskonto (%)"),
                ExcelColumn.opt("Kritik Stok"),
                ExcelColumn.opt("Maksimum Stok"),
                ExcelColumn.opt("Varsayılan Depo (isim)"),
                ExcelColumn.opt("İkincil Birim"),
                ExcelColumn.opt("İkincil Birim Katsayı"),
                ExcelColumn.opt("Raf Kodu"),
                ExcelColumn.opt("Birincil Barkod"),
                ExcelColumn.opt("Aktif (Evet/Hayır)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (ProductDto d : controller.list(null, null)) {
            String barcode = d.getPrimaryBarcode();
            if (barcode == null && d.getBarcodes() != null) {
                barcode = d.getBarcodes().stream().filter(b -> Boolean.TRUE.equals(b.getIsPrimary()))
                        .map(ProductBarcodeDto::getBarcode).findFirst()
                        .orElse(d.getBarcodes().stream().map(ProductBarcodeDto::getBarcode).findFirst().orElse(null));
            }
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Stok Kodu", str(d.getStockCode()));
            r.put("Ürün Adı", str(d.getProductName()));
            r.put("Ürün Tipi (TICARI_MAL/HAMMADDE/YARI_MAMUL/MAMUL/HIZMET)", str(d.getProductType()));
            r.put("Birim", str(d.getUnit()));
            r.put("Kategori (isim)", lookups.categoryName(companyId, d.getCategoryId()));
            r.put("Para Birimi", str(d.getCurrency()));
            r.put("Alış Fiyatı", str(d.getPurchasePrice()));
            r.put("Satış Fiyatı", str(d.getSalesPrice()));
            r.put("Alış KDV (%)", str(d.getPurchaseVatRate()));
            r.put("Satış KDV (%)", str(d.getSalesVatRate()));
            r.put("Varsayılan İskonto (%)", str(d.getDefaultDiscountRate()));
            r.put("Kritik Stok", str(d.getCriticalStockLevel()));
            r.put("Maksimum Stok", str(d.getMaxStockLevel()));
            r.put("Varsayılan Depo (isim)", lookups.warehouseName(companyId, d.getDefaultWarehouseId()));
            r.put("İkincil Birim", str(d.getSecondaryUnit()));
            r.put("İkincil Birim Katsayı", str(d.getSecondaryUnitMultiplier()));
            r.put("Raf Kodu", str(d.getShelfLocationCode()));
            r.put("Birincil Barkod", str(barcode));
            r.put("Aktif (Evet/Hayır)", yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        ProductDto dto = new ProductDto();
        dto.setStockCode(s(row, "Stok Kodu"));
        dto.setProductName(s(row, "Ürün Adı"));
        dto.setProductType(s(row, "Ürün Tipi (TICARI_MAL/HAMMADDE/YARI_MAMUL/MAMUL/HIZMET)"));
        dto.setUnit(s(row, "Birim"));
        dto.setCategoryId(lookups.categoryId(companyId, s(row, "Kategori (isim)")));
        dto.setCurrency(s(row, "Para Birimi"));
        dto.setPurchasePrice(dec(row, "Alış Fiyatı"));
        dto.setSalesPrice(dec(row, "Satış Fiyatı"));
        dto.setPurchaseVatRate(dec(row, "Alış KDV (%)"));
        dto.setSalesVatRate(dec(row, "Satış KDV (%)"));
        dto.setDefaultDiscountRate(dec(row, "Varsayılan İskonto (%)"));
        dto.setCriticalStockLevel(dec(row, "Kritik Stok"));
        dto.setMaxStockLevel(dec(row, "Maksimum Stok"));
        dto.setDefaultWarehouseId(lookups.warehouseId(companyId, s(row, "Varsayılan Depo (isim)")));
        dto.setSecondaryUnit(s(row, "İkincil Birim"));
        dto.setSecondaryUnitMultiplier(dec(row, "İkincil Birim Katsayı"));
        dto.setShelfLocationCode(s(row, "Raf Kodu"));
        String barcode = s(row, "Birincil Barkod");
        if (barcode != null) {
            ProductBarcodeDto b = new ProductBarcodeDto();
            b.setBarcode(barcode);
            b.setIsPrimary(true);
            dto.setBarcodes(List.of(b));
        }
        controller.create(dto);
    }
}
