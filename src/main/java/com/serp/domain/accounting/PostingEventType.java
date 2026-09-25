package com.serp.domain.accounting;

public enum PostingEventType {
    SALES_INVOICE_APPROVED,
    PURCHASE_INVOICE_APPROVED,
    SALES_RETURN_APPROVED,
    PURCHASE_RETURN_APPROVED,
    SALES_INVOICE_CANCELLED,
    PURCHASE_INVOICE_CANCELLED,
    /** bkz. {@link com.serp.service.FiscalYearClosingService} - Fiscal Year kapanışında
     * üretilen KAPANIS fişinin `source_event`i; `source_document_id` o Mali Yıl'ın id'sidir -
     * bu ikisi birlikte "bu Mali Yıl için zaten bir kapanış fişi üretildi mi" sorusunu
     * idempotent şekilde yanıtlamak için kullanılır (bkz. o servisin javadoc'u). */
    FISCAL_YEAR_CLOSED,
    /** bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 4 -
     * {@link com.serp.service.FinanceJournalPostingService}'in Tahsilat/Odeme Girisi'nden
     * urettigi otomatik fisler (Nakit/Havale-EFT/Kredi Karti-POS, komisyonlu/masrafli veya
     * duz); {@code sourceDocumentId} ilgili {@code payments.id}'dir. */
    FINANCE_PAYMENT_POSTED,
    /** bkz. ayni GOREV bolum 3 - Cek/Senet'in TAHSIL_EDILDI'ye gecisinde uretilen otomatik
     * virman fisi (ALINAN: [Secilen Kasa/Banka] BORÇ / [101/121] ALACAK; VERILEN
     * (AUDIT_REPORT.md v5 bulgu 3.2 ile eklendi): [103/321] BORÇ / [Secilen Kasa/Banka]
     * ALACAK); {@code sourceDocumentId} ilgili {@code checks_notes.id}'dir. */
    CHECK_NOTE_COLLECTED,
    /** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C - "[⚡ Finansa Tahakkuk
     * Ettir]" butonuyla üretilen Toplu Maaş Tahakkuk Fişi; {@code sourceDocumentId} ilgili
     * {@code payroll_periods.id}'dir. */
    HR_PAYROLL_POSTED,
    /** bkz. AUDIT_REPORT.md bulgu 1.5 - "Stok Sayım Fark Fişleri Hiçbir Yevmiye Kaydı
     * Üretmiyor". {@link com.serp.service.StockCountingService#approve} onaylanmış bir sayımın
     * ürün bazlı farkları (Sayılan-Sistem) için üretir; {@code sourceDocumentId} ilgili
     * {@code stock_countings.id}'dir. */
    STOCK_COUNT_ADJUSTED,
    /** bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master
     * promptu - {@link com.serp.service.InternalTransferService#create}'in ürettiği otomatik
     * fiş; {@code sourceDocumentId} ilgili {@code internal_transfers.id}'dir. */
    INTERNAL_TRANSFER_POSTED,
    /** bkz. AUDIT_REPORT.md v5 bulgu 1.1 - "Çek/Senet Tahsilatında Cari Bakiye Hiç
     * Kapatılmıyor": {@link com.serp.web.CheckNoteController#create}'in ürettiği KABUL fişi
     * (ALINAN: [101/121] BORÇ / [120/320] ALACAK; VERILEN: [120/320] BORÇ / [103/321]
     * ALACAK) - carinin borcu/alacağı bu ANDA gerçekten kapanır; {@code sourceDocumentId}
     * ilgili {@code checks_notes.id}'dir. */
    CHECK_NOTE_ACCEPTED,
    /** bkz. AUDIT_REPORT.md v5 bulgu 1.1 - KARŞILIKSIZ/İADE_EDİLDİ'de {@link
     * com.serp.web.CheckNoteController}'ın ürettiği ters kayıt (KABUL ve/veya TAHSİLAT
     * fişinin BİREBİR tersi); {@code sourceDocumentId} ilgili {@code checks_notes.id}'dir. */
    CHECK_NOTE_REVERSED,
    /** Onaylı iadenin iptali (ör. iade e-faturası reddedildi): iade onay fişinin birebir tersi; sourceDocumentId = credit_notes.id. */
    RETURN_CANCELLED,

