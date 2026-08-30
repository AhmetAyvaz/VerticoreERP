package com.serp.domain.accounting;

/**
 * bkz. PROGRESS madde 114 (System Refactoring) bölüm 5 - VUK Madde 225'e göre Yevmiye Fiş
 * Tipleri. {@link JournalEntryType} (özellikle {@code OTOMATIK}) düzenleme/kilit mimarisini
 * taşımaya devam eder; bu enum yalnızca yasal fiş tipini ("Fiş Tipi" sütunu, mevzuat/analiz)
 * temsil eder.
 *
 * <ul>
 *   <li>{@link #TAHSIL} - Borçlu tarafında 100 KASA yer alan, kasaya nakit girişi sağlayan işlem.</li>
 *   <li>{@link #TEDIYE} - Alacaklı tarafında 100 KASA yer alan, kasadan nakit çıkışı sağlayan işlem.</li>
 *   <li>{@link #MAHSUP} - Borç/Alacak tarafında 100 KASA YER ALMAYAN tüm işlemler (Banka, e-Fatura,
 *       Cari Mahsup, Çek/Senet, Bordro). İş hacminin ~%80'i.</li>
 *   <li>{@link #ACILIS} - Dönem başı (1 Ocak) devir kaydı.</li>
 *   <li>{@link #KAPANIS} - Dönem sonu (31 Aralık) bilanço kapatma kaydı.</li>
 * </ul>
 */
public enum JournalVoucherType {
    ACILIS,
    TAHSIL,
    TEDIYE,
    MAHSUP,
    KAPANIS
}
