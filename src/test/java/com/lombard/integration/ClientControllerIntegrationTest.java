package com.lombard.integration;
import com.lombard.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ClientControllerIntegrationTest extends IntegrationTestBase {//Интеграционные тесты личного кабинета клиента на стандартном наборе данных

    @PersistenceContext
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void updateProfilePersistsNewPhone() throws Exception {
        String newPhone = "+79991112233";
        assertEquals("+79990001122", client.getPhone());
        mvc.perform(post("/client/profile").with(csrf())
                        .param("lastName", "Новиков")
                        .param("firstName", "Николай")
                        .param("email", "new@test.com")
                        .param("phone", newPhone))
                .andExpect(redirectedUrl("/client/profile"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();
        assertEquals(newPhone, clientRepository.findById(client.getId()).orElseThrow().getPhone());
    }

    // заем выдается когда клиент соглашается с условиями: это видно в истории займа,
    // а менеджеру который одобрил заявку выдача засчитывается в статистике
    @Test
    void approveThenClientAgrees_loggedAndCountedAsIssuedForManager() throws Exception {
        mvc.perform(post("/loans/" + loan.getId() + "/approve").with(csrf())
                        .with(user("admin").roles("ADMIN"))
                        .param("rate", "10")
                        .param("estimatedPrice", "5000")
                        .param("approvedAmount", "1000"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(post("/client/loans/" + loan.getId() + "/confirm").with(csrf())
                        .with(user("client1").roles("CLIENT"))
                        .param("agree", "true"))
                .andExpect(status().is3xxRedirection());

        assertEquals("Выдан", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        assertTrue(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId()).stream()
                .anyMatch(h -> "client1".equals(h.getChangedBy())
                        && h.getAction().startsWith("Клиент согласился")));
        assertEquals(1, managerStatsService.getStatsAllTime("admin").get("issued"));
    }
}
