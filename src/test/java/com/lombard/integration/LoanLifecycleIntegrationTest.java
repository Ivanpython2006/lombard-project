package com.lombard.integration;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.hamcrest.Matchers.containsString;
import com.lombard.model.Client;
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

    @Test
    void customerSeesDueAndOverdueLoansInTheirOwnList() throws Exception {
        loan.setStatus("Выдан");
        loan.setDueDate(LocalDate.now());
        Loan overdue = new Loan();
        overdue.setAmount(loan.getAmount());
        overdue.setCreatedDate(LocalDate.now().minusMonths(1));
        overdue.setDueDate(LocalDate.now().minusDays(2));
        overdue.setClient(client);
        overdue.setStatus("Просрочен");
        loanService.save(overdue);

        mvc.perform(get("/client/loans").param("sort", "due"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("loans", org.hamcrest.Matchers.contains(overdue, loan)))
                .andExpect(content().string(containsString("Последний день")))
                .andExpect(content().string(containsString("Просрочено на 2 дня")));
    }

    @Test
    void customerCannotViewOrActOnAnotherBorrowersLoan() throws Exception {
        Client other = clientService.save(new Client("Другой клиент", "+79992223344"));
        loan.setClient(other);
        mvc.perform(get("/loans/{id}", loan.getId()))
                .andExpect(redirectedUrl("/client/loans")).andExpect(flash().attributeExists("error"));
        mvc.perform(post("/client/loans/{id}/cancel", loan.getId()).with(csrf()))
                .andExpect(flash().attributeExists("error"));
        loan.setStatus("Ожидает подтверждения");
        mvc.perform(post("/client/loans/{id}/confirm", loan.getId()).with(csrf()).param("agree", "true"))
                .andExpect(flash().attributeExists("error"));
        loan.setStatus("Выдан");
        mvc.perform(post("/client/loans/{id}/repay", loan.getId()).with(csrf()))
                .andExpect(flash().attributeExists("error"));
        entityManager.flush();
        entityManager.clear();
        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("Выдан");
        assertThat(accountService.getHistory(account.getId())).isEmpty();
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