    /** Ay sonu KDV mahsup fişi (391/191 kapanışı, 360.02/190.01); {@code sourceDocumentId} = yıl*100+ay. */
    VAT_MONTH_END_SETTLED,

    /** Alınan çek/senedin tedarikçiye cirosu: 320 borç / 101-121 alacak; {@code sourceDocumentId} = checks_notes.id. */
    CHECK_NOTE_ENDORSED,

    /** Sayım farkı: noksan 197 (+191 KDV düzeltmesi), fazla 397 (VUK). Yevmiye Otomasyonu kurallarıdır (V248). */
    STOCK_COUNT_SHORTAGE_APPROVED,
    STOCK_COUNT_SHORTAGE_CANCELLED,
    STOCK_COUNT_OVERAGE_APPROVED,
    STOCK_COUNT_OVERAGE_CANCELLED,

    /** bkz. PROGRESS madde 114 (System Refactoring) bölüm 3 - "Cari Bakiyeden Fatura Kapama /
     * Otomatik Mahsup Fişi". Firmanın önceden fazla tahsilat/ödeme aldığı (içeride bakiyesi
     * olan) bir carinin yeni faturası, nakit akışı OLMADAN, carinin fazla bakiyesinden mahsup
     * edilir. {@link com.serp.web.BalanceOffsetController} tetikler; {@code sourceDocumentId}
     * mahsup edilen fatura id'sidir. Fişte 100/102 hesabı YER ALMAZ => voucher_type = MAHSUP. */
    CUSTOMER_BALANCE_OFFSET,

    /** bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017]) - Kıdem/İhbar Tazminatı Hesaplama
     * ekranından "Finansa Aktar" ile üretilen tahakkuk fişi; {@code sourceDocumentId} ilgili
     * {@code severance_calculations.id}'dir. */
    SEVERANCE_POSTED,

    /** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme (VUK 280)
     * ekranından üretilen kambiyo kârı/zararı (646/656) değerleme fişi; {@code sourceDocumentId}
     * ilgili {@code fx_revaluation_runs.id}'dir. Satır bazında ({@code {FX_PARTY_ACCOUNT}} +
     * {@code fx_result} = GAIN|LOSS koşulu) uygulanır. */
    FX_REVALUATION_POSTED,

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - Satılan Malın Maliyeti (SMM/STMM):
     * satış onayında ana gelir fişinden AYRI, 621.01 BORÇ / 153.01 ALACAK (COST_TOTAL); maliyet
     * {@link com.serp.service.StockCostService} (FIFO / hareketli ortalama) motorundan gelir.
     * {@code sourceDocumentId} ilgili faturanın id'sidir. */
    COGS_POSTED,

    /** bkz. test.md BUG-0001 - satış faturası iptalinde (hem cancelApproved hem
     * cancelBeforeGibSend) COGS_POSTED fişinin BİREBİR tersi: {VAT_SUBACCOUNT_153} BORÇ /
     * 621.01 ALACAK (COST_TOTAL). Fiziksel stok zaten FATURA_IPTAL hareketiyle geri döndüğünden
     * 153 GL'si de geri gelmeli, 621 gider iptal edilmeli. {@code sourceDocumentId} = fatura id. */
    COGS_CANCELLED,

