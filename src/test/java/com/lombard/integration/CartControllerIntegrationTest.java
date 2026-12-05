package com.lombard.integration;

import com.lombard.model.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Интеграционные тесты корзины и оформления заказа

class CartControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        createDefaultData();
        orderRepository.delete(order);
        loan.setStatus("На продаже");
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void customerAddsItemOnceAndRemovesIt() throws Exception {
        mvc.perform(post("/client/cart/add/{id}", loan.getId()).with(csrf()))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/client/cart/add/{id}", loan.getId()).with(csrf()))
                .andExpect(flash().attribute("error", "Товар уже в корзине"));
        mvc.perform(get("/client/cart")).andExpect(status().isOk())
                .andExpect(model().attribute("canPay", true))
                .andExpect(model().attribute("total", org.hamcrest.Matchers.comparesEqualTo(new BigDecimal("5000"))));
        CartItem ci = cartItemRepository.findByClientIdAndLoanId(client.getId(), loan.getId()).orElseThrow();

        mvc.perform(post("/client/cart/remove/" + ci.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertEquals(0, cartItemRepository.count());
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void checkout_emptyCart_redirects() throws Exception {
        mvc.perform(post("/client/cart/checkout").with(csrf())
                        .param("deliveryType", "PICKUP")
                        .param("contactPhone", "+79990001122"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
    }

    // после оплаты появляется заказ а корзина очищается
    @Test
    @WithMockUser(username = "client1", roles = "CLIENT")
    void deliveryOrderCanBeCancelledAndRefunded() throws Exception {
        mvc.perform(post("/shop/{id}/add-to-cart", loan.getId()).with(csrf()))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/client/cart/checkout").with(csrf())
                        .param("deliveryType", "DELIVERY").param("contactPhone", "ошибка"))
                .andExpect(redirectedUrl("/client/cart")).andExpect(flash().attributeExists("error"));
        mvc.perform(post("/client/cart/checkout").with(csrf())
                        .param("deliveryType", "DELIVERY").param("contactPhone", "+79990001122"))
                .andExpect(redirectedUrl("/client/cart"))
                .andExpect(flash().attribute("error", "Заполните адрес доставки: город, улица, дом"));
        assertEquals(0, orderRepository.count());
        assertEquals(0, new BigDecimal("100000").compareTo(accountService.findByClientId(client.getId()).getBalance()));

        mvc.perform(post("/client/cart/checkout").with(csrf())
                        .param("deliveryType", "DELIVERY")
                        .param("contactPhone", "+79990001122")
                        .param("city", "Москва")
                        .param("street", "Финансовая")
                        .param("building", "15"))
                .andExpect(redirectedUrlPattern("/client/orders/*"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        Order purchased = orderRepository.findByClientIdOrderByCreatedAtDesc(client.getId()).get(0);
        assertEquals("Москва", purchased.getAddressCity());
        assertEquals("Товар", purchased.getItems().get(0).getItemName());
        assertEquals(0, new BigDecimal("5000").compareTo(purchased.getItems().get(0).getItemPrice()));
        assertEquals("Куплен", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        assertEquals(0, new BigDecimal("95000").compareTo(accountService.findByClientId(client.getId()).getBalance()));
        assertEquals(0, cartItemRepository.count());

        mvc.perform(post("/admin/orders/{id}/status", purchased.getId())
                        .with(user("manager").roles("MANAGER")).with(csrf())
                        .param("status", "Отменён"))
                .andExpect(redirectedUrl("/admin/orders/" + purchased.getId()))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertEquals("Отменён", orderRepository.findById(purchased.getId()).orElseThrow().getStatus());
        assertEquals("На продаже", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        assertEquals(0, new BigDecimal("100000").compareTo(accountService.findByClientId(client.getId()).getBalance()));
    }

    @Test
    @WithMockUser(username = "client1", roles = "CLIENT")
    void checkoutWithInsufficientFundsKeepsCartAndInventory() throws Exception {
        accountService.withdraw(client.getId(), new BigDecimal("99000"), "Снятие");
        cartItemRepository.save(new CartItem(client, loan));

        mvc.perform(post("/client/cart/checkout").with(csrf())
                        .param("deliveryType", "PICKUP")
                        .param("contactPhone", "+79990001122"))
                .andExpect(redirectedUrl("/client/cart"))
                .andExpect(flash().attributeExists("error"));

        entityManager.flush();
        entityManager.clear();

        assertEquals(0, orderRepository.count());
        assertEquals(1, cartItemRepository.count());
        assertEquals("На продаже", loanRepository.findById(loan.getId()).orElseThrow().getStatus());
        assertEquals(0, new BigDecimal("1000").compareTo(accountService.findByClientId(client.getId()).getBalance()));
    }
}
