package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.security.rbac.ApiPermissionResolver;
import com.serp.security.rbac.ApiPermissionResolver.Kind;
import com.serp.security.rbac.ApiPermissionResolver.Requirement;
import com.serp.security.rbac.PermissionCatalog;
import com.serp.service.MenuService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Tek izin kataloğunun eksiksizliği (madde 242 adım 4): uygulamadaki HER REST ucu bir izne çözülür ("katalogda
 * tanımsız → yalnız yönetici" varsayılanına düşen uç kalmaz), çözülen her anahtar katalogda vardır ve her menü
 * girdisi bir ekrana bağlıdır. Yeni bir ekran/uç kataloğa eklenmeden bu test kırılır.
 */
@SpringBootTest
class RbacCatalogCoverageTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapping;

    private static final Set<String> CATALOG_KEYS = PermissionCatalog.nodes().stream()
            .map(PermissionCatalog.Node::key).collect(Collectors.toSet());

    @Test
    void everyRestEndpointResolvesToAnExistingPermission() {
        List<String> problems = new ArrayList<>();
        mapping.getHandlerMethods().forEach((info, handler) -> {
            var methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                String uri = pattern.replaceAll("\\{[^}]+}", "1");
                for (var m : methods.isEmpty() ? Set.of(org.springframework.web.bind.annotation.RequestMethod.GET) : methods) {
                    Requirement req = ApiPermissionResolver.resolve(m.name(), uri, Map.of("entity", "CUSTOMERS"));
                    String where = m.name() + " " + pattern + " (" + handler.getBeanType().getSimpleName() + ")";
                    if (req.kind() == Kind.ANY_OF && req.keys().isEmpty()) {
                        problems.add("katalogda tanımsız: " + where);
                    }
                    for (String key : req.keys()) {
                        if (!CATALOG_KEYS.contains(key)) {
                            problems.add("olmayan izin " + key + ": " + where);
                        }
                    }
                }
            }
        });
        assertThat(problems).as("izne çözülemeyen REST uçları").isEmpty();
    }

    @Test
    void everyMenuEntryIsBoundToACatalogPage() {
        List<String> unbound = MenuService.allRoutes().stream()
                .filter(route -> !"/system/companies".equals(route)) // platform yöneticisi - izin ağacı dışı
                .filter(route -> MenuService.permissionKeyFor(route) == null)
                .toList();
        assertThat(unbound).as("izin kataloğunda ekranı olmayan menü girdileri").isEmpty();
    }

    @Test
    void catalogKeysAreUniqueAndFitTheTable() {
        List<PermissionCatalog.Node> nodes = PermissionCatalog.nodes();
        assertThat(nodes.stream().map(PermissionCatalog.Node::key).distinct().count()).isEqualTo(nodes.size());
        assertThat(nodes).allSatisfy(n -> {
            assertThat(n.key().length()).isLessThanOrEqualTo(100);
            assertThat(n.label().length()).isLessThanOrEqualTo(200);
        });
    }
}
