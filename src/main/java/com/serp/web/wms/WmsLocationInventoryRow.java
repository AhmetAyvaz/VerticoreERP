package com.serp.web.wms;

import java.math.BigDecimal;

/** bkz. PROGRESS madde 141 FAZ 5 - Lokasyon Stok Raporu satırı (lokasyon × ürün bakiyesi). */
public record WmsLocationInventoryRow(
        Long warehouseId, String warehouseName, Long locationId, String locationCode, String locationType,
        Long productId, String productName, String unit, BigDecimal quantity) {}
