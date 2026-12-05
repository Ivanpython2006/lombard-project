package com.lombard.integration;
import com.lombard.model.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WarehouseControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты склада

    @Autowired
    private EntityManager entityManager;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deletingStockKeepsHistoricalOrderDetails() throws Exception {
        Order previousOrder = new Order();
        previousOrder.setClient(loan.getClient());
        previousOrder.setTotalAmount(new BigDecimal("5000"));
        previousOrder.setDeliveryType("PICKUP");
        previousOrder.setContactPhone("+79990001122");
        previousOrder.getItems().add(new OrderItem(previousOrder, loan, "Товар", new BigDecimal("5000")));
        orderService.save(previousOrder);

        mvc.perform(post("/admin/warehouse/{id}/delete", loan.getId()).with(csrf()))
                .andExpect(redirectedUrl("/admin/warehouse"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(loan.getId())).isEmpty();
        Order savedOrder = orderRepository.findById(previousOrder.getId()).orElseThrow();
        assertThat(savedOrder.getItems()).singleElement().satisfies(item -> {
            assertThat(item.getLoan()).isNull();
            assertThat(item.getItemName()).isEqualTo("Товар");
            assertThat(item.getItemNumber()).isEqualTo("M100");
            assertThat(item.getItemDescription()).isEqualTo("desc");
            assertThat(item.getItemPrice()).isEqualByComparingTo("5000");
        });
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
        loan.setStatus("На складе");
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void staffEditsStockItemAndPublishesItForSale() throws Exception {
        mvc.perform(post("/admin/warehouse/{id}/save", loan.getId()).with(csrf())
                        .param("itemName", "Телевизор").param("price", "10000"))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/admin/warehouse/{id}/publish", loan.getId()).with(csrf())
                        .param("price", "9500"))
                .andExpect(flash().attributeExists("success"));
        entityManager.flush();
        entityManager.clear();

        Loan published = loanRepository.findById(loan.getId()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo("На продаже");
        Collateral item = published.getCollaterals().get(0);
        assertThat(item.getName()).isEqualTo("Телевизор");
        assertThat(item.getEstimatedPrice()).isEqualByComparingTo("9500");
    }
}
