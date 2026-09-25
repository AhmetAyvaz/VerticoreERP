package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.repository.ChartOfAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Hesap kodu verilmeyen cari kartı için 120/320 altında sıradaki alt hesap açılır. */
@SpringBootTest
@Transactional
class PartyAccountProvisionerTest {

    @Autowired PartyAccountProvisioner provisioner;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;

    @Test
    void createsNextSubAccountUnderParent() {
        String first = provisioner.createSubAccount(1L, "120", "Yıldız Süpermarket Ltd. Şti.");
        String second = provisioner.createSubAccount(1L, "120", "Bereket Market A.Ş.");
        assertThat(first).startsWith("120.");
        assertThat(Integer.parseInt(second.substring(4))).isEqualTo(Integer.parseInt(first.substring(4)) + 1);
        var acc = chartOfAccountRepository.findByCompanyIdAndAccountCode(1L, first).orElseThrow();
        assertThat(acc.getIsSelectable()).isTrue();
        assertThat(acc.getParentCode()).isEqualTo("120");
    }

    @Test
    void returnsNullWhenParentMissing() {
        assertThat(provisioner.createSubAccount(1L, "999", "X")).isNull();
    }
}
