package com.serp.web.wms;

/** bkz. PROGRESS madde 141 FAZ 5 - Depo Doluluk Raporu satırı. */
public record WmsCapacityReportRow(
        Long warehouseId, String warehouseName, int totalLocations, int occupiedLocations, double occupancyPct) {}
