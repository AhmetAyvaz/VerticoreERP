package com.serp.service.marketplace;

import com.serp.service.integration.IntegrationContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10a. Pazaryeri sağlayıcı sözleşmesi. Her gerçek sağlayıcı (Trendyol, Hepsiburada, N11...) bir Spring bileşeni olarak bunu uygular;
 * çerçeve (kuyruk, yeniden deneme, oran sınırı, sipariş içe aktarma) sağlayıcıdan bağımsızdır. Sağlayıcı yalnız HTTP/format eşlemesini yapar; hata durumunda istisna fırlatır
 * (çerçeve geri çekilmeyle yeniden dener). Kimlik bilgileri {@link IntegrationContext}'ten gelir (koda gömülmez).
 */
public interface MarketplaceProvider {

    record IncomingLine(String externalProductId, BigDecimal quantity, BigDecimal unitNet, BigDecimal vatRate) {}

    /** Pazaryerinden gelen sipariş; {@code commission} pazaryerinin kesintisi (KDV dahil, komisyon=tahsilat hesabı için). */
    record IncomingOrder(String externalRef, String currency, BigDecimal net, BigDecimal vat, BigDecimal shipping, BigDecimal commission, List<IncomingLine> lines) {}

    /** Entegrasyon Merkezi sağlayıcı kodu (örn. TRENDYOL). */
    String code();

    /** Dakikada en fazla kaç çağrı yapılabileceği (sağlayıcının oran sınırı). */
    int callsPerMinute();

    void pushStock(IntegrationContext ctx, String externalId, BigDecimal quantity);

    void pushPrice(IntegrationContext ctx, String externalId, BigDecimal price, String currency);

    List<IncomingOrder> pullOrders(IntegrationContext ctx, LocalDateTime since);
}
