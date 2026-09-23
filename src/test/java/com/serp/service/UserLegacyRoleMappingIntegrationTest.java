package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.domain.user.Role;
import com.serp.domain.user.UserRole;
import com.serp.repository.RoleRepository;
import com.serp.repository.UserRepository;
import com.serp.web.dto.UserDto;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md SIS-04 - yalnızca özel rol atanan kullanıcıya eskiden sessizce SATIS_PERSONELI yazılıyor, kullanıcı
 * admin'in seçmediği o rolün eski (role_module_permissions) yetkilerini kazanıyordu.
 */
@SpringBootTest
@Transactional
class UserLegacyRoleMappingIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Qa!Str0ngPassw0rd#2026";

    @Autowired UserService userService;
    @Autowired RoleRepository roleRepository;
    @Autowired UserRepository userRepository;
    @Autowired PermissionService permissionService;

    private final long seq = System.nanoTime() % 1_000_000;

    private Role customRole(String code) {
        Role r = new Role();
        r.setCompanyId(COMPANY);
        r.setCode(code + "_" + seq);
        r.setName("Özel " + code);
        r.setIsSystem(false);
        r.setCreatedAt(LocalDateTime.now());
        return roleRepository.saveAndFlush(r);
    }

    private Role systemRole(String code) {
        return roleRepository.findByCompanyIdOrderByNameAsc(COMPANY).stream()
                .filter(r -> code.equals(r.getCode()) && Boolean.TRUE.equals(r.getIsSystem()))
                .findFirst().orElseThrow();
    }

    private UserRole createUserWithRoles(List<Long> roleIds) {
        UserDto req = new UserDto();
        req.setUsername("sis04_" + seq + "_" + roleIds.hashCode());
        req.setFullName("SIS-04 Test");
        req.setPassword(PASSWORD);
        req.setRoleIds(roleIds);
        UserDto created = userService.createWithTempPassword(COMPANY, req);
        return userRepository.findById(created.getId()).orElseThrow().getRole();
    }

    @Test
    void customRoleOnly_becomesStandard_andGetsNoLegacySalesRepPermissions() {
        UserRole role = createUserWithRoles(List.of(customRole("DEPO_SAYIMCI").getId()));

        assertThat(role).isEqualTo(UserRole.STANDARD);
        // Şirket 1'in eski matrisinde SATIS_PERSONELI -> PRICING:VIEW var; STANDARD'ın hiçbir satırı yok.
        assertThat(permissionService.hasPermission(COMPANY, UserRole.SATIS_PERSONELI, ErpModule.PRICING, PermissionLevel.VIEW))
                .isTrue();
        assertThat(permissionService.hasPermission(COMPANY, role, ErpModule.PRICING, PermissionLevel.VIEW)).isFalse();
    }

    @Test
    void customRoleNamedLikeSystemRole_isNotMappedToIt() {
        // Özel rolün kodu kullanıcı adlandırmasından gelir; enum'la aynı başlasa bile yetki eşlemesi yapılmaz.
        UserRole role = createUserWithRoles(List.of(customRole("KASIYER").getId()));
        assertThat(role).isEqualTo(UserRole.STANDARD);
    }

    @Test
    void mixedRoles_pickMostPrivilegedSystemRole() {
        Long custom = customRole("OZEL").getId();
        assertThat(createUserWithRoles(List.of(custom, systemRole("KASIYER").getId()))).isEqualTo(UserRole.KASIYER);
        assertThat(createUserWithRoles(List.of(systemRole("KASIYER").getId(), custom, systemRole("MANAGER").getId())))
                .isEqualTo(UserRole.MANAGER);
    }
}
