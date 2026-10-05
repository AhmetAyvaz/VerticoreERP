package com.serp.service.shipping;

import com.serp.service.integration.IntegrationContext;
import java.math.BigDecimal;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.2 - Faz S / S6c. Kargo firması sözleşmesi. Her firma (MNG, Yurtiçi, Aras...) bir Spring bileşeni olarak bunu uygular; vitrin sevkiyat akışı
 * (otomatik gönderi, etiket, takip senkronu) firmadan bağımsızdır. Kimlik bilgileri Entegrasyon Merkezi'nden ({@link IntegrationContext}) gelir; koda gömülmez.
 */
public interface CarrierProvider {

    record ShipmentRequest(String orderNo, String receiverName, String phone, String address, String city, String district, BigDecimal desi, BigDecimal codAmount, String content) {}

    /** {@code labelType}: PDF | ZPL | null; {@code labelBase64}: etiket içeriği (varsa). */
    record ShipmentResult(String trackingNo, String trackingUrl, String labelBase64, String labelType) {}

    /** {@code status}: SHIPPED | DELIVERED | RETURNED. */
    record TrackingResult(String status, String detail) {}

    /** Entegrasyon Merkezi sağlayıcı kodu (örn. MNG). */
    String code();

    String displayName();

    ShipmentResult createShipment(IntegrationContext ctx, ShipmentRequest request);

    TrackingResult track(IntegrationContext ctx, String trackingNo);
}
