package com.serp.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.UserRepository;
import com.serp.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bir controller icinde yakalanmamis bir istisnanin (orn. DB NOT NULL
 * ihlali) 401 olarak yanlislikla maskelenmedigini dogrular (bkz. SS15 ek
 * gorev 16 dogrulamasi sirasinda bulunan gercek hata): Spring Boot'un
 * varsayilan /error yolu SecurityConfig'te permitAll degildi ve
 * JwtAuthenticationFilter ERROR dispatch'inde calismadigindan gercek 500/
 * 400 hatalari 401 gorunuyordu. Asil duzeltme GlobalExceptionHandler'daki
 * genel Exception yakalayicisidir.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    void unhandledExceptionDuringRequestIsNotMisreportedAsUnauthorized() throws Exception {
        User user = new User();
        user.setCompanyId(1L);
        user.setUsername("exception.test.user");
        user.setFullName("Exception Test");
        user.setRole(UserRole.ADMIN);
        String token = jwtService.generateToken(userRepository.save(user), null);

        // warehouseType gecersiz bir enum degeri -> IllegalArgumentException fırlatir.
        mockMvc.perform(post("/api/inventory/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"warehouseName\":\"Test\",\"warehouseType\":\"GECERSIZ\"}"))
                .andExpect(status().isBadRequest());
    }

    /** bkz. test.md KAT-MUHASEBE-06 - zorunlu bir {@code @RequestParam} olmadan çağrılan uç
     * (ör. Muavin Defter accountCode'suz) 500 yerine 400 dönmeli. */
    @Test
    void missingRequiredRequestParamIsBadRequestNotServerError() throws Exception {
        User user = new User();
        user.setCompanyId(1L);
        user.setUsername("missing.param.user");
        user.setFullName("Missing Param");
        user.setRole(UserRole.ADMIN);
        String token = jwtService.generateToken(userRepository.save(user), null);

        mockMvc.perform(get("/api/accounting/reports/ledger")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }
}
