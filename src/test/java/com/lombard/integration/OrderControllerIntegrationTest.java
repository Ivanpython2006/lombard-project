package com.lombard.integration;
import com.lombard.model.*;
import com.lombard.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class OrderControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты заказов клиента

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void customerSearchesPurchasedItemsAndSortsPreviousOrders() throws Exception {
        Order second = new Order();
        second.setClient(client);
        second.setOrderNumber("O200");
        second.setTotalAmount(java.math.BigDecimal.TEN);
        second.setDeliveryType("PICKUP");
        second.setCreatedAt(order.getCreatedAt().minusDays(1));
        second.getItems().add(new OrderItem(second, loan, "Камера", java.math.BigDecimal.TEN));
        orderRepository.save(second);

        checkList("Камера", "total", second);
        checkList("O", "total", second, order);
        checkList("O", "date_asc", second, order);
        checkList("O", "date_desc", order, second);
        checkList("O", "number", order, second);
    }

    private void checkList(String query, String sort, Order... expected) throws Exception {
        mvc.perform(get("/client/orders").param("delivery", "PICKUP").param("query", query).param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(model().attribute("orders", org.hamcrest.Matchers.contains(expected)));
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void orderDetails_notFound_redirects() throws Exception {
        mvc.perform(get("/client/orders/99999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
    }
}
