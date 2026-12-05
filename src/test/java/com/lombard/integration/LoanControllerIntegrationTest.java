package com.lombard.integration;
import com.lombard.config.DataInitializer;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LoanControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты работы с займами: одобрение статусы продление отзыв удаление. Все проверки на стандартном наборе данных (заем L100 «В ожидании»)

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

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void invalidEditLeavesPendingLoanUnchanged() throws Exception {
        rejectEdit("amount", "0");
        rejectEdit("amount", "5001");
        rejectEdit("rate", "101");
        rejectEdit("dueDate", "invalid");
        rejectEdit("dueDate", "2000-01-01");
        rejectEdit("status", "Выдан");

        entityManager.flush();
        entityManager.clear();

        var stored = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(stored.getAmount()).isEqualByComparingTo("1000");
        assertThat(stored.getStatus()).isEqualTo("В ожидании");
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).isEmpty();
    }

    private void rejectEdit(String field, String value) throws Exception {
        mvc.perform(post("/loans/{id}/edit", loan.getId()).with(csrf()).param(field, value))
                .andExpect(redirectedUrl("/loans/" + loan.getId() + "/edit"))
                .andExpect(flash().attributeExists("error"));
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void staffCanReviewAndExportLoans() throws Exception {
        mvc.perform(get("/loans")).andExpect(status().isOk());
        mvc.perform(get("/loans/" + loan.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("loan_details"));
        mvc.perform(get("/loans/" + loan.getId() + "/approve"))
                .andExpect(status().isOk())
                .andExpect(view().name("loan_approve"));

        mvc.perform(get("/loans/export")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void loanDetails_textInsteadOfId_returns404() throws Exception { // текст вместо номера займа в адресе (это страница 404 а не ошибка сервера 500)
        mvc.perform(get("/loans/abc"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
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
    void extensionReactivatesOverdueLoan() throws Exception {
        LocalDate oldDue = LocalDate.now().minusDays(1);
        loan.setDueDate(oldDue);
        loan.setStatus("Просрочен");
        mvc.perform(post("/loans/{id}/extend", loan.getId()).with(csrf()).param("months", "0"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/loans/" + loan.getId() + "/extend").with(csrf())
                        .param("months", "3"))
                .andExpect(status().is3xxRedirection());
        assertEquals("Выдан", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        assertEquals(oldDue.plusMonths(3),
                loanRepository.findById(loan.getId()).orElseThrow().getDueDate());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void legacyApprovedLoan_migratedOnStartup_canBeWithdrawn() throws Exception { // старый заем в статусе «Одобрен» при запуске переводится в «Ожидает подтверждения и дальше с ним можно работать как обычно (например отозвать предложение)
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
