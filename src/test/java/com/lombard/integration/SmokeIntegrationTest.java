package com.lombard.integration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SmokeIntegrationTest extends IntegrationTestBase { // Смоук тесты: проверяем, что все основные страницы вообще открываются (код 200) под разными ролями и ничего не падает при отрисовке шаблонов

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "client1", roles = {"CLIENT"})
    void clientCanOpenShopAndPersonalAccountPages() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/about")).andExpect(status().isOk());
        mvc.perform(get("/support")).andExpect(status().isOk());
        mvc.perform(get("/shop")).andExpect(status().isOk());

        mvc.perform(get("/client/profile")).andExpect(status().isOk());
        mvc.perform(get("/client/loans")).andExpect(status().isOk());
        mvc.perform(get("/client/loans/new")).andExpect(status().isOk());
        mvc.perform(get("/client/orders")).andExpect(status().isOk());
        mvc.perform(get("/client/orders/" + order.getId())).andExpect(status().isOk());
        mvc.perform(get("/client/cart")).andExpect(status().isOk());
        mvc.perform(get("/client/notifications")).andExpect(status().isOk());
        mvc.perform(get("/client/account")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void adminPages_asAdmin_open() throws Exception { //админка: пользователи статистика заказы склад приемка менеджеры
        mvc.perform(get("/admin/users")).andExpect(status().isOk());
        mvc.perform(get("/admin/users/new")).andExpect(status().isOk());
        mvc.perform(get("/admin/users/export")).andExpect(status().isOk());
        mvc.perform(get("/admin/stats")).andExpect(status().isOk());
        mvc.perform(get("/admin/orders")).andExpect(status().isOk());
        mvc.perform(get("/admin/orders/" + order.getId())).andExpect(status().isOk());
        mvc.perform(get("/admin/warehouse")).andExpect(status().isOk());
        mvc.perform(get("/admin/intake")).andExpect(status().isOk());
        mvc.perform(get("/admin/managers")).andExpect(status().isOk());
        mvc.perform(get("/admin/notifications")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void managerPages_asManager_open() throws Exception { // рабочие страницы менеджера и выгрузки в CSV
        mvc.perform(get("/loans")).andExpect(status().isOk());
        mvc.perform(get("/collaterals")).andExpect(status().isOk());
        mvc.perform(get("/collaterals/export")).andExpect(status().isOk());
        mvc.perform(get("/shop/manage")).andExpect(status().isOk());
        mvc.perform(get("/shop/export")).andExpect(status().isOk());
        mvc.perform(get("/admin/warehouse/export")).andExpect(status().isOk());
        mvc.perform(get("/client/search")).andExpect(status().isOk());
    }
}
