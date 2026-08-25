package com.serp.service;

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 2, kural 4 (Eksi Stok Engelleme) - bir stok
 * çıkış/düşüm işlemi {@code (product.qty_physical - movement_qty) < 0} sonucu üretiyorsa
 * fırlatılır.
 *
 * <p>{@link BusinessRuleViolationException}'ı extend eder (aynı HTTP 409 Conflict eşlemesi {@link
 * com.serp.web.GlobalExceptionHandler} üzerinden otomatik gelir, ayrı bir handler eklemeye
 * gerek yoktur) - yalnızca "stok yetersiz" durumunu diğer iş kuralı ihlallerinden AYRI, kendi
 * tipiyle ayırt edilebilir kılar.
 *
 * <p><b>Bilinçli kapsam notu:</b> bu istisna, mevcut, kullanıcı tarafından yapılandırılabilir
 * {@code INV_ALLOW_NEGATIVE_STOCK} sistem parametresinin (ALLOW/WARN_AND_ALLOW/BLOCK - bkz.
 * serp-spec.md SS3.6) YERİNİ ALMAZ; yalnızca BLOCK politikası zaten tetiklendiğinde (bkz.
 * {@link StockMovementService#recordOut}/{@code adjustProductStock}) önceden fırlatılan generic
 * {@link BusinessRuleViolationException} yerine bu daha spesifik tipi fırlatır. Sistem genelinde
 * eksi stoğu KOŞULSUZ engelleyen bir davranış DEĞİŞİKLİĞİ YAPILMADI - GERÇEK, üretimde aktif
 * verilerin (örn. bu görev başlarken bir üründe zaten var olan -32 birimlik eksi stok) ve
 * ALLOW/WARN_AND_ALLOW politikalarına bağımlı diğer, önceden doğrulanmış ERP akışlarının
 * BOZULMAMASI için bilinçli, belgelenmiş bir kapsam kararıdır (bkz. PROGRESS.md, bu görevin
 * maddesi).
 */
public class InsufficientStockException extends BusinessRuleViolationException {

    public InsufficientStockException(String message) {
        super(message);
    }
}
