package com.lombard.integration;
import com.lombard.model.Client;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.lombard.model.Notification;
import com.lombard.model.Order;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockUser(username = "admin", roles = "ADMIN")
class AdminOrderControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    void staffCanAssembleAndDeliverAnOrder() throws Exception {
        mvc.perform(get("/admin/orders/{id}", order.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin_order_details"));
        updateStatus("Собран").andExpect(flash().attributeExists("success"));
        updateStatus("Доставлен").andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo("Доставлен");
        assertThat(notificationService.findByUser(clientUser.getId()))
                .extracting(Notification::getEventType)
                .containsExactlyInAnyOrder("ORDER_ASSEMBLED", "ORDER_DELIVERED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Доставлен", "Неизвестный"})
    void rejectedStatusLeavesOrderAndNotificationsUnchanged(String status) throws Exception {
        updateStatus(status).andExpect(flash().attributeExists("error"));

        entityManager.flush();
        entityManager.clear();

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo("Оплачен");
        assertThat(notificationService.findByUser(clientUser.getId())).isEmpty();
    }

    @Test
    void listFiltersAndSortsOrders() throws Exception {
        LocalDateTime reference = LocalDateTime.of(2026, 1, 10, 12, 0);
        order.setCreatedAt(reference);
        Client anna = clientService.save(new Client("Анна", "+79992223344"));
        Client vera = clientService.save(new Client("Вера", "+79993334455"));
        saveOrder("O101", anna, 100, reference.minusDays(1), "Оплачен", "PICKUP");
        saveOrder("O102", vera, 50, reference.plusDays(1), "Оплачен", "PICKUP");

        saveOrder("O103", client, 300, reference, "Доставлен", "PICKUP");
        saveOrder("O104", client, 400, reference, "Оплачен", "DELIVERY");
        saveOrder("O999", client, 500, reference, "Оплачен", "PICKUP");
        entityManager.flush();
        entityManager.clear();

        checkOrderList("number",   "O100", "O101", "O102");
        checkOrderList("client",   "O101", "O102", "O100");
        checkOrderList("total",    "O102", "O101", "O100");
        checkOrderList("date_asc", "O101", "O100", "O102");
        checkOrderList("date_desc", "O102", "O100", "O101");
    }

    private void checkOrderList(String sort, String first, String second, String third) throws Exception {
        mvc.perform(get("/admin/orders")
                        .param("status", "Оплачен").param("delivery", "PICKUP")
                        .param("query", "O10").param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(view().name("admin_orders"))
                .andExpect(model().attribute("orders", contains(
                        hasProperty("orderNumber", is(first)),
                        hasProperty("orderNumber", is(second)),
                        hasProperty("orderNumber", is(third)))));
    }

    private void saveOrder(String number, Client buyer, int total, LocalDateTime date, String status, String delivery) {
        Order record = new Order();
        record.setOrderNumber(number);
        record.setClient(buyer);
        record.setTotalAmount(BigDecimal.valueOf(total));
        record.setCreatedAt(date);
        record.setStatus(status);
        record.setDeliveryType(delivery);
        orderRepository.save(record);
    }

    private org.springframework.test.web.servlet.ResultActions updateStatus(String status) throws Exception {
        return mvc.perform(post("/admin/orders/{id}/status", order.getId()).with(csrf())
                        .param("status", status))
                .andExpect(redirectedUrl("/admin/orders/" + order.getId()));
    }
}
