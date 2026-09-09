package com.serp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrderItem;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 1 —
 * Kaynak Belge İzleme kalan-miktar algoritmaları + Short-Close (ağ/Spring YOK).
 */
class SalesChainTrackingF1Test {

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }

    @Test
    void offerItemRemainingOrderQuantity() {
        SalesOfferItem oi = new SalesOfferItem();
        oi.setQuantity(bd("100"));
        oi.setOrderedQuantity(bd("30"));
        assertThat(oi.getRemainingOrderQuantity()).isEqualByComparingTo("70");
        oi.setShortClosed(true);
        assertThat(oi.getRemainingOrderQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void orderItemRemainingDeliveryAndInvoice() {
        SalesOrderItem it = new SalesOrderItem();
        it.setQuantity(bd("100"));
        it.setDispatchedQuantity(bd("70"));
        it.setInvoicedQuantity(bd("40"));
        assertThat(it.getRemainingDeliveryQuantity()).isEqualByComparingTo("30");
        assertThat(it.getRemainingInvoiceQuantity()).isEqualByComparingTo("60");
        it.setShortClosed(true);
        assertThat(it.getRemainingDeliveryQuantity()).isEqualByComparingTo("0");
        assertThat(it.getRemainingInvoiceQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void orderItemRemainingNeverNegative() {
        SalesOrderItem it = new SalesOrderItem();
        it.setQuantity(bd("10"));
        it.setDispatchedQuantity(bd("15")); // fazla sevk (birim çarpanı yuvarlama vb.)
        assertThat(it.getRemainingDeliveryQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void deliveryNoteItemInvoiceableAndRemaining() {
        DeliveryNoteItem dni = new DeliveryNoteItem();
        dni.setQuantity(bd("40"));
        dni.setAcceptedQuantity(bd("38")); // kısmi kabul
        dni.setInvoicedQuantity(bd("20"));
        assertThat(dni.getInvoiceableQuantity()).isEqualByComparingTo("38");
        assertThat(dni.getRemainingInvoiceQuantity()).isEqualByComparingTo("18");
        dni.setInvoiceShortClosed(true);
        assertThat(dni.getRemainingInvoiceQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void deliveryNoteItemInvoiceableFallsBackToQuantity() {
        DeliveryNoteItem dni = new DeliveryNoteItem();
        dni.setQuantity(bd("40"));
        assertThat(dni.getInvoiceableQuantity()).isEqualByComparingTo("40");
        assertThat(dni.getRemainingInvoiceQuantity()).isEqualByComparingTo("40");
    }
}
