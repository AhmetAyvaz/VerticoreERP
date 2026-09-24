package com.serp.service;

import com.serp.domain.common.PartyType;
import com.serp.domain.parameter.FieldDefinition;
import com.serp.domain.parameter.FieldScope;
import com.serp.repository.CategoryRepository;
import com.serp.repository.FieldDefinitionRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.PartyGroupRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - Kurulum ekranindaki "Alan
 * Ayarlari"nda tanimlanan kurallari (zorunluluk, min/max, tam uzunluk,
 * format) gercek Create/Update isteklerinde dogrulayan jenerik servis.
 * UI'da alani gizlemek tek basina yeterli degildir (API dogrudan
 * cagrilabilir) - bu yuzden ayni kurallar burada tekrar zorlanir.
 *
 * Cagiran controller/service, entity'ye ozgu DTO alanlarini field_key'e
 * eslemekten sorumludur (orn. "risk_limiti" -> dto.getRiskLimit()) - bu
 * servis yalnizca field_definitions kurallarini bu Map uzerinde uygular.
 *
 * Not (partial update): bu projedeki PUT uc noktalari sparse JSON PATCH
 * degil, DTO'nun tamamini yeniden gonderen "full replace" semantigi
 * kullanir (bkz. CustomerController vb.) - bu yuzden "alan DTO'da
 * gonderilmemis" ile "alan null gonderilmis" JSON seviyesinde ayirt
 * edilemez. validateUpdate bu nedenle yalnizca `values` Map'inde KEY'i
 * bulunan alanlari kontrol eder (cagiran, o an formda gosterilmeyen/
 * degismeyen alanlari Map'e hic koymayarak partial-update niyetini
 * ifade edebilir); anahtari varsa degeri null/bos olsa da zorunluluk
 * kontrolu calisir.
 *
 * Scope ayrimi: bir ekranin HEADER alanlari (fatura basligi gibi tek
 * kayit) ile LINE_ITEM alanlari (kalem tablosu, birden fazla satir) ayni
 * screen_key altinda ama farkli field_scope'ta yasar. Header dogrulamasi
 * yalnizca HEADER kapsamli alanlari kontrol eder - aksi halde bir
 * ekranda hem HEADER hem LINE_ITEM alani "zorunlu" ise, header Map'inde
 * bulunmayan (cunku kalemde yasayan) bir alan sahte bir "eksik alan"
 * hatasi firlatirdi. Kalem satirlari validateLineItemCreate ile HER
 * satir icin ayri ayri dogrulanir (bkz. cagiran controller'daki dongu).
 */
@Service
public class FieldDefinitionValidationService {

    private final FieldDefinitionRepository fieldDefinitionRepository;
    private final MasterDataItemRepository masterDataItemRepository;
    private final PartyGroupRepository partyGroupRepository;
    private final CategoryRepository categoryRepository;
    private final com.serp.repository.ProductTypeRepository productTypeRepository;
    private final com.serp.repository.UnitRepository unitRepository;

    public FieldDefinitionValidationService(
            FieldDefinitionRepository fieldDefinitionRepository,
            MasterDataItemRepository masterDataItemRepository,
            PartyGroupRepository partyGroupRepository,
            CategoryRepository categoryRepository,
            com.serp.repository.ProductTypeRepository productTypeRepository,
            com.serp.repository.UnitRepository unitRepository) {
        this.unitRepository = unitRepository;
        this.productTypeRepository = productTypeRepository;
        this.fieldDefinitionRepository = fieldDefinitionRepository;
        this.masterDataItemRepository = masterDataItemRepository;
        this.partyGroupRepository = partyGroupRepository;
        this.categoryRepository = categoryRepository;
    }

    public void validateCreate(Long companyId, String screenKey, Map<String, Object> values) {
        runAllCollectingErrors(activeFields(companyId, screenKey, FieldScope.HEADER),
                f -> validateField(companyId, f, values, true));
    }

    public void validateUpdate(Long companyId, String screenKey, Map<String, Object> values) {
        runAllCollectingErrors(activeFields(companyId, screenKey, FieldScope.HEADER),
                f -> {
                    if (values.containsKey(f.getFieldKey())) {
                        validateField(companyId, f, values, true);
                    }
                });
    }

    /** Bir kalem/satir (LINE_ITEM kapsamli alanlar) icin - her satir icin ayri cagrilir. */
    public void validateLineItemCreate(Long companyId, String screenKey, Map<String, Object> values) {
        runAllCollectingErrors(activeFields(companyId, screenKey, FieldScope.LINE_ITEM),
                f -> validateField(companyId, f, values, true));
    }

    /** bkz. test.md SAT-05 - eskiden ilk alanda `throw` edip DURUYORDU; kullanıcı/entegrasyon
     * hatayı tek tek, deneme-yanılmayla keşfediyordu. Artık TÜM alanlar kontrol edilir, tüm
     * ihlaller TEK bir istisnada (";" ile ayrılmış) birlikte döner - davranış değişikliği
     * yalnızca "kaç istisna" ile ilgili, her alanın KENDİ doğrulama kuralı (zorunlu/min/max/
     * format/dropdown) AYNI kalır. */
    private void runAllCollectingErrors(List<FieldDefinition> fields, java.util.function.Consumer<FieldDefinition> check) {
        List<String> errors = new java.util.ArrayList<>();
        for (FieldDefinition f : fields) {
            try {
                check.accept(f);
            } catch (IllegalArgumentException e) {
                errors.add(e.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
    }

    private List<FieldDefinition> activeFields(Long companyId, String screenKey, FieldScope scope) {
        return fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyAndIsDeletedFalseOrderByDisplayOrderAsc(companyId, screenKey)
                .stream()
                .filter(f -> Boolean.TRUE.equals(f.getIsActive()))
                .filter(f -> f.getFieldScope() == scope)
                .toList();
    }

    private void validateField(Long companyId, FieldDefinition f, Map<String, Object> values, boolean checkRequired) {
        Object rawValue = values.get(f.getFieldKey());
        boolean empty = rawValue == null || (rawValue instanceof String s && s.isBlank());

        if (checkRequired && effectiveRequired(f, values) && empty) {
            throw new IllegalArgumentException(f.getFieldLabel() + " alani zorunludur");
        }
        if (empty) {
            return;
        }

        switch (f.getFieldType()) {
            case NUMBER -> validateNumber(f, rawValue);
            case TEXT -> validateText(f, rawValue);
            case DATE -> validateFormatPattern(f, rawValue);
            case DROPDOWN -> validateDropdown(companyId, f, rawValue);
        }
    }

    /**
     * bkz. V11 (conditional_on_field_key/conditional_length_required) - Bireysel/Kurumsal (TCKN/VKN)
     * turu kosullu zorunluluk kurallari icin. Referans alan (ayni Map icinde) dolu ise, onun DEGER
     * UZUNLUGU conditional_length_required'e esit mi diye bakilir ve bu, statik is_required'in YERINE
     * gecer. Referans alan bos/Map'te yoksa (henuz bilinmiyor) statik is_required'e dusulur - guvenli
     * varsayilan (orn. tax_number girilmeden once tax_office yine de zorunlu gorunur).
     */
    private boolean effectiveRequired(FieldDefinition f, Map<String, Object> values) {
        String conditionalOn = f.getConditionalOnFieldKey();
        if (conditionalOn == null || conditionalOn.isBlank() || f.getConditionalLengthRequired() == null) {
            return Boolean.TRUE.equals(f.getIsRequired());
        }
        Object referencedValue = values.get(conditionalOn);
        if (referencedValue == null || referencedValue.toString().isBlank()) {
            return Boolean.TRUE.equals(f.getIsRequired());
        }
        return referencedValue.toString().length() == f.getConditionalLengthRequired();
    }

    private void validateNumber(FieldDefinition f, Object rawValue) {
        BigDecimal value;
        try {
            value = new BigDecimal(rawValue.toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(f.getFieldLabel() + " sayisal bir değer olmalıdır");
        }
        if (f.getMinValue() != null && value.compareTo(f.getMinValue()) < 0) {
            throw new IllegalArgumentException(f.getFieldLabel() + " en az " + f.getMinValue() + " olmalidir");
        }
        if (f.getMaxValue() != null && value.compareTo(f.getMaxValue()) > 0) {
            throw new IllegalArgumentException(f.getFieldLabel() + " en fazla " + f.getMaxValue() + " olabilir");
        }
    }

    private void validateText(FieldDefinition f, Object rawValue) {
        String value = rawValue.toString();
        if (f.getExactLength() != null && value.length() != f.getExactLength()) {
            throw new IllegalArgumentException(f.getFieldLabel() + " tam olarak " + f.getExactLength() + " karakter olmalıdır");
        }
        validateFormatPattern(f, rawValue);
    }

    private void validateFormatPattern(FieldDefinition f, Object rawValue) {
        String pattern = f.getFormatPattern();
        if (pattern == null || pattern.isBlank()) {
            return;
        }
        try {
            if (!Pattern.matches(pattern, rawValue.toString())) {
                throw new IllegalArgumentException(f.getFieldLabel() + " beklenen formata uymuyor: " + pattern);
            }
        } catch (java.util.regex.PatternSyntaxException e) {
            // format_pattern regex degil (orn. "dd.MM.yyyy" gibi bir tarih deseni ifadesi) - dogrulama atlanir.
        }
    }

    private static final String MASTER_DATA_PREFIX = "MASTER:";
    private static final String PARTY_GROUP_PREFIX = "PARTY_GROUP:";
    private static final String CATEGORY_PREFIX = "CATEGORY:";
    /** Ürün Tip Listesi (product_types.code) - kullanıcı tanımlı tipler sabit listeyle reddedilmesin. */
    private static final String PRODUCT_TYPE_PREFIX = "PRODUCT_TYPE:";
    private static final String UNIT_PREFIX = "UNIT:";

    /**
     * bkz. PROGRESS.md madde 34 - KDV orani/Birim gibi sayisal alanlar da artik
     * DROPDOWN olabiliyor (orn. vat_rate secenekleri "0,1,10,20"). BigDecimal'in
     * JSON'dan gelirken tasidigi olcek ("20" vs "20.00") string esitligini
     * kirabilir - bu yuzden hem duz string hem sayisal (BigDecimal) karsilastirma
     * denenir; herhangi biri eslesirse gecerli sayilir.
     *
     * bkz. PROGRESS.md madde 38 (V17) - dropdown_options 'MASTER:<CATEGORY>'
     * seklindeyse (orn. 'MASTER:CURRENCY'), secenekler bu string'i BOLMEK yerine
     * master_data_items tablosundan CANLI, o an AKTIF olan satirlarin
     * code'undan (code yoksa name'inden) okunur - Kurulum'dan yeni bir
     * secenek eklendiginde/pasife alindiginda backend dogrulamasi field_definitions
     * hic guncellenmeden otomatik senkron kalir.
     */
    private void validateDropdown(Long companyId, FieldDefinition f, Object rawValue) {
        if (f.getDropdownOptions() == null || f.getDropdownOptions().isBlank()) {
            return;
        }
        String value = rawValue.toString();

        // bkz. GÖREV bölüm 1-2/3 - customer_group_id/supplier_group_id/category_id artik
        // serbest metin/isim degil, gercek bir FK ID'si secer (PartyGroup/Category). 'MASTER:'
        // sentinel'inin ADI/kodu string-eslesen desenden farkli olarak, burada gonderilen
        // deger bir ID'dir ve ilgili tabloda VAR + silinmemis olup olmadigi kontrol edilir
        // (aktif/pasif olmasi sart degil - bkz. GÖREV bölüm 3.C.2, pasif kategori sadece YENI
        // secimlerde UI'da gizlenir, mevcut atamayi API seviyesinde gecersiz kilmaz).
        if (f.getDropdownOptions().startsWith(PARTY_GROUP_PREFIX)) {
            String partyType = f.getDropdownOptions().substring(PARTY_GROUP_PREFIX.length());
            Long id = parseId(f, value);
            boolean exists = partyGroupRepository
                    .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(id, companyId, PartyType.valueOf(partyType))
                    .isPresent();
            if (!exists) {
                throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
            }
            return;
        }

        if (f.getDropdownOptions().startsWith(UNIT_PREFIX)) {
            // Birim Tanımlama kataloğu (pasif birim de geçerli - mevcut ürünün birimi sonradan pasife alınabilir).
            if (!unitRepository.existsByCompanyIdAndCodeIgnoreCase(companyId, value)) {
                throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
            }
            return;
        }

        if (f.getDropdownOptions().startsWith(PRODUCT_TYPE_PREFIX)) {
            // Pasif tip de geçerlidir (mevcut ürünün tipi sonradan pasife alınabilir); silinmiş olmamalı.
            if (!productTypeRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(companyId, value)) {
                throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
            }
            return;
        }

        if (f.getDropdownOptions().startsWith(CATEGORY_PREFIX)) {
            Long id = parseId(f, value);
            boolean exists = categoryRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId).isPresent();
            if (!exists) {
                throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
            }
            return;
        }

        if (f.getDropdownOptions().startsWith(MASTER_DATA_PREFIX)) {
            String category = f.getDropdownOptions().substring(MASTER_DATA_PREFIX.length());
            boolean matches = masterDataItemRepository
                    .findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(companyId, category)
                    .stream()
                    .map(m -> m.getCode() != null && !m.getCode().isBlank() ? m.getCode() : m.getName())
                    .anyMatch(o -> o.equals(value) || numericEquals(o, value));
            if (!matches) {
                throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
            }
            return;
        }

        List<String> options = List.of(f.getDropdownOptions().split(","));
        boolean matches = options.stream().map(String::trim).anyMatch(o -> o.equals(value) || numericEquals(o, value));
        if (!matches) {
            throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır: " + f.getDropdownOptions());
        }
    }

    private Long parseId(FieldDefinition f, String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalıdır");
        }
    }

    private boolean numericEquals(String a, String b) {
        try {
            return new BigDecimal(a).compareTo(new BigDecimal(b)) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
