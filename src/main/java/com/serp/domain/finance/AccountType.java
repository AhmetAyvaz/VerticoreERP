package com.serp.domain.finance;

public enum AccountType {
    KASA,
    BANKA,
    /** bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 1 - Sanal POS/POS cihazi
     * karti; {@link com.serp.domain.finance.CashBankAccount}'un komisyon/valor/TDHP alanlari
     * yalnizca bu tip icin anlamlidir. */
    POS
}
