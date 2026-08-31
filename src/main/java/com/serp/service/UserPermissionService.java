package com.serp.service;

import com.serp.domain.user.User;
import com.serp.domain.user.UserPermissionOverride;
import com.serp.domain.user.UserRole;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.UserPermissionOverrideRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A/9.B - YENİ, dinamik 4 seviyeli izin ağacının fiili çözümleyicisi
 * (bkz. Role/PermissionNode/RolePermission/UserRoleAssignment/UserPermissionOverride sınıf
 * yorumları - mevcut {@link PermissionService}/{@code RbacGuardInterceptor} RBAC katmanından
 * TAMAMEN BAĞIMSIZ, PARALEL bir sistem). Çözümleme sırası: (1) ADMIN her zaman TÜM izinlere
 * sahiptir (PermissionService#hasPermission ile AYNI "fail-open for admin" ilkesi); (2) kişiye
 * özel {@link UserPermissionOverride} varsa (granted alanı) rol izninin ÜZERİNE yazar; (3) aksi
 * halde kullanıcının atanmış rollerinden HERHANGİ birinin bu izne sahip olması yeterlidir.
 */
@Service
public class UserPermissionService {

    private final UserRepository userRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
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

    /** bkz. GÖREV bölüm 9.A "Canlı Yetki Özet Paneli" - kullanıcının fiilen sahip olduğu TÜM
     * izin anahtarlarının kümesi (frontend `hasPermission('BTN_KEY')` bu kümeye bakar). */
    @Transactional(readOnly = true)
    public Set<String> effectivePermissionKeys(Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        Set<String> allKeys = permissionNodeRepository.findAll().stream()
                .map(com.serp.domain.user.PermissionNode::getKey)
                .collect(Collectors.toSet());
        if (user.getRole() == UserRole.ADMIN) {
            return allKeys;
        }

        List<Long> roleIds = userRoleAssignmentRepository.findByUserId(userId).stream()
                .map(com.serp.domain.user.UserRoleAssignment::getRoleId)
                .toList();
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

        var byId = permissionNodeRepository.findAll().stream()
                .collect(Collectors.toMap(com.serp.domain.user.PermissionNode::getId, p -> p));
        return grantedPermissionIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .map(com.serp.domain.user.PermissionNode::getKey)
                .collect(Collectors.toSet());
    }

    public boolean hasPermission(Long userId, String permissionKey) {
        return effectivePermissionKeys(userId).contains(permissionKey);
    }

    /**
     * bkz. PROGRESS madde 115 QA bulgusu (FINDING-9) - {@code RbacGuardInterceptor}'ın ESKİ
     * {@code role_module_permissions} denetimine EK olarak bu YENİ dinamik izin ağacını da
     * onurlandırması için (union / "herhangi biri izin veriyorsa geç"). Böylece yeni Rol
     * Yönetimi ekranından yapılan granular atamalar GERÇEK API erişimini de etkiler.
     *
     * <p>{@code RbacGuardInterceptor} yalnızca MODÜL granülerliğinde çalıştığından (sayfa/buton
     * değil), eşleme kaçınılmaz olarak yaklaşıktır. Kural:
     * <ul>
     *   <li><b>MODULE düğümü</b> grant'ı ({@code keys.contains(moduleKey)}) → TÜM seviyeler
     *       (VIEW/EDIT/APPROVE) - kasıtlı verilebilecek en geniş yetki.</li>
     *   <li>Yalnızca <b>alt düğüm</b> ({@code moduleKey + "."} önekli PAGE/BUTTON) grant'ı:
     *       VIEW ve EDIT verilir (o modülü "yöneten" bir role sayfa anahtarı atamak yazma
     *       anlamına gelir; ayrıca eski davranışta HR gibi guard'sız modüllerde herkes
     *       yazabiliyordu - regresyon olmasın). APPROVE ise YALNIZCA modül düğümü veya
     *       açık {@code .APPROVE}/{@code .POST} buton anahtarıyla verilir.</li>
     * </ul>
     * Bilinmeyen/eşleşmeyen → false.
     */
    public boolean grantsModuleAccess(Long userId, String moduleKey, com.serp.domain.user.PermissionLevel level) {
        if (moduleKey == null) {
            return false;
        }
        Set<String> keys = effectivePermissionKeys(userId);
        if (keys.contains(moduleKey)) {
            return true;
        }
        String prefix = moduleKey + ".";
        if (level == com.serp.domain.user.PermissionLevel.APPROVE) {
            return keys.stream().anyMatch(k -> k.startsWith(prefix) && (k.endsWith(".APPROVE") || k.endsWith(".POST")));
        }
        // VIEW + EDIT: modüle ait herhangi bir alt anahtar yeterli.
        return keys.stream().anyMatch(k -> k.startsWith(prefix));
    }
}
