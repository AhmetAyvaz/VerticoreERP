package com.serp.service;

import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS.md madde 31/32 ve serp-spec.md SS0.1 ("e-Fatura/e-Arsiv Faz 1'de
 * sadece altyapi"). Bu servis Faz 1 icin bir YER TUTUCUDUR - gercek GIB e-Fatura/
 * e-Arsiv mukellefiyet sorgu servisi (canli API) entegrasyonu bilincli olarak
 * Faz 2'ye birakildi. Musteri/Tedarikci formundaki asenkron "Sorgulaniyor..." ->
 * Badge akisini test edilebilir, gercekci bir kuralla besler: VKN (10 hane,
 * kurumsal) -> e-Fatura mukellefi, TCKN (11 hane, bireysel) -> e-Arsiv mukellefi.
 * Bu, GIB'in fiili uygulamasina (kurumsal firmalarin buyuk kismi e-Fatura
 * kapsaminda, bireyler e-Arsiv'de) yakin bir yaklasimdir ama gercek bir sorgu
 * SONUCU degildir - Faz 2'de bu metodun govdesi gercek servis cagrisiyla
 * degistirilecek, imzasi (String taxNumber -> boolean) ayni kalabilir.
 */
@Service
public class EfaturaMukellefiyetLookupService {

    public boolean isEfaturaMukellefi(String taxNumber) {
        if (taxNumber == null) {
            return false;
        }
        String trimmed = taxNumber.trim();
        return trimmed.length() == 10;
    }
}
