package com.serp.domain.accounting;

/**
 * Muhasebe Hesap Tanımları (bkz. docs/muhasebe-hesap-tanimlari-tasarim.md) - yevmiye motorunda eskiden kodda
 * SABİT yazılı olan her hesap bir ROL'e dönüştü. Rol kataloğu (ad/açıklama/grup) burada, hesap kodu ise
 * şirket başına {@code accounting_account_roles} tablosunda tutulur. Rol tanımsızsa ilgili belge onayı
 * engellenir; kod içi varsayılan YOKTUR. {@link #legacyDefault} yalnızca V224 migration'ının MEVCUT
 * şirketlerde bugünkü fiili hesabı açık kayıt olarak yazması içindir (yeni şirkette roller boş başlar).
 */
public enum AccountRole {

    // ── Stok ──
    STOCK_OPENING_COUNTERPART("Stok", "Stok Açılış Karşı Hesabı",
            "Stok Açılış fişinde alacak yazılan hesap (açılış stoğunun karşılığı, örn. sermaye).",
            "Stok Açılış Fişi", "500.01"),
    STOCK_SURPLUS_INCOME("Stok", "Sayım Fazlası Geliri",
            "Sayım farkı (fazla) fişinde alacak yazılan olağandışı gelir hesabı.", "Stok Sayım Fazlası", "679.02"),
    STOCK_SCRAP_EXPENSE("Stok", "Fire / Zayi Gideri",
            "Fire, zayi, imha ve sayım eksiği fişlerinde borç yazılan gider hesabı.", "Stok Fire/Zayi Fişi", "689.05"),
    STOCK_SCRAP_VAT_OFFSET("Stok", "Fire KDV Düzeltme (Hesaplanan KDV)",
            "Fire/zayi fişinde KDV düzeltmesinin alacak yazıldığı hesaplanan KDV hesabı.", "Stok Fire/Zayi Fişi", "391.20"),

    // ── Satış ──
    SALES_CASH_ACCOUNT("Satış", "Peşin Satış Kasa Hesabı",
            "Peşin (vadesiz) satış faturasında tahsilat karşılığı borç yazılan kasa hesabı.", "Satış Faturası", "100.01"),
    SALES_RETURN_COGS_REVERSAL("Satış", "Satış İadesi - STMM Ters Hesabı",
            "Satış iadesinde satılan malın maliyetinin geri alındığı (alacak) STMM hesabı.", "Satış İadesi", "621.01"),
    PROMO_GIFT_COST("Satış", "Promosyon / Hediye Maliyeti",
            "Kampanya hediye ürün maliyetinin borç yazıldığı hesap.", "Kampanya Hediyesi", "631.01"),
    SPECIAL_TAX_OFFSET("Satış", "ÖTV Reklasifikasyon Karşı Hesabı",
            "ÖTV'li satışta matrahtan ÖTV tutarının ayrıştırıldığı (borç) gelir hesabı.", "ÖTV / Konaklama Vergisi", "600.01"),
    ACCOMMODATION_TAX_PAYABLE("Vergi", "Konaklama Vergisi (Ödenecek)",
            "Konaklama vergisinin alacak yazıldığı ödenecek vergi hesabı.", "ÖTV / Konaklama Vergisi", "360.06"),

    // ── Alış ──
    PURCHASE_WITHHOLDING_VAT_PAYABLE("Alış", "Tevkifat KDV (Sorumlu Sıfatıyla Ödenecek)",
            "Tevkifatlı alış faturasında sorumlu sıfatıyla ödenecek KDV'nin alacak yazıldığı hesap.", "Alış Faturası", "360.03"),

    // ── Finans ──
    FX_GAIN("Finans", "Kur Farkı Geliri", "Kur değerlemesinde oluşan kur farkı gelir hesabı.", "Kur Değerleme", "646.01"),
    FX_LOSS("Finans", "Kur Farkı Gideri", "Kur değerlemesinde oluşan kur farkı gider hesabı.", "Kur Değerleme", "656.01"),
    BANK_FEE_EXPENSE("Finans", "Banka Masrafı Gideri",
            "Tahsilat/ödeme sırasında kesilen banka masrafının borç yazıldığı gider hesabı.", "Tahsilat / Ödeme", "770.03"),