    /** bkz. PROGRESS madde 143 FAZ 4 - Kampanya bedelsiz (hediye) ürün maliyeti: satış onayında
     * COGS_POSTED'dan AYRI bir fiş - 631.01 PAZARLAMA SATIŞ DAĞITIM GİDERLERİ BORÇ / 153.01 TİCARİ
     * MALLAR ALACAK (COST_TOTAL). Hediye kalemi 600'e (gelir) YAZILMAZ; maliyeti pazarlama gideri
     * olarak tanınır. {@code sourceDocumentId} = fatura id. */
    PROMO_GIFT_COGS_POSTED,
    /** bkz. test.md BUG-0001 - hediye ürün maliyeti fişinin iptalde ters kaydı
     * ({VAT_SUBACCOUNT_153} BORÇ / 631.01 ALACAK, COST_TOTAL). */
    PROMO_GIFT_COGS_CANCELLED,

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - Özel Vergiler Reklasifikasyonu:
     * satış onayında ana gelir fişinden AYRI, 600.01 BORÇ / 360.05 (ÖTV) + 360.06 (Konaklama)
     * ALACAK. ÖTV/konaklama vergisi fatura tutarına (net'e) katlandığından 600 fazla görünür;
     * bu fiş vergiyi gelirden çıkarıp ödenecek vergiye taşır. {@code sourceDocumentId} = fatura id. */
    SPECIAL_TAX_POSTED,
    /** bkz. {@link #SPECIAL_TAX_POSTED} - fatura iptalinde ters kayıt (360.05/360.06 BORÇ / 600.01 ALACAK). */
    SPECIAL_TAX_CANCELLED,

    /**
     * @deprecated bkz. PROGRESS madde 140 - eski, {@code FinanceJournalPostingService} ile
     *     elle satır kurulan (hesap kodları Java'da sabit) e-SMM/e-Müstahsil akışının etiketiydi.
     *     Yeni akış {@link #PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED}/{@link
     *     #PROFESSIONAL_RECEIPT_SMM_POSTED} ile parametrik posting_rules üzerinden çalışır. Var
     *     olan eski {@code journal_entries.source_event} satırları bu değere sahip olabileceğinden
     *     enum'dan SİLİNMEZ (silinirse @Enumerated(STRING) hydrate hatası - bkz. madde 140
     *     PERIOD_END_REFLECTION_POSTED bulgusuyla AYNI risk).
     */
    @Deprecated
    PROFESSIONAL_RECEIPT_POSTED,
    @Deprecated
    PROFESSIONAL_RECEIPT_CANCELLED,

    /** bkz. PROGRESS madde 140 - e-Müstahsil Makbuzu (GVK 94, KDV'siz): dinamik Mal/Stok hesabı
     * (varsayılan 153.01) BORÇ (NET_TOTAL=brüt) / 360.09 ALACAK (COST_TOTAL=stopaj) /
     * {SELECTED_CASH_ACCOUNT} ALACAK (GRAND_TOTAL=net ödenen). Hesap kodları posting_rules
     * (Yevmiye Otomasyonu) üzerinden yönetici tarafından değiştirilebilir. */
    PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED,
    PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED,

    /** bkz. PROGRESS madde 140 - e-Serbest Meslek Makbuzu (e-SMM): dinamik Hizmet/Gider hesabı
     * (varsayılan 770.30) BORÇ (NET_TOTAL=brüt) + dinamik İndirilecek KDV hesabı (varsayılan
     * 191.20) BORÇ (VAT_TOTAL) / 360.09 ALACAK (COST_TOTAL=stopaj) / {SELECTED_CASH_ACCOUNT}
     * ALACAK (GRAND_TOTAL=net ödenen). */
    PROFESSIONAL_RECEIPT_SMM_POSTED,
    PROFESSIONAL_RECEIPT_SMM_CANCELLED,

    /**
     * bkz. PROGRESS madde 140 - {@link com.serp.service.PeriodEndClosingService#reflect} için
     * V111'de seed'lenmiş posting_rules satırı, ama bu enum'da HİÇ TANIMLI DEĞİLDİ - {@code
     * PostingRule.eventType} {@code @Enumerated(STRING)} olduğundan {@code
     * PostingRuleRepository.findByCompanyId} bu satırı hydrate ederken TÜM listeyi 500 ile
     * çökertiyordu (Yevmiye Otomasyonu ekranı boş/hatalı görünüyordu). Servis kendi 632.01/
     * 771.01 mantığıyla ({@link com.serp.service.PeriodEndClosingService}) doğrudan çalışır,
     * bu event'i FİİLEN kullanmaz - yalnızca enum'a eklenerek eski seed satırının hydrate
     * edilebilmesi (ve dolayısıyla listenin çökmemesi) sağlanır. */
    PERIOD_END_REFLECTION_POSTED,

    /** bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire/Zayi/İmma Fişi: 689.05 BORÇ / 153.01 ALACAK
     * (+ KDV 30/c düzeltmesi: 689.05 BORÇ / 391.20 ALACAK). FinanceJournalPostingService ile doğrudan. */
    STOCK_SCRAP_POSTED,

    /** bkz. PROGRESS madde 133 FAZ B ([TC-POS-003 / TC-POS-004]) - POS kasa fişi parçalı ödeme
     * TAHSİLATI: her ödeme bileşeni için ayrı, dengeli bir fiş ([bileşen hesabı] BORÇ / 120.01
     * ALACAK); {@code {PARTY_ACCOUNT}} = bileşen hesabı (extraFields.party_account_code). Açık
     * hesap bileşeni için fiş üretilmez. {@code sourceDocumentId} ilgili {@code
     * sales_pos_receipts.id}'dir. */
    POS_RECEIPT_POSTED,

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008]) - Dönem Sonu Amortisman Fişi: 770.20
     * (Amortisman Gideri) BORÇ / 257.01 (Birikmiş Amortismanlar) ALACAK, NET_TOTAL = o ay tüm
     * duran varlıkların amortisman toplamı. {@code sourceDocumentId} = YYYYMM (dönem anahtarı). */
    DEPRECIATION_POSTED,

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - VUK Mük.298 Yeniden Değerleme: 25x
     * (varlık maliyeti) BORÇ + 257 BORÇ/ALACAK farkı / 522.01 (Yeniden Değerleme Artışları)
     * ALACAK. {@code sourceDocumentId} = fixed_assets.id. */
    ASSET_REVALUATION_POSTED,

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Duran Varlık Elden Çıkarma: 257 BORÇ +
     * 100/120 BORÇ (tahsilat) / 25x ALACAK (maliyet) + 679.03/689.03 (satış kâr/zarar).
     * {@code sourceDocumentId} = fixed_assets.id. */
    ASSET_DISPOSAL_POSTED,

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - Senet Reeskontu (VUK 281/285): alacak
     * senetleri 657 BORÇ / 122.01 ALACAK; borç senetleri 322.01 BORÇ / 647 ALACAK.
     * {@code sourceDocumentId} = note_rediscount_runs.id. Ters kaydı {@code NOTE_REDISCOUNT_REVERSED}. */
    NOTE_REDISCOUNT_POSTED,
    NOTE_REDISCOUNT_REVERSED,

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - Yemek Çeki Firması Hakediş/Mutabakat:
     * [Banka] BORÇ (net) + 653.02 BORÇ (komisyon) + 191 BORÇ (komisyon KDV) / 108.02 ALACAK (brüt).
     * {@code sourceDocumentId} = meal_ticket_settlements.id. */
    MEAL_TICKET_SETTLEMENT_POSTED,
    MEAL_TICKET_SETTLEMENT_REVERSED,

    /** bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu. Hesap kodları koda gömülü DEĞİL,
     * posting_rules (Yevmiye Otomasyonu) üzerinden parametrik. COST_TOTAL = kalem maliyet toplamı;
     * VAT_TOTAL = SCRAP KDV 30/c düzeltmesi. SCRAP: fire/zayi + sayım eksiği + açılış(OUT).
     * SURPLUS: sayım fazlası + manuel giriş. OPENING: stok açılış (153 → 500). */
    STOCK_VOUCHER_SCRAP_APPROVED,
    STOCK_VOUCHER_SCRAP_CANCELLED,
    STOCK_VOUCHER_SURPLUS_APPROVED,
    STOCK_VOUCHER_SURPLUS_CANCELLED,
    STOCK_VOUCHER_OPENING_APPROVED,
    STOCK_VOUCHER_OPENING_CANCELLED,

    /** bkz. test.md STK-05 - konsinye nazım hesap kayıtları (ConsignmentMemoService, pathway C): fiş onay/iptali ve
     * Konsinye Sat/Al faturasının kapattığı (ve iptalde geri açtığı) değer. SALES_/PURCHASE_ öneki yevmiye
     * ekranında kaynak faturaya bağlantı verir. */
    STOCK_VOUCHER_CONSIGNMENT_APPROVED,
    STOCK_VOUCHER_CONSIGNMENT_CANCELLED,
    SALES_INVOICE_CONSIGNMENT_SETTLED,
    SALES_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED,
    PURCHASE_INVOICE_CONSIGNMENT_SETTLED,
    PURCHASE_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED
}
