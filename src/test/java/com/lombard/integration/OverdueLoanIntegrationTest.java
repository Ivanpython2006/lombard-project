package com.lombard.integration;

import com.lombard.model.Notification;
import com.lombard.service.OverdueLoanScheduler;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class OverdueLoanIntegrationTest extends IntegrationTestBase {

    @Autowired
    private OverdueLoanScheduler scheduler;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        createDefaultData();
        loan.setStatus("Выдан");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void sendsOneReminderEvenWhenTheJobRunsTwice(int daysLeft) {
        loan.setDueDate(LocalDate.now().plusDays(daysLeft));

        scheduler.checkOverdueLoans();
        scheduler.checkOverdueLoans();
        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("Выдан");
        assertThat(notificationService.findByUser(clientUser.getId()))
                .extracting(Notification::getEventType).containsExactly("LOAN_REMINDER");
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).hasSize(1);
    }

    @Test
    void marksLoanOverdueAndLaterTransfersCollateralToWarehouse() {
        loan.setDueDate(LocalDate.now().minusDays(1));
        scheduler.checkOverdueLoans();
        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("Просрочен");

        loan.setDueDate(LocalDate.now().minusDays(30));
        scheduler.checkOverdueLoans();
        scheduler.checkOverdueLoans();
        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("На складе");
        assertThat(notificationService.findByUser(clientUser.getId()))
                .extracting(Notification::getEventType)
                .containsExactlyInAnyOrder("LOAN_OVERDUE", "LOAN_ON_WAREHOUSE");
        assertThat(notificationService.findByUser(admin.getId()))
                .extracting(Notification::getEventType)
                .containsExactlyInAnyOrder("LOAN_OVERDUE_STAFF", "LOAN_ON_WAREHOUSE_STAFF");
        assertThat(loanHistoryRepository.findByLoanIdOrderByChangedAtDesc(loan.getId())).hasSize(2);
    }
}
