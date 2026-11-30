package com.lombard.integration;

import com.lombard.config.DataInitializer;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Интеграционные тесты работы с займами: одобрение статусы продление отзыв удаление. Все проверки на стандартном наборе данных (заем L100 «В ожидании»)

class LoanControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void staffCanEditPendingLoanTerms() throws Exception {
        LocalDate due = LocalDate.now().plusMonths(3);
        mvc.perform(get("/loans/{id}/edit", loan.getId()))
                .andExpect(status().isOk());
        mvc.perform(post("/loans/{id}/edit", loan.getId()).with(csrf())
                        .param("amount", "1500").param("rate", "12").param("dueDate", due.toString()))
                .andExpect(redirectedUrl("/loans/" + loan.getId()))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        var updated = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(updated.getAmount()).isEqualByComparingTo("1500");
        assertThat(updated.getRate()).isEqualByComparingTo("12");
        assertThat(updated.getDueDate()).isEqualTo(due);
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"amount, 0", "amount, 5001", "rate, 101", "dueDate, invalid", "dueDate, 2000-01-01", "status, Выдан"})
    @WithMockUser(username = "admin", roles = "ADMIN")
    void invalidEditLeavesPendingLoanUnchanged(String field, String value) throws Exception {
        mvc.perform(post("/loans/{id}/edit", loan.getId()).with(csrf()).param(field, value))
                .andExpect(redirectedUrl("/loans/" + loan.getId() + "/edit"))
                .andExpect(flash().attributeExists("error"));

        entityManager.flush();
        entityManager.clear();

        var stored = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(stored.getAmount()).isEqualByComparingTo("1000");
        assertThat(stored.getStatus()).isEqualTo("В ожидании");
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).isEmpty();
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void loanPages_asAdmin_openExpectedViews() throws Exception {
        mvc.perform(get("/loans")).andExpect(status().isOk());
        mvc.perform(get("/loans/" + loan.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("loan_details"));
        mvc.perform(get("/loans/" + loan.getId() + "/approve"))
                .andExpect(status().isOk())
                .andExpect(view().name("loan_approve"));
    }

    // текст вместо номера займа в адресе - это страница 404, а не ошибка сервера 500
    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void loanDetails_textInsteadOfId_returns404() throws Exception {
        mvc.perform(get("/loans/abc"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void export_returnsCsv() throws Exception {
        mvc.perform(get("/loans/export")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void approveThenReject_persistsBothTransitions() throws Exception {
        mvc.perform(post("/loans/" + loan.getId() + "/approve").with(csrf())
                .param("rate", "10")
                .param("estimatedPrice", "5000")
                .param("approvedAmount", "1000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Ожидает подтверждения", loanRepository.findById(loan.getId()).orElseThrow().getStatus());

        mvc.perform(post("/loans/" + loan.getId() + "/status").with(csrf())
                .param("status", "Отклонен"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Отклонен", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void loansList_asClient_forbidden() throws Exception {
        mvc.perform(get("/loans"))
                .andExpect(status().isForbidden());
    }

    // после одобрения заем ждет согласия клиента
    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void approve_validForm_waitsForClientConfirmation() throws Exception {
        mvc.perform(post("/loans/" + loan.getId() + "/approve").with(csrf())
                        .param("rate", "15.5")
                        .param("estimatedPrice", "40000")
                        .param("approvedAmount", "5000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Ожидает подтверждения",
                loanRepository.findById(loan.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void approve_badRate_redirects() throws Exception {
        mvc.perform(post("/loans/" + loan.getId() + "/approve").with(csrf())
                        .param("rate", "150").param("estimatedPrice", "40000")
                        .param("approvedAmount", "5000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void changeStatus_toRejected_savedToDatabase() throws Exception {
        mvc.perform(post("/loans/" + loan.getId() + "/status").with(csrf())
                        .param("status", "Отклонен"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Отклонен", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void changeStatus_fromClosed_notAllowed() throws Exception {
        loan.setStatus("Закрыт");
        loanRepository.save(loan);
        mvc.perform(post("/loans/" + loan.getId() + "/status").with(csrf())
                        .param("status", "Выдан"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void extend_threeMonths_dueDateMoved() throws Exception {
        loan.setStatus("Выдан");
        loanRepository.save(loan);
        LocalDate oldDue = loan.getDueDate();
        mvc.perform(post("/loans/" + loan.getId() + "/extend").with(csrf())
                        .param("months", "3"))
                .andExpect(status().is3xxRedirection());
        assertEquals(oldDue.plusMonths(3),
                loanRepository.findById(loan.getId()).orElseThrow().getDueDate());
    }

    // кнопка «Отозвать предложение» ведет на отдельный обработчик отзыва, а не на смену статуса
    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void pendingOffer_showsWithdrawButtonAndCanBeWithdrawn() throws Exception {
        loan.setStatus("Ожидает подтверждения");
        loanRepository.save(loan);
        mvc.perform(get("/loans/" + loan.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/loans/" + loan.getId() + "/withdraw")));
        mvc.perform(post("/loans/" + loan.getId() + "/withdraw").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Отклонен", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
    }

    // старый заем в статусе «Одобрен» при запуске переводится в «Ожидает подтверждения»
    // и дальше с ним можно работать как обычно (например, отозвать предложение)
    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void legacyApprovedLoan_migratedOnStartup_canBeWithdrawn() throws Exception {
        loan.setStatus("Одобрен");
        loanRepository.save(loan);

        new DataInitializer().migrateLegacyApprovedLoans(loanRepository).run();

        assertEquals("Ожидает подтверждения",
                loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        mvc.perform(post("/loans/" + loan.getId() + "/withdraw").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals("Отклонен", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void delete_loan_removedFromDatabase() throws Exception {
        collateralRepository.deleteAll();

        mvc.perform(post("/loans/" + loan.getId() + "/delete").with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertEquals(0, loanRepository.count());
    }

}
