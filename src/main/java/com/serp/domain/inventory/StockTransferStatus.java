package com.serp.domain.inventory;

/** bkz. "DEPO TRANSFER FİŞİ MİMARİSİ..." master promptu bölüm 4/6 - transfer, ekranda ayrı bir
 * onay adımı olmadan oluşturulduğu AN işlenir (COMPLETED); {@code cancel()} ile CANCELLED'a
 * geçer (bağlı 2 stock_movements kaydı ters kayıtla geri alınır, depoların bakiyeleri
 * eski haline döner). */
public enum StockTransferStatus {
    COMPLETED,
    CANCELLED
}
