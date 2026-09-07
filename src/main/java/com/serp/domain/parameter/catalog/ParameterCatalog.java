package com.serp.domain.parameter.catalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * bkz. test.md FP-01 / §14 - kod tarafından tanımlı parametre kataloğu. {@code ScreenRegistry}
 * ile aynı idiom: DB tablosu YOK, salt kod içi değişmez liste; yazma anında doğrulanır ve
 * salt-okunur bir uç noktayla ({@code GET /api/settings/parameter-catalog}) frontend'e sunulur.
 *
 * <p>Kullanıcı YALNIZCA katalogdaki bir key'e değer atayabilir. Bir key'in gerçekten bir
 * davranışı yönetmesi için {@code consumedBy} listesinde en az bir tüketici sınıf bulunmalıdır;
 * boş liste = "bağlanmamış" (UI rozeti + geliştirici TODO).
 */
public final class ParameterCatalog {

    private ParameterCatalog() {}

    /** Modül başına partial listelerin birleşimi (tanım sırası korunur). */
    public static final List<ParameterDefinition> ALL = Stream.of(
                    SalesParameters.LIST,
                    PurchaseParameters.LIST,
                    InventoryParameters.LIST,
                    FinanceParameters.LIST,
                    AccountingParameters.LIST,
                    HrParameters.LIST,
                    SystemParameters.LIST,
                    EdefterParameters.LIST)
            .flatMap(List::stream)
            .toList();

    private static final Map<String, ParameterDefinition> BY_KEY;

    static {
        Map<String, ParameterDefinition> map = new LinkedHashMap<>();
        for (ParameterDefinition def : ALL) {
            if (map.putIfAbsent(def.key(), def) != null) {
                throw new IllegalStateException("Parametre kataloğunda yinelenen key: " + def.key());
            }
        }
        BY_KEY = Map.copyOf(map);
    }

    /**
     * Tam eşleşme; yoksa runtime'da string birleştirmeyle üretilen key'ler için
     * {@link ParameterFamily} şablonundan sentezlenmiş tanım.
     */
    public static Optional<ParameterDefinition> byKey(String key) {
        ParameterDefinition exact = BY_KEY.get(key);
        if (exact != null) {
            return Optional.of(exact);
        }
        return ParameterFamily.synthesize(key);
    }

    /** Katalogda açıkça listelenen key'ler (aile sentezi HARİÇ). */
    public static boolean isExplicit(String key) {
        return BY_KEY.containsKey(key);
    }

    public static boolean isKnown(String key) {
        return BY_KEY.containsKey(key) || ParameterFamily.isFamilyKey(key);
    }

    public static List<ParameterDefinition> forModule(ParameterModule module) {
        return ALL.stream().filter(d -> d.module() == module).toList();
    }

    public static List<ParameterDefinition> forModule(String module) {
        ParameterModule m;
        try {
            m = ParameterModule.valueOf(module);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        return forModule(m);
    }
}
