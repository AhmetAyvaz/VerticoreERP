package com.serp.service;

import com.serp.domain.user.PermissionNode;
import com.serp.domain.user.User;
import com.serp.domain.user.UserPermissionOverride;
import com.serp.domain.user.UserRole;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.UserPermissionOverrideRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.security.rbac.PermissionCatalog;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Yetki sisteminin TEK çözümleyicisi (madde 242 adım 4 - eski {@code role_module_permissions} matrisi kaldırıldı,
 * bkz. V238). Kullanıcının izinleri = atanmış rollerinin {@code role_permissions} kayıtları + kişiye özel
 * {@link UserPermissionOverride} (granted=true ekler, false geri alır). Bu ham küme {@link PermissionCatalog}
 * hiyerarşisine göre GENİŞLETİLİR:
 * <ul>
 *   <li>ADMIN (sistem rolü) - katalogdaki TÜM izinler;</li>
 *   <li>MODULE anahtarı - o modüldeki tüm ekranlar, butonlar ve özel yetkiler;</li>
 *   <li>PAGE anahtarı - yalnızca ekranı görüntüleme;</li>
 *   <li>BUTTON/özel yetki - o işlem + bağlı olduğu ekranı görüntüleme.</li>
 * </ul>
 * Menü, frontend ({@code /api/users/me/permissions}), API koruması ({@code RbacGuardInterceptor}) ve servis içi
 * kontroller (e-Defter, fiyat override) AYNI genişletilmiş kümeye bakar.
 */
@Service
public class UserPermissionService {

    private static final String REQUEST_CACHE_PREFIX = UserPermissionService.class.getName() + ".keys.";

    private final UserRepository userRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserPermissionOverrideRepository userPermissionOverrideRepository;
    private final PermissionNodeRepository permissionNodeRepository;

    public UserPermissionService(
            UserRepository userRepository,
            UserRoleAssignmentRepository userRoleAssignmentRepository,
            RolePermissionRepository rolePermissionRepository,
            UserPermissionOverrideRepository userPermissionOverrideRepository,
            PermissionNodeRepository permissionNodeRepository) {
        this.userRepository = userRepository;
        this.userRoleAssignmentRepository = userRoleAssignmentRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userPermissionOverrideRepository = userPermissionOverrideRepository;
        this.permissionNodeRepository = permissionNodeRepository;
    }

    /** Kullanıcının fiilen sahip olduğu (genişletilmiş) izin anahtarları - aynı HTTP isteği içinde önbelleklenir. */
    @Transactional(readOnly = true)
    public Set<String> effectivePermissionKeys(Long userId) {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        String cacheKey = REQUEST_CACHE_PREFIX + userId;
        if (attrs != null) {
            @SuppressWarnings("unchecked")
            Set<String> cached = (Set<String>) attrs.getAttribute(cacheKey, RequestAttributes.SCOPE_REQUEST);
            if (cached != null) {
                return cached;
            }
        }
        Set<String> keys = computeEffectiveKeys(userId);
        if (attrs != null) {
            attrs.setAttribute(cacheKey, keys, RequestAttributes.SCOPE_REQUEST);
        }
        return keys;
    }

    public boolean hasPermission(Long userId, String permissionKey) {
        return effectivePermissionKeys(userId).contains(permissionKey);
    }

    /** Anahtarlardan en az birine sahip mi (boş liste = yalnızca yönetici). */
    public boolean hasAny(Long userId, Collection<String> keys) {
        if (isAdmin(userId)) {
            return true;
        }
        Set<String> effective = effectivePermissionKeys(userId);
        return keys.stream().anyMatch(effective::contains);
    }

    /** Modülde görüntüleyebildiği en az bir ekran/izin var mı (GraphQL modül erişimi vb.). */
    public boolean hasAnyInModule(Long userId, String moduleKey) {
        String prefix = moduleKey + ".";
        return effectivePermissionKeys(userId).stream().anyMatch(k -> k.equals(moduleKey) || k.startsWith(prefix));
    }

