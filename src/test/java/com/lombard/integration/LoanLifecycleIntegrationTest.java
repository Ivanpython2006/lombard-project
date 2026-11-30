package com.lombard.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.hamcrest.Matchers.containsString;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.time.LocalDate;
import com.lombard.model.Loan;
import com.lombard.model.Notification;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockUser(username = "client1", roles = "CLIENT")
class LoanLifecycleIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @ParameterizedTest
    @CsvSource({
            "-2, due, Просрочено на 2 дня, Overdue by 2 days",
            "0, amount, Последний день, Last day",
            "1, status, Остался 1 день, 1 day left",
            "5, due, Осталось 5 дней, 5 days left",
            "21, amount, Осталось 21 день, 21 days left"
    })
    void loanListShowsLocalizedDeadline(int days, String sort, String russian, String english) throws Exception {
        loan.setStatus("Выдан");
        loan.setDueDate(LocalDate.now().plusDays(days));
        mvc.perform(get("/client/loans")
                        .param("query", collateral.getItemNumber()).param("sort", sort).param("status", "Выдан"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("totalItems", 1))
                .andExpect(content().string(containsString(russian)))
                .andExpect(content().string(containsString(english)));
    }

    @Test
    void customerCanDeclineOfferAndExportTheirLoan() throws Exception {
        loan.setStatus("Ожидает подтверждения");
        mvc.perform(post("/client/loans/{id}/confirm", loan.getId()).with(csrf()).param("agree", "false"))
                .andExpect(redirectedUrl("/client/loans"))
                .andExpect(flash().attributeExists("success"));
        entityManager.flush();
        entityManager.clear();
        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("Отклонен");
        mvc.perform(get("/client/loans/export"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Отклонен")));
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    void applicationCanBeApprovedAcceptedAndRepaid() throws Exception {
        mvc.perform(post("/client/loans/new").with(csrf())
                        .param("amount", "800")
                        .param("months", "3")
                        .param("collateralName", "Камера")
                        .param("collateralDescription", "С объективом")
                        .param("agreedAmount", "500000"))
                .andExpect(redirectedUrl("/client/loans"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        Loan application = loanRepository.findByClientId(client.getId()).stream()
                .filter(it -> !it.getId().equals(loan.getId())).findFirst().orElseThrow();
        assertThat(application.getAgreedAmount()).isNull();
        assertThat(application.getCollaterals()).singleElement()
                .satisfies(item -> assertThat(item.getName()).isEqualTo("Камера"));

        mvc.perform(post("/loans/{id}/approve", application.getId())
                        .with(user("admin").roles("ADMIN")).with(csrf())
                        .param("rate", "10")
                        .param("estimatedPrice", "2000")
                        .param("approvedAmount", "900"))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/client/loans/{id}/confirm", application.getId()).with(csrf())
                        .param("agree", "true"))
                .andExpect(redirectedUrl("/client/loans"))
                .andExpect(flash().attributeExists("success"));
        assertThat(application.getStatus()).isEqualTo("Выдан");

        mvc.perform(post("/client/loans/{id}/repay", application.getId()).with(csrf()))
                .andExpect(redirectedUrl("/client/loans"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        Loan repaid = loanRepository.findById(application.getId()).orElseThrow();
        assertThat(repaid.getStatus()).isEqualTo("Закрыт");
        assertThat(repaid.getAmount()).isEqualByComparingTo("800");
        assertThat(repaid.getAgreedAmount()).isEqualByComparingTo("900");
        assertThat(accountService.findByClientId(client.getId()).getBalance()).isEqualByComparingTo("99010");
        assertThat(notificationService.findByUser(clientUser.getId()))
                .extracting(Notification::getEventType).contains("LOAN_CREATED", "LOAN_AGREED", "LOAN_REPAID");
    }

    @Test
    void customerCanCancelAnApplicationBeforeApproval() throws Exception {
        mvc.perform(post("/client/loans/{id}/cancel", loan.getId()).with(csrf()))
                .andExpect(redirectedUrl("/client/loans"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("Отменена");
        assertThat(notificationService.findByUser(clientUser.getId()))
                .extracting(Notification::getEventType).containsExactly("LOAN_CANCELLED");
    }
}
