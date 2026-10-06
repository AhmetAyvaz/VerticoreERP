package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CustomerDto {
    private Long id;
    private Long companyId;
    private String customerCode;
    private String companyName;
    private String taxNumber;
    private String taxOffice;
    /** Vergi Dairesi id bağlantısı (master_data_items.id). İstekte gönderilirse `taxOffice` bundan türetilir; yanıtta salt-okunur döner. */
    private Long taxOfficeId;
    private String email;
    private String phone;
    private String iban;
    private Boolean isEfaturaUser;
    private BigDecimal riskLimit;
    private Integer maxChequeTermDays;
    private String salesmanCode;
    private BigDecimal balance;
    private Boolean isActive;
    /** Nihai Tüketici (perakende) varsayılan carisi mi? Şirket başına tek. */
    private Boolean retailDefault;
    /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal/operasyonel kolonlari. */
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    private Integer paymentTermDays;
    /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `customerGroup` yerine gercek PartyGroup FK'i. */
    private Long customerGroupId;
    /** Salt-okunur (yalnizca yanitta doldurulur): grubun (ve varsa ust grubunun) insan-okur adi. */
    private String customerGroupName;
    /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU alan, entity kolonu DEĞİL; salt
     * account_mapping_rules (CARI boyutu) tablosuna açılan bir "vitrin" - bkz.
     * AccountMappingRuleService.upsertCariMapping / cariAccountCodesByPartyId. */
    private String accountCode;
    private String specialCode;
    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - KEP / MERSİS / Ticaret Sicil / e-Arşiv + fiyat boyutu. */
    private String kepAddress;
    private Boolean commercialMessageConsent;
    private LocalDate commercialMessageConsentDate;
    private LocalDate kvkkNoticeDate;
    private String mersisNo;
    private String tradeRegistryNo;
    private Boolean isEarsivUser;
    private Long defaultPriceListId;
    private String regionCode;
    private String salesChannel;
    /** Salt-okunur, hesaplanan (computed) alanlar - kaydetmede kullanilmaz (bkz. CustomerController.list()). */
    private BigDecimal availableLimit;
    private LocalDate lastTransactionDate;
    /** bkz. PROGRESS.md madde 36 - "Adresler" sekmesi artik ayri API cagrisi degil,
     * ana Kaydet istegiyle ayni payload icinde gelir (bkz. PartyAddressUpsertService). */
    private List<PartyAddressDto> addresses;
    /** bkz. GÖREV bölüm 4.A (madde 44) - "İletişim Kişileri" bölümü, adreslerle AYNI upsert deseni. */
    private List<PartyContactDto> contacts;
    /** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6 - statik tekli
     * "Banka IBAN Numarası" alanının yerine geçen dinamik "Banka Bilgileri" listesi. */
    private List<PartyBankAccountDto> bankAccounts;
    /** bkz. aynı master prompt bölüm 7 - statik tekli E-Posta/Telefon alanlarının yerine
     * geçen genel "İletişim" (departman/amaç bazlı) dinamik listesi. */
    private List<PartyCommunicationChannelDto> communicationChannels;
    /** Yalnizca liste ekraninda salt-okunur goruntuleme icin - varsayilan adresin
     * il/ilce/ulke bilgisi (bkz. CustomerController.list(), madde 36). Kaydetmede kullanilmaz. */
    private String defaultCity;
    private String defaultDistrict;
    private String defaultCountry;
}
