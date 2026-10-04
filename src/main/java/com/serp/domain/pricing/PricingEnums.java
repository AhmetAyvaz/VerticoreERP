package com.serp.domain.pricing;

/**
 * bkz. PROGRESS madde 126 - "Pricing & Contract Engine" (spec V2.0 §3).
 * Tüm pricing enum'ları tek dosyada (küçük, iç içe kullanılan sabit kümeler).
 */
public final class PricingEnums {

    private PricingEnums() {}

    /** spec §3.1 price_lists.price_type */
    public enum PriceType {
        SALES,
        PURCHASE
    }

    /** spec §3.1 price_lists.status */
    public enum PriceListStatus {
        DRAFT,
        ACTIVE,
        PASSIVE,
        EXPIRED
    }

    /**
     * spec §3.3 commercial_agreements.party_type.
     *
     * <p>bkz. PROGRESS madde 158 (kullanıcı direktifi) — {@code CUSTOMER}/{@code SUPPLIER} tek bir
     * cariye bağlı klasik anlaşma; {@code CUSTOMER_GROUP}/{@code SUPPLIER_GROUP} ise "Grup Bazlı
     * Anlaşma" — {@code party_id} bir {@code party_groups.id}'dir. Pricing Engine: cariye ait
     * DOĞRUDAN anlaşma yoksa, cari/tedarikçinin bağlı olduğu grubun grup anlaşmasına düşer.
     */
    public enum AgreementPartyType {
        CUSTOMER,
        SUPPLIER,
        CUSTOMER_GROUP,
        SUPPLIER_GROUP
    }

    /**
     * spec §3.3 commercial_agreements.status
     *
     * <pre>
     *   DRAFT            -> PENDING_APPROVAL / CANCELLED
     *   PENDING_APPROVAL -> ACTIVE / DRAFT / CANCELLED
     *   ACTIVE           -> SUSPENDED / EXPIRED / CANCELLED
     *   SUSPENDED        -> ACTIVE / CANCELLED
     *   EXPIRED          -> (terminal, valid_to geçmişte)
     *   CANCELLED        -> (terminal)
     * </pre>
     */
    public enum AgreementStatus {
        DRAFT,
        PENDING_APPROVAL,
        ACTIVE,
        SUSPENDED,
        EXPIRED,
        CANCELLED
    }

    /**
     * spec §3.4 commercial_agreement_rules.scope_type. Çözümleme spesifiklik sırası (spec §4.1):
     * {@code PRODUCT > PRODUCT_GROUP > CATEGORY > ALL_PRODUCTS}.
     * <ul>
     *   <li>{@code CATEGORY}: ürünün kategorisi TAM eşleşir (product.categoryId == scopeId).</li>
     *   <li>{@code PRODUCT_GROUP}: ürünün kategorisi, scopeId kategorisinin ALT AĞACINDA (materialized
     *       path, bkz. Category.path). Daha geniş ama daha az spesifik.</li>
     * </ul>
     */
    public enum RuleScopeType {
        ALL_PRODUCTS,
        CATEGORY,
        PRODUCT_GROUP,
        PRODUCT
    }

    /** spec §3.4 commercial_agreement_rules.rule_type */
    public enum PricingRuleType {
        /** Kapsamdaki ürün için sabit birim fiyat (liste fiyatını EZER). */
        FIXED_PRICE,
        /** Yüzde iskonto (zincire eklenir). */
        DISCOUNT_PERCENT,
        /** Sabit tutar iskonto (birim başına; zincirde tutar olarak düşülür). */
        DISCOUNT_AMOUNT,
        /** Miktar kademesi: min/max quantity aralığında ek yüzde iskonto. */
        QUANTITY_TIER,
        /** bkz. test.md GAP-05 - Miktar kademesi: min/max aralığında SABİT birim fiyat
         * (liste fiyatını EZER; kademeye özgü fiyat - "100+ adet alana 45 TL"). */
        QUANTITY_TIER_PRICE,
        /** Bedelsiz / FOC - birim fiyat 0, min fiyat/marj by-pass (spec §4.4). */
        PROMOTIONAL_FREE,
        /** bkz. Faz S / S1c - FİYAT DEĞİL, ticari kısıt: kapsamdaki ürün için asgari sipariş adedi (value). */
        MIN_QUANTITY,
        /** Faz S / S1c - adet adımı (koli): adet, value'nün katı olmalı. */
        QUANTITY_STEP,
        /** Faz S / S1c - asgari sepet tutarı (value, sözleşme/kural para biriminde); yalnız ALL_PRODUCTS kapsamı. */
        MIN_CART_AMOUNT,
        /** Faz S / S1c - bayiye özel katalog: kapsam bu cariye GÖRÜNÜR. */
        CATALOG_VISIBLE,
        /** Faz S / S1c - bayiye özel katalog: kapsam bu cariye GİZLİ (aynı özgüllükte GİZLİ kazanır). */
        CATALOG_HIDDEN
    }

    /** spec §3.4 commercial_agreement_rules.tier_evaluation_scope */
    public enum TierEvaluationScope {
        /** Kademe, o satırın miktarına göre değerlendirilir. */
        LINE_LEVEL,
        /** Kademe, belgedeki AYNI ürünün toplam miktarına göre değerlendirilir. */
        DOCUMENT_LEVEL
    }

    /** spec §4.4 products.kit_pricing_strategy (Set / Paket ürün fiyatlandırması). */
    public enum KitPricingStrategy {
        /** Fiyat ana set ürününe uygulanır, alt bileşenler 0. */
        HEADER_LEVEL,
        /** Fiyat alt bileşenlerin fiyatlarından toplanır. */
        COMPONENT_LEVEL
    }

    /** spec §5 belge satırı pricing_snapshot.price_source_type */
    public enum PriceSourceType {
        /** Cari sözleşmesinden gelen fiyat/iskonto kuralı. */
        COMMERCIAL_AGREEMENT,
        /** Fiyat listesinden (cari-özel veya varsayılan). */
        PRICE_LIST,
        /** Ürün kartı satış/alış fiyatı (hiçbir liste/sözleşme eşleşmedi). */
        PRODUCT_CARD,
        /** Kullanıcı elle girdi (override). */
        MANUAL_OVERRIDE
    }

    /** spec §6 Validation Engine aksiyon tipi (parametrik). */
    public enum ValidationAction {
        ALLOWED,
        WARNING,
        BLOCKED
    }

    /** bkz. PROGRESS madde 143 - Kampanya türü. PERCENTAGE/AMOUNT/TIERED ürün/kategori bazlı,
     * satır düzeyinde uygulanır (bkz. {@code CampaignEngine}); PROMOTION hediye-ürün ödülü
     * taşıyan kampanya; BASKET sepet toplam tutarı eşikli, belge düzeyinde uygulanır. */
    public enum CampaignType {
        PERCENTAGE,
        AMOUNT,
        TIERED,
        PROMOTION,
        BASKET
    }
}