    // ── POS ──
    POS_CASH("POS", "POS - Nakit Tahsilat", "POS fişinde nakit ödeme bacağının borç yazıldığı kasa hesabı.", "POS Fişi", "100.01"),
    POS_CREDIT_CARD("POS", "POS - Kredi Kartı Tahsilat",
            "POS fişinde kredi kartı bacağının borç yazıldığı hesap (POS alacakları).", "POS Fişi", "108.01"),
    POS_MEAL_TICKET("POS", "POS - Yemek Çeki Tahsilat", "POS fişinde yemek çeki bacağının borç yazıldığı hesap.", "POS Fişi", "108.02"),
    POS_GIFT_CARD("POS", "POS - Hediye Çeki Tahsilat", "POS fişinde hediye çeki bacağının borç yazıldığı hesap.", "POS Fişi", "108.03"),
    POS_TRANSFER("POS", "POS - Havale Tahsilat", "POS fişinde havale bacağının borç yazıldığı banka hesabı.", "POS Fişi", "102.01"),

    // ── İK ──
    PAYROLL_EXPENSE("İK", "Personel Ücret Gideri", "Bordro tahakkukunda brüt ücretin borç yazıldığı gider hesabı.", "Bordro", "770.01"),
    PAYROLL_NET_PAYABLE("İK", "Ödenecek Ücretler (Net)",
            "Bordroda ve kıdem/ihbar tazminatında net ödenecek tutarın alacak yazıldığı hesap.", "Bordro / Tazminat", "335.01"),
    PAYROLL_SGK_PAYABLE("İK", "Ödenecek SGK Kesintileri", "Bordroda SGK kesintilerinin alacak yazıldığı hesap.", "Bordro", "361.01"),
    PAYROLL_TAX_PAYABLE("İK", "Ödenecek Vergi ve Fonlar (Bordro)",
            "Bordroda ve tazminatta gelir/damga vergisi kesintilerinin alacak yazıldığı hesap.", "Bordro / Tazminat", "360.01"),
    SEVERANCE_EXPENSE("İK", "Kıdem / İhbar Tazminatı Gideri", "Tazminat tahakkukunda borç yazılan gider hesabı.", "Tazminat", "770.10"),

    // ── Serbest Meslek / Müstahsil ──
    WITHHOLDING_GVK94_PAYABLE("Vergi", "Gelir Vergisi Stopajı (GVK 94)",
            "Serbest meslek ve müstahsil makbuzunda stopajın alacak yazıldığı hesap.", "Serbest Meslek / Müstahsil Makbuzu", "360.09"),
    SMM_EXPENSE("Serbest Meslek", "Serbest Meslek Gideri", "Serbest meslek makbuzunda net tutarın borç yazıldığı gider hesabı.",
            "Serbest Meslek Makbuzu", "770.30"),
    SMM_INPUT_VAT("Serbest Meslek", "İndirilecek KDV (SMM)", "Serbest meslek makbuzunda KDV'nin borç yazıldığı hesap.",
            "Serbest Meslek Makbuzu", "191.20"),
    MUSTAHSIL_STOCK("Serbest Meslek", "Müstahsil Alımı - Stok", "Müstahsil makbuzunda alımın borç yazıldığı stok hesabı.",
            "Müstahsil Makbuzu", "153.01"),

    // ── Duran Varlık ──
    ASSET_DISPOSAL_COLLECTION("Duran Varlık", "Varlık Satışı - Tahsilat Hesabı",
            "Duran varlık satışında tahsilatın borç yazıldığı varsayılan kasa/banka hesabı.", "Duran Varlık Satışı", "100.01"),
    ASSET_DISPOSAL_GAIN("Duran Varlık", "Varlık Satış Karı", "Duran varlık satışında oluşan karın alacak yazıldığı hesap.",
            "Duran Varlık Satışı", "679.03"),
    ASSET_DISPOSAL_LOSS("Duran Varlık", "Varlık Satış Zararı", "Duran varlık satışında oluşan zararın borç yazıldığı hesap.",
            "Duran Varlık Satışı", "689.03"),
    ASSET_REVALUATION_FUND("Duran Varlık", "Yeniden Değerleme Fonu", "Duran varlık yeniden değerlemesinde artışın yazıldığı fon hesabı.",
            "Duran Varlık Yeniden Değerleme", "522.01"),

