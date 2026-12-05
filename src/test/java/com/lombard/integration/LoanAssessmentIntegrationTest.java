package com.lombard.integration;
import com.lombard.model.Notification;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockUser(username = "admin", roles = "ADMIN")
class LoanAssessmentIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    void approvingUpdatedDescriptionPersistsChangesAndNotifiesBorrower() throws Exception {
        mvc.perform(post("/loans/{id}/approve", loan.getId()).with(csrf())
                        .param("estimatedPrice", "7000").param("rate", "10").param("approvedAmount", "1500")
                        .param("collateralName", " Камера ").param("collateralDescription", " С объективом "))
                .andExpect(redirectedUrl("/loans/" + loan.getId()))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        var item = collateralRepository.findById(collateral.getId()).orElseThrow();
        assertThat(item.getName()).isEqualTo("Камера");
        assertThat(item.getDescription()).isEqualTo("С объективом");
        assertThat(item.getEstimatedPrice()).isEqualByComparingTo("7000");
        var messages = notificationService.findByUser(clientUser.getId());
        assertThat(messages).extracting(Notification::getEventType)
                .containsExactlyInAnyOrder("LOAN_APPROVED", "LOAN_CHANGED");
        assertThat(messages).filteredOn(n -> n.getEventType().equals("LOAN_CHANGED")).singleElement()
                .satisfies(n -> assertThat(n.getArg2()).contains("Камера", "С объективом"));
    }

    @Test
    void invalidTermsLeaveApplicationPending() throws Exception {
        rejectTerms("150", "5000", "1000");
        rejectTerms("abc", "5000", "1000");
        rejectTerms("10", "0", "1000");
        rejectTerms("10", "5000", "0");
        rejectTerms("10", "5000", "5001");
        entityManager.flush();
        entityManager.clear();
        var stored = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo("В ожидании");
        assertThat(stored.getAgreedAmount()).isNull();
        assertThat(notificationService.findByUser(clientUser.getId())).isEmpty();
    }

    private void rejectTerms(String rate, String price, String amount) throws Exception {
        mvc.perform(post("/loans/{id}/approve", loan.getId()).with(csrf())
                        .param("estimatedPrice", price).param("rate", rate).param("approvedAmount", amount))
                .andExpect(redirectedUrl("/loans/" + loan.getId() + "/approve"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void staffCanFindApplicationByBorrowerOrPledge() throws Exception {
        checkSearch("date_asc", client.getFullName());
        checkSearch("amount_desc", client.getClientNumber());
        checkSearch("amount_asc", collateral.getItemNumber());
        checkSearch("status", loan.getLoanNumber());
        mvc.perform(get("/loans").param("clientName", "absent"))
                .andExpect(status().isOk()).andExpect(model().attribute("loans", empty()));
    }

    private void checkSearch(String sort, String term) throws Exception {
        mvc.perform(get("/loans").param("clientName", term).param("sort", sort))
                .andExpect(status().isOk()).andExpect(model().attribute("loans", contains(loan)));
    }

    @ParameterizedTest
    @CsvSource({"approve, Закрыт", "withdraw, Выдан", "extend, Закрыт", "delete, Выдан"})
    void staffCannotApplyActionInAnIncompatibleState(String action, String initialStatus) throws Exception {
        loan.setStatus(initialStatus);
        mvc.perform(post("/loans/{id}/{action}", loan.getId(), action).with(csrf())
                        .param("rate", "10").param("estimatedPrice", "5000").param("approvedAmount", "1000"))
                .andExpect(redirectedUrl("/loans/" + loan.getId()))
                .andExpect(flash().attributeExists("error"));
        entityManager.flush();
        entityManager.clear();
        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo(initialStatus);
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).isEmpty();
    }

    @Test
    void missingApplicationCannotBeApproved() throws Exception {
        mvc.perform(get("/loans/{id}", -1)).andExpect(redirectedUrl("/loans"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(get("/loans/{id}/approve", -1)).andExpect(redirectedUrl("/loans"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/loans/{id}/approve", -1).with(csrf())
                        .param("rate", "10").param("estimatedPrice", "5000").param("approvedAmount", "1000"))
                .andExpect(redirectedUrl("/loans"))
                .andExpect(flash().attributeExists("error"));
        assertThat(loanRepository.count()).isEqualTo(1);
    }
}
