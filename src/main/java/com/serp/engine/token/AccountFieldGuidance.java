package com.serp.engine.token;

import java.util.Map;

/**
 * bkz. PROGRESS madde 241 sonrası UX denetimi - bir extraField hesap kodu boş bulunduğunda
 * ({@link ExtraFieldAccountTokenSupport}, {@code ExtraFieldAccountComponent},
 * {@link SourceAccountTokenStrategy}/{@link TargetAccountTokenStrategy}) kullanıcıya
 * GÖSTERİLECEK açıklayıcı mesajın TEK kaynağı - hem eski {@code PostingRuleEngine} hem yeni
 * {@code DynamicPostingEngine} yolu AYNI, muhasebeci-anlayacağı cümleyi üretir (eskiden her biri
 * kendi teknik "PostingContext.extraFields.xxx boş" mesajını fırlatıyordu - ne eksik olduğunu
 * VE nereden düzeltileceğini söylemiyordu).
 */
public final class AccountFieldGuidance {

    private static final Map<String, String> DESCRIPTIONS = Map.of(
            "party_account_code",
            "Carinin hesap kodu çözülemedi. Muhasebe > Kurulum > Cari Hesap Bağlantısı ekranından bu "
                    + "cari için bir hesap tanımlayın (tanımlamazsanız 120.01/320.01 varsayılanı kullanılır - "
                    + "bu hatayı normalde hiç görmemelisiniz, sistem yöneticinizle görüşün).",
            "selected_account_code",
            "Seçtiğiniz Kasa/Banka/POS kartının hesap kodu tanımlı değil. Muhasebe > Kurulum > Banka/Kasa "
                    + "Hesap Bağlantısı (ya da Finans > Kasa/Banka Listesi'nde kartın kendisi) ekranından bu "
                    + "karta bir hesap kodu tanımlayın.",
            "commission_expense_account_code",
            "Seçtiğiniz kartın komisyon gideri hesabı tanımlı değil. Finans > Kasa/Banka Listesi'nde kartı "
                    + "düzenleyip 'Komisyon Gideri Hesabı' alanını doldurun.",
            "commission_vat_account_code",
            "Seçtiğiniz kartın komisyon KDV hesabı tanımlı değil. Finans > Kasa/Banka Listesi'nde kartı "
                    + "düzenleyip 'Komisyon KDV Hesabı' alanını doldurun.",
            "bank_fee_vat_account_code",
            "Banka masrafı KDV hesabı çözülemedi. Muhasebe > Kurulum > Vergi Hesap Bağlantısı ekranından "
                    + "191 tabanı için bir eşleştirme tanımlayın (tanımlamazsanız oran formülü kullanılır).",
            "source_account_code",
            "Virmanda seçtiğiniz Kaynak (Çıkış) Kasa/Banka kartının hesap kodu tanımlı değil. Finans > "
                    + "Kasa/Banka Listesi'nde bu karta bir hesap kodu tanımlayın.",
            "target_account_code",
            "Virmanda seçtiğiniz Hedef (Giriş) Kasa/Banka kartının hesap kodu tanımlı değil. Finans > "
                    + "Kasa/Banka Listesi'nde bu karta bir hesap kodu tanımlayın.");

    private AccountFieldGuidance() {}

    /** Bilinen bir {@code extraFields} anahtarı için muhasebeci-dostu açıklama + nereden
     * düzeltileceği; bilinmeyen bir anahtar için genel ama yine de alan adını gösteren bir
     * geri düşüş (yeni bir extraField eklenip buraya unutulursa SESSİZCE teknik kalmasın diye). */
    public static String describe(String fieldName) {
        return DESCRIPTIONS.getOrDefault(
                fieldName,
                "'" + fieldName + "' için bir hesap kodu bulunamadı. İlgili Hesap Bağlantısı ekranından "
                        + "tanımlayın ya da sistem yöneticinizle görüşün.");
    }
}
