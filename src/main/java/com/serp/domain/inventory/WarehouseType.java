package com.serp.domain.inventory;

/** bkz. PROGRESS.md madde 40 - FIXED/VEHICLE kodlari (Vehicle/van-sales
 * akislari bu degerlere bagimli) DEGISMEDI; TRANSIT/SCRAP/CONSIGNMENT yeni
 * degerler olarak eklendi (UI etiketleri: FIXED="Ana Depo / Merkez Depo",
 * VEHICLE="Saha / Arac Deposu", TRANSIT="Transit/Sevk Deposu",
 * SCRAP="Hurda/Zayi Deposu", CONSIGNMENT="Konsinye Deposu"). */
public enum WarehouseType {
    FIXED,
    VEHICLE,
    TRANSIT,
    SCRAP,
    CONSIGNMENT
}