    // ── Çek / Senet ──
    CHECK_RECEIVED_PORTFOLIO("Çek / Senet", "Alınan Çekler", "Alınan çek portföyünün borç yazıldığı hesap.", "Çek / Senet", "101.01"),
    NOTE_RECEIVED_PORTFOLIO("Çek / Senet", "Alacak Senetleri", "Alınan senet portföyünün borç yazıldığı hesap.", "Çek / Senet", "121.01"),
    CHECK_ISSUED_PAYABLE("Çek / Senet", "Verilen Çekler ve Ödeme Emirleri", "Verilen çek borcunun alacak yazıldığı hesap.",
            "Çek / Senet", "103.01"),
    NOTE_ISSUED_PAYABLE("Çek / Senet", "Borç Senetleri", "Verilen senet borcunun alacak yazıldığı hesap.", "Çek / Senet", "321.01"),
    NOTE_RECEIVABLE_REDISCOUNT_CONTRA("Çek / Senet", "Alacak Senetleri Reeskontu (Karşılık)",
            "Alacak senedi reeskontunda karşılık (−) hesabı.", "Senet Reeskontu", "122.01"),
    NOTE_RECEIVABLE_REDISCOUNT_EXPENSE("Çek / Senet", "Reeskont Faiz Gideri",
            "Alacak senedi reeskontunda faiz gideri hesabı.", "Senet Reeskontu", "657.01"),
    NOTE_PAYABLE_REDISCOUNT_CONTRA("Çek / Senet", "Borç Senetleri Reeskontu (Karşılık)",
            "Borç senedi reeskontunda karşılık (−) hesabı.", "Senet Reeskontu", "322.01"),
    NOTE_PAYABLE_REDISCOUNT_INCOME("Çek / Senet", "Reeskont Faiz Geliri",
            "Borç senedi reeskontunda faiz geliri hesabı.", "Senet Reeskontu", "647.01"),

    // ── Yemek Çeki ──
    MEAL_TICKET_COMMISSION_EXPENSE("Yemek Çeki", "Yemek Çeki Komisyon Gideri",
            "Yemek çeki mutabakatında komisyonun borç yazıldığı gider hesabı.", "Yemek Çeki Mutabakatı", "653.02"),
    MEAL_TICKET_COMMISSION_VAT("Yemek Çeki", "Yemek Çeki Komisyon KDV'si",
            "Yemek çeki komisyonunun KDV'sinin borç yazıldığı indirilecek KDV hesabı.", "Yemek Çeki Mutabakatı", "191.20"),
    MEAL_TICKET_RECEIVABLE("Yemek Çeki", "Yemek Çeki Alacakları",
            "Yemek çeki alacağının izlendiği hesap (mutabakatta alacak yazılır).", "Yemek Çeki Mutabakatı", "108.02"),

    // ── Stok (eski Fire/Zayi akışı) / Yuvarlama / Satış İskontosu ──
    STOCK_SCRAP_STOCK("Stok", "Fire / Zayi - Stok Çıkış Hesabı",
            "Eski Fire/Zayi akışında stoğun alacak yazıldığı hesap.", "Fire / Zayi (Stok Hurda)", "153.01"),
    ROUNDING_GAIN("Finans", "Kuruş Yuvarlama Geliri", "Yevmiyedeki kuruş farkı fazlasının yazıldığı olağandışı gelir hesabı.",
            "Tüm otomatik fişler", "679.01"),
    ROUNDING_LOSS("Finans", "Kuruş Yuvarlama Gideri", "Yevmiyedeki kuruş farkı eksiğinin yazıldığı olağandışı gider hesabı.",
            "Tüm otomatik fişler", "689.01"),
    SALES_DISCOUNT("Satış", "Satış İskontoları", "Satış faturasındaki iskontonun borç yazıldığı hesap (611).",
            "Satış Faturası", "611.01"),

    // ── Dönem sonu / KDV mahsubu ──
    VAT_CARRY_190("Vergi", "Devreden KDV", "Ay sonu KDV mahsubunda devreden (indirilecek) KDV'nin izlendiği hesap.",
            "Ay Sonu KDV Mahsubu", "190.01"),
    VAT_PAYABLE_360_02("Vergi", "Ödenecek KDV", "Ay sonu KDV mahsubunda ödenecek KDV'nin alacak yazıldığı hesap.",
            "Ay Sonu KDV Mahsubu", "360.02"),
    PERIOD_RESULT_690("Dönem Sonu", "Dönem Kârı/Zararı (Sonuç Hesabı)", "Aylık sonuç aktarımında gelir/gider sonucunun toplandığı hesap.",
            "Dönem Sonu Sonuç Aktarımı", "690.01"),
    NET_PROFIT_590("Dönem Sonu", "Dönem Net Kârı", "Sonuç aktarımı ve mali yıl kapanışında kârın özkaynağa yazıldığı hesap.",
            "Sonuç Aktarımı / Mali Yıl Kapanışı", "590.01"),
    NET_LOSS_591("Dönem Sonu", "Dönem Net Zararı (-)", "Sonuç aktarımı ve mali yıl kapanışında zararın özkaynağa yazıldığı hesap.",
            "Sonuç Aktarımı / Mali Yıl Kapanışı", "591.01"),
    TAX_PROVISION_PAYABLE_370("Dönem Sonu", "Dönem Kârı Vergi Karşılığı", "Mali yıl kapanışında kurumlar vergisi karşılığının alacak yazıldığı hesap.",
            "Mali Yıl Kapanışı", "370.01"),

