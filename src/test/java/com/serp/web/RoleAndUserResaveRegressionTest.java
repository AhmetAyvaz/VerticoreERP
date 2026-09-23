package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.Role;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.security.JwtService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rol ve İzin Yönetimi / Kullanıcı düzenleme "yeniden kaydet" regresyonları (madde 242 adım 4 sırasında ekran
 * gezgini testiyle bulundu): (1) izni olan bir rolün izinlerini kaydetmek transaction dışındaki türetilmiş silme
 * yüzünden 500 veriyordu; (2) aynı izin/rol yeniden kaydedilince Hibernate INSERT'leri DELETE'lerden önce
 * çalıştırdığı için tekil kısıt çakışıyor, "Veri bütünlüğü ihlali" (400) dönüyordu - kullanıcıyı rolünü değiştirmeden
 * kaydetmek bile başarısızdı.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoleAndUserResaveRegressionTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired RolePermissionRepository rolePermissionRepository;
    @Autowired UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Autowired PermissionNodeRepository permissionNodeRepository;
    @Autowired JwtService jwtService;

    private final long seq = System.nanoTime() % 1_000_000;

    private String adminToken() {
        User user = new User();
        user.setCompanyId(1L);
        user.setUsername("resave.admin." + seq);
        user.setRole(UserRole.ADMIN);
        return "Bearer " + jwtService.generateToken(userRepository.save(user), null);
    }

    @Test
    void rolePermissions_canBeSavedRepeatedlyWithTheSameSelection() throws Exception {
        String token = adminToken();
        Role role = new Role();
        role.setCompanyId(1L);
        role.setCode("RESAVE_" + seq);
        role.setName("Resave " + seq);
        role.setIsSystem(false);
        role.setCreatedAt(LocalDateTime.now());
        role = roleRepository.save(role);
        long p1 = permissionNodeRepository.findByKey("SALES.CUSTOMERS").orElseThrow().getId();
        long p2 = permissionNodeRepository.findByKey("SALES.CUSTOMERS.UPDATE").orElseThrow().getId();
        String body = "{\"permissionIds\":[" + p1 + "," + p2 + "]}";

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(put("/api/roles/" + role.getId() + "/permissions").header("Authorization", token)
                            .contentType("application/json").content(body))
                    .andExpect(status().isOk());
            rolePermissionRepository.flush(); // bekleyen INSERT'leri zorla - eski kodda tekil kısıt burada patlıyordu
        }
        assertThat(rolePermissionRepository.findByRoleId(role.getId())).hasSize(2);
    }

    @Test
    void user_canBeSavedWithoutChangingRoles() throws Exception {
        String token = adminToken();
        Role kasiyer = roleRepository.findByCompanyIdOrderByNameAsc(1L).stream()
                .filter(r -> "KASIYER".equals(r.getCode())).findFirst().orElseThrow();
        User u = new User();
        u.setCompanyId(1L);
        u.setUsername("resave.user." + seq);
        u.setFullName("Resave");
        u.setRole(UserRole.KASIYER);
        u = userRepository.save(u);
        String body = "{\"username\":\"" + u.getUsername() + "\",\"fullName\":\"Resave Değişti\",\"roleIds\":[" + kasiyer.getId() + "]}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(put("/api/users/" + u.getId()).header("Authorization", token)
                            .contentType("application/json").content(body))
                    .andExpect(status().isOk());
            userRoleAssignmentRepository.flush();
        }
        assertThat(userRoleAssignmentRepository.findByUserId(u.getId())).hasSize(1);
    }
}
