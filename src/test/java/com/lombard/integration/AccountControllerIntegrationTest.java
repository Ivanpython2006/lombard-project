package com.lombard.integration;

import java.math.BigDecimal;
import org.springframework.security.test.context.support.WithMockUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockUser(username = "client1", roles = "CLIENT")
class AccountControllerIntegrationTest extends IntegrationTestBase {

    @BeforeEach
    void setUp() {
        createDefaultData();
        account.setBalance(BigDecimal.ZERO);
    }

    @Test
    void depositAndWithdrawalAppearInBalanceAndHistory() throws Exception {
        mvc.perform(post("/client/account/deposit").with(csrf()).param("amount", "5000"))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/client/account/withdraw").with(csrf()).param("amount", "1000"))
                .andExpect(flash().attributeExists("success"));
        assertThat(accountService.findByClientId(client.getId()).getBalance()).isEqualByComparingTo("4000");
        assertThat(accountService.getHistory(account.getId()))
                .extracting(tx -> tx.getType()).containsExactlyInAnyOrder("DEPOSIT", "WITHDRAW");
    }

    @Test
    void invalidOperationsLeaveEmptyAccountUnchanged() throws Exception {
        mvc.perform(post("/client/account/deposit").with(csrf()).param("amount", "-10"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/client/account/withdraw").with(csrf()).param("amount", "ошибка"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/client/account/withdraw").with(csrf()).param("amount", "999"))
                .andExpect(redirectedUrl("/client/account")).andExpect(flash().attributeExists("error"));
        assertThat(accountService.getHistory(account.getId())).isEmpty();
        assertThat(accountService.findByClientId(client.getId()).getBalance()).isEqualByComparingTo("0");
    }
}