    SPECIAL_TAX_PAYABLE_360_05("Vergi", "Ödenecek ÖTV", "Beyannamede ÖTV tutarının izlendiği (360.05) hesap.", "KDV / Muhtasar Beyanname", "360.05"),
    OIV_PAYABLE_360_07("Vergi", "Ödenecek ÖİV", "Beyannamede ÖİV tutarının izlendiği (360.07) hesap.", "KDV / Muhtasar Beyanname", "360.07"),
    INCOME_STAMP_TAX_PAYABLE_360_01("Vergi", "Ödenecek Gelir/Damga Vergisi Stopajı", "Muhtasar beyannamede gelir ve damga vergisi stopajının izlendiği (360.01) hesap.",
            "Muhtasar Beyanname", "360.01"),
    EXPENSE_REFLECTION_632("Dönem Sonu", "Gider Yansıtma - Genel Yönetim Gideri", "7/A gider yansıtmada dönem giderinin borç yazıldığı hesap.",
            "Gider Yansıtma", "632.01"),
    EXPENSE_REFLECTION_771("Dönem Sonu", "Gider Yansıtma - Yansıtma Hesabı", "7/A gider yansıtmada yansıtma ve kapama satırlarının kullandığı hesap.",
            "Gider Yansıtma", "771.01"),
    CHECK_PARTY_RECEIVABLE_120("Çek / Senet", "Çek/Senet Cari Alacak Hesabı", "Müşteri çek/senet işleminde cari tarafın kullandığı varsayılan alıcılar hesabı.",
            "Çek / Senet", "120.01"),
    CHECK_PARTY_PAYABLE_320("Çek / Senet", "Çek/Senet Cari Borç Hesabı", "Tedarikçi çek/senet işleminde cari tarafın kullandığı varsayılan satıcılar hesabı.",
            "Çek / Senet", "320.01"),

    // ── Konsinye (nazım hesaplar, bkz. test.md STK-05) ──
    CONSIGNMENT_OUT_GOODS("Konsinye", "Konsinye Verilen Mallar",
            "Müşteriye konsinye sevk edilen malın maliyetinin borç yazıldığı nazım hesap (Konsinye Sat ile kapanır).",
            "Konsinye Fişi / Konsinye Sat", "900.01"),
    CONSIGNMENT_OUT_CONTRA("Konsinye", "Konsinye Verilen Mallar Alacaklısı",
            "Konsinye verilen malların karşılığının alacak yazıldığı nazım hesap.", "Konsinye Fişi / Konsinye Sat", "901.01"),
    CONSIGNMENT_IN_GOODS("Konsinye", "Konsinye Emanet Mallar",
            "Tedarikçiden konsinye alınan (mülkiyeti tedarikçide) malın borç yazıldığı nazım hesap (Konsinye Al ile kapanır).",
            "Konsinye Fişi / Konsinye Al", "900.02"),
    CONSIGNMENT_IN_CONTRA("Konsinye", "Konsinye Emanet Mallar Alacaklısı",
            "Konsinye emanet malların karşılığının alacak yazıldığı nazım hesap.", "Konsinye Fişi / Konsinye Al", "901.02");

    private final String group;
    private final String title;
    private final String description;
    private final String usedIn;
    private final String legacyDefault;

    AccountRole(String group, String title, String description, String usedIn, String legacyDefault) {
        this.group = group;
        this.title = title;
        this.description = description;
        this.usedIn = usedIn;
        this.legacyDefault = legacyDefault;
    }

    public String getGroup() {
        return group;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getUsedIn() {
        return usedIn;
    }

    /** Yalnızca V224 migration'ında (mevcut şirketler için bugünkü davranışı açık kayda çevirmek) kullanılır. */
    public String getLegacyDefault() {
        return legacyDefault;
    }
}