    public boolean isAdmin(Long userId) {
        var active = activePrincipal(userId);
        if (active != null) {
            return active.role() == UserRole.ADMIN;
        }
        return userRepository.findById(userId).map(u -> u.getRole() == UserRole.ADMIN).orElse(false);
    }

    /** Çoklu şirket: istek bağlamındaki (JWT) şirket; kullanıcının kendi oturumu değilse veya bağlam yoksa null (ev şirketi/tüm roller). */
    private static com.serp.security.AuthenticatedPrincipal activePrincipal(Long userId) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof com.serp.security.AuthenticatedPrincipal p
                && userId.equals(p.userId()) && p.companyId() != null) {
            return p;
        }
        return null;
    }

    private Set<String> computeEffectiveKeys(Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        List<PermissionCatalog.Node> catalog = PermissionCatalog.nodes();
        var active = activePrincipal(userId);
        UserRole effectiveRole = active != null ? active.role() : user.getRole();
        if (effectiveRole == UserRole.ADMIN) {
            return catalog.stream().map(PermissionCatalog.Node::key).collect(Collectors.toUnmodifiableSet());
        }
        return expand(grantedKeys(userId), catalog);
    }

    /** Rollerden + kişiye özel istisnalardan gelen HAM anahtarlar (genişletilmemiş). */
    @Transactional(readOnly = true)
    public Set<String> grantedKeys(Long userId) {
        List<Long> roleIds = userRoleAssignmentRepository.findByUserId(userId).stream()
                .map(com.serp.domain.user.UserRoleAssignment::getRoleId)
                .toList();
        var activeCtx = activePrincipal(userId);
        if (activeCtx != null && !roleIds.isEmpty()) {
            // Çoklu şirket: yalnız aktif şirketin rolleri geçerlidir.
            Set<Long> ofCompany = roleRepository.findAllById(roleIds).stream()
                    .filter(r -> activeCtx.companyId().equals(r.getCompanyId()))
                    .map(com.serp.domain.user.Role::getId)
                    .collect(Collectors.toSet());
            roleIds = roleIds.stream().filter(ofCompany::contains).toList();
        }
        Set<Long> grantedPermissionIds = rolePermissionRepository.findByRoleIdIn(roleIds).stream()
                .map(com.serp.domain.user.RolePermission::getPermissionId)
                .collect(Collectors.toCollection(HashSet::new));
        for (UserPermissionOverride override : userPermissionOverrideRepository.findByUserId(userId)) {
            if (Boolean.TRUE.equals(override.getGranted())) {
                grantedPermissionIds.add(override.getPermissionId());
            } else {
                grantedPermissionIds.remove(override.getPermissionId());
            }
        }
        if (grantedPermissionIds.isEmpty()) {
            return Set.of();
        }
        return permissionNodeRepository.findAllById(grantedPermissionIds).stream()
                .map(PermissionNode::getKey)
                .collect(Collectors.toSet());
    }

    /** Ham anahtarları katalog hiyerarşisine göre genişletir (bkz. sınıf yorumu). Katalog dışı anahtarlar korunur. */
    static Set<String> expand(Set<String> granted, List<PermissionCatalog.Node> catalog) {
        Map<String, PermissionCatalog.Node> byKey = new HashMap<>();
        for (PermissionCatalog.Node n : catalog) {
            byKey.put(n.key(), n);
        }
        Set<String> out = new HashSet<>(granted);
        for (String key : granted) {
            PermissionCatalog.Node node = byKey.get(key);
            if (node == null) {
                continue;
            }
            switch (node.level()) {
                case "MODULE" -> catalog.stream()
                        .filter(n -> n.module().equals(node.module()))
                        .forEach(n -> out.add(n.key()));
                case "BUTTON" -> {
                    if (node.parentKey() != null) {
                        out.add(node.parentKey());
                    }
                }
                default -> {
                    // PAGE: yalnızca görüntüleme
                }
            }
        }
        return Set.copyOf(out);
    }
}
