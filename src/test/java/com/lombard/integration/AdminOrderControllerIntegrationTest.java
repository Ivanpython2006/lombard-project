package com.lombard.integration;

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

    @ParameterizedTest
    @ValueSource(strings = {"number", "client", "total", "date_asc", "date_desc"})
    void listFiltersPersistedOrders(String sort) throws Exception {
        Order delivered = new Order();
        delivered.setClient(client);
        delivered.setOrderNumber("O101");
        delivered.setTotalAmount(order.getTotalAmount());
        delivered.setStatus("Доставлен");
        delivered.setDeliveryType("DELIVERY");
        delivered.setContactPhone(order.getContactPhone());
        orderRepository.save(delivered);

        mvc.perform(get("/admin/orders")
                        .param("status", "Оплачен").param("delivery", "PICKUP")
                        .param("query", order.getOrderNumber()).param("sort", sort))
                .andExpect(view().name("admin_orders"))
                .andExpect(model().attribute("orders", contains(order)));
    }

    private org.springframework.test.web.servlet.ResultActions updateStatus(String status) throws Exception {
        return mvc.perform(post("/admin/orders/{id}/status", order.getId()).with(csrf())
                        .param("status", status))
                .andExpect(redirectedUrl("/admin/orders/" + order.getId()));
    }
}
