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
public class SupplierDto {
    private Long id;
    private Long companyId;
    private String supplierCode;
    private String companyName;
    private String taxNumber;
    private String taxOffice;
    /** Vergi Dairesi id bağlantısı (master_data_items.id). İstekte gönderilirse `taxOffice` bundan türetilir; yanıtta salt-okunur döner. */
    private Long taxOfficeId;
    private String email;
    private String phone;
    private Boolean isEfaturaUser;
    private String iban;
    private BigDecimal balance;
    private Boolean isActive;
    /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal/satin alma kolonlari. */
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    private Integer paymentTermDays;
    private String specialCode;
    /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `supplierCategory` yerine gercek PartyGroup FK'i. */
    private Long supplierGroupId;
    /** Salt-okunur (yalnizca yanitta doldurulur): grubun insan-okur adi. */
    private String supplierGroupName;
    /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU alan, entity kolonu DEĞİL; salt
     * account_mapping_rules (CARI boyutu) tablosuna açılan bir "vitrin" - bkz.
     * AccountMappingRuleService.upsertCariMapping / cariAccountCodesByPartyId. */
    private String accountCode;
    private String abcClass;
    private Integer leadTimeDays;
    private String purchasingOwner;
    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - KEP / MERSİS / Ticaret Sicil + MOQ. */
    private String kepAddress;
    private String mersisNo;
    private String tradeRegistryNo;
    private java.math.BigDecimal minOrderQty;
    /** Salt-okunur, hesaplanan (computed) alan - kaydetmede kullanilmaz (bkz. SupplierController.list()). */
    private LocalDate lastTransactionDate;
    /** bkz. PROGRESS.md madde 36 - "Adresler" sekmesi artik ayri API cagrisi degil,
     * ana Kaydet istegiyle ayni payload icinde gelir (bkz. PartyAddressUpsertService). */
    private List<PartyAddressDto> addresses;
    /** bkz. GÖREV bölüm 4.A (madde 44) - "İletişim Kişileri" bölümü, adreslerle AYNI upsert deseni. */
    private List<PartyContactDto> contacts;
    /** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7 - bkz. CustomerDto. */
    private List<PartyBankAccountDto> bankAccounts;
    private List<PartyCommunicationChannelDto> communicationChannels;
    /** Yalnizca liste ekraninda salt-okunur goruntuleme icin - bkz. CustomerDto. */
    private String defaultCity;
    private String defaultDistrict;
    private String defaultCountry;
}
