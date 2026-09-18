package com.serp.web;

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
 * bkz. PROGRESS madde 240 - "Yevmiye Otomasyonu" mimari denetimi sırasında canlı Chrome'da
 * bulunan gerçek bulgu: {@link PostingRuleController#KNOWN_ACCOUNT_TOKENS} elle bakımlı bir
 * liste - madde 235 ({@code {PRODUCT_SUBACCOUNT_xxx}}, Stok Hesap Bağlantısı) ve "Hesap
 * Eşleştirme Kuralları" Faz 1 ({@code {PARTY_OVERRIDE_ACCOUNT_120}}/{@code {_320}}, Cari Hesap
 * Bağlantısı) eklendiğinde bu listeye YANSITILMAMIŞTI - motor (PostingRuleEngine/router'lar) bu
 * token'ları GERÇEKTEN destekliyordu ama Yevmiye Otomasyonu ekranından bu token'ları KULLANAN
 * (ör. "Vadeli Satış Faturası" gibi EN ÇOK kullanılan) kurallardan biri düzenlenip
 * kaydedilmeye çalışılsa "Geçersiz Hesap Kodu" (409) hatası alınırdı - motor çalışıyor, ama
 * KURULUM EKRANI üzerinden dokunulamıyordu. Bu test hem düzeltmeyi kilitler hem de gerçekten
 * BİLİNMEYEN bir kodun hâlâ reddedildiğini (validasyonun tamamen devre dışı kalmadığını)
 * doğrular.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Madde240PostingRuleTokenValidationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;

    private long seq = System.nanoTime() % 100000;

    private String adminToken() {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername("m240.admin." + (seq++));
        user.setFullName("Madde240 Test Admin");
        user.setRole(UserRole.ADMIN);
        return jwtService.generateToken(userRepository.save(user), null);
    }

    private String ruleJson(String name, String debitAccount, String creditAccount) {
        return """
                {"name":"%s","eventType":"SALES_INVOICE_APPROVED","priority":99,"isActive":true,
                 "lines":[
                    {"accountCode":"%s","side":"DEBIT","amountBasis":"GRAND_TOTAL","lineOrder":1},
                    {"accountCode":"%s","side":"CREDIT","amountBasis":"GRAND_TOTAL","lineOrder":2}
                 ]}
                """.formatted(name, debitAccount, creditAccount);
    }

    @Test
    void customerOverrideAccountToken_isAcceptedOnSave() throws Exception {
        mockMvc.perform(post("/api/accounting/posting-rules")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType("application/json")
                        .content(ruleJson("M240 Test - Cari Override", "{PARTY_OVERRIDE_ACCOUNT_120}", "100.01")))
                .andExpect(status().isOk());
    }

    @Test
    void supplierOverrideAccountToken_isAcceptedOnSave() throws Exception {
        mockMvc.perform(post("/api/accounting/posting-rules")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType("application/json")
                        .content(ruleJson("M240 Test - Tedarikci Override", "100.01", "{PARTY_OVERRIDE_ACCOUNT_320}")))
                .andExpect(status().isOk());
    }

    @Test
    void productSubAccountToken_isAcceptedOnSave() throws Exception {
        mockMvc.perform(post("/api/accounting/posting-rules")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType("application/json")
                        .content(ruleJson("M240 Test - Stok Override", "{PRODUCT_SUBACCOUNT_153}", "100.01")))
                .andExpect(status().isOk());
    }

    @Test
    void specialTaxSubAccountToken_isAcceptedOnSave() throws Exception {
        mockMvc.perform(post("/api/accounting/posting-rules")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType("application/json")
                        .content(ruleJson("M240 Test - OTV Override", "100.01", "{SPECIAL_TAX_SUBACCOUNT_360}")))
                .andExpect(status().isOk());
    }

    /** bkz. sınıf yorumu - düzeltme, GERÇEKTEN bilinmeyen bir kodu reddetme yeteneğini
     * BOZMAMALI (validasyon tamamen devre dışı bırakılmadı, sadece eksik token'lar eklendi). */
    @Test
    void unknownToken_isStillRejected() throws Exception {
        mockMvc.perform(post("/api/accounting/posting-rules")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType("application/json")
                        .content(ruleJson("M240 Test - Gecersiz", "{UYDURMA_TOKEN}", "100.01")))
                .andExpect(status().isConflict());
    }
}
