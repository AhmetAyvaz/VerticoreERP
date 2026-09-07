package com.serp.domain.parameter.catalog;

/**
 * bkz. test.md FP-01 / §14 - dinamik parametre motorunun kapsam (scope) hiyerarşisi.
 * Bir parametre değeri birden çok kapsamda tanımlanabilir; {@code ParameterResolver} en
 * yüksek {@link #precedence()} değerine sahip (en spesifik) kapsamı seçer.
 *
 * <p><b>FAZ 1 notu:</b> yalnız {@link #COMPANY} gerçekten wire edilmiştir. {@link #WAREHOUSE}
 * FAZ 2'de {@code StockMovementService} demonstratörüyle bağlanır. {@link #BRANCH} ve
 * {@link #DEPARTMENT} tabloları henüz YOK (departmanlar {@code master_data_items}); enum değeri
 * ileride kullanılmak üzere tanımlıdır, {@code parameter_value.scope_id} yalnız "boş olmayan
 * tamsayı" doğrulanır, resolver'da yolu yoktur.
 */
public enum ScopeType {
    GLOBAL(0),
    COMPANY(1),
    BRANCH(2),
    DEPARTMENT(3),
    WAREHOUSE(4),
    CUSTOMER(5),
    PRODUCT(6),
    DOCUMENT(7);

    private final int precedence;

    ScopeType(int precedence) {
        this.precedence = precedence;
    }

    /** Daha yüksek = daha spesifik = çözümlemede öncelikli. */
    public int precedence() {
        return precedence;
    }

    /** {@link #COMPANY} ve {@link #GLOBAL} dışındaki kapsamlar bir hedef kimliği ({@code scope_id}) gerektirir. */
    public boolean requiresScopeId() {
        return this != GLOBAL && this != COMPANY;
    }
}
