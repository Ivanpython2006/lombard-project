package com.lombard.integration;
import com.lombard.model.*;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ShopControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты магазина

    @Autowired
    private EntityManager entityManager;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void staffCanEditPublishAndRemoveAnItem() throws Exception {
        createDefaultData();
        loan.setStatus("На складе");

        mvc.perform(post("/shop/{id}/save", loan.getId()).with(csrf())
                        .param("itemName", " Камера ")
                        .param("itemDescription", " С объективом ")
                        .param("price", "6200"))
                .andExpect(redirectedUrl("/shop/manage"))
                .andExpect(flash().attributeExists("success"));

        mvc.perform(post("/shop/{id}/publish", loan.getId()).with(csrf())
                        .param("itemName", "Камера с чехлом")
                        .param("itemDescription", "Комплект")
                        .param("price", "6500"))
                .andExpect(redirectedUrl("/shop/manage"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("На продаже");
        Collateral updated = collateralRepository.findById(collateral.getId()).orElseThrow();
        assertThat(updated.getName()).isEqualTo("Камера с чехлом");
        assertThat(updated.getDescription()).isEqualTo("Комплект");
        assertThat(updated.getEstimatedPrice()).isEqualByComparingTo("6500");
        mvc.perform(get("/shop/export")).andExpect(content().string(org.hamcrest.Matchers.containsString("Камера с чехлом")));

        mvc.perform(post("/shop/{id}/remove", loan.getId()).with(csrf()))
                .andExpect(redirectedUrl("/shop/manage"))
                .andExpect(flash().attributeExists("success"));
        assertThat(loanRepository.findById(loan.getId()).orElseThrow().getStatus()).isEqualTo("На складе");
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void managePage_asClient_forbidden() throws Exception { // управление магазином только для сотрудников
        mvc.perform(get("/shop/manage"))
                .andExpect(status().isForbidden());
    }

    @Test
    void uploads_anonymous_redirectsToLogin() throws Exception { // фото залогов без входа в систему не отдаем
        mvc.perform(get("/uploads/item_1.jpg"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }
}
