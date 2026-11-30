package com.lombard.integration;

import com.lombard.model.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Интеграционные тесты склада.

class WarehouseControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    private Loan inStock;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deletingStockKeepsHistoricalOrderDetails() throws Exception {
        Order previousOrder = new Order();
        previousOrder.setClient(inStock.getClient());
        previousOrder.setTotalAmount(new BigDecimal("5000"));
        previousOrder.setDeliveryType("PICKUP");
        previousOrder.setContactPhone("+79990001122");
        previousOrder.getItems().add(new OrderItem(previousOrder, inStock, "Товар", new BigDecimal("5000")));
        orderService.save(previousOrder);

        mvc.perform(post("/admin/warehouse/{id}/delete", inStock.getId()).with(csrf()))
                .andExpect(redirectedUrl("/admin/warehouse"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(inStock.getId())).isEmpty();
        Order savedOrder = orderRepository.findById(previousOrder.getId()).orElseThrow();
        assertThat(savedOrder.getItems()).singleElement().satisfies(item -> {
            assertThat(item.getLoan()).isNull();
            assertThat(item.getItemName()).isEqualTo("Товар");
            assertThat(item.getItemNumber()).isEqualTo("M300");
            assertThat(item.getItemDescription()).isEqualTo("desc");
            assertThat(item.getItemPrice()).isEqualByComparingTo("5000");
        });
    }

    @BeforeEach
    void setUp() {
        collateralRepository.deleteAll();
        loanRepository.deleteAll();
        clientRepository.deleteAll();
        userRepository.deleteAll();
        numberSequenceRepository.deleteAll();

        User u = new User("client1", passwordEncoder.encode("pass"), "CLIENT");
        u.setUserNumber("U_C1");
        userRepository.save(u);
        Client c = new Client("Клиент", "+79990001122");
        c.setUser(u);
        c.setClientNumber("C100");
        clientRepository.save(c);

        inStock = new Loan();
        inStock.setAmount(new BigDecimal("1000"));
        inStock.setStatus("На складе");
        inStock.setCreatedDate(LocalDate.now());
        inStock.setClient(c);
        inStock.setLoanNumber("L300");
        loanRepository.save(inStock);

        Collateral col = new Collateral("Товар", "desc", new BigDecimal("5000"));
        col.setItemNumber("M300");
        col.setPhotoUrls(new ArrayList<>());
        col.setLoan(inStock);
        collateralRepository.save(col);
        inStock.getCollaterals().add(col);
        loanRepository.save(inStock);
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void warehousePage_opens() throws Exception {
        mvc.perform(get("/admin/warehouse")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void saveItem_redirects() throws Exception {
        mvc.perform(post("/admin/warehouse/" + inStock.getId() + "/save").with(csrf())
                        .param("itemName", "TV")
                        .param("price", "10000"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void publish_withPrice_redirects() throws Exception {
        mvc.perform(post("/admin/warehouse/" + inStock.getId() + "/publish").with(csrf())
                        .param("price", "10000"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void export_returnsCsv() throws Exception {
        mvc.perform(get("/admin/warehouse/export")).andExpect(status().isOk());
    }
}
