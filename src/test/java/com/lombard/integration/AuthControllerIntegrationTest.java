package com.lombard.integration;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты входа и регистрации: новые пользователи реально сохраняются в H2

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    void visitorRegistersAndIsDirectedToLogin() throws Exception {
        mvc.perform(get("/register")).andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(model().attributeExists("form"));

        mvc.perform(post("/register").with(csrf())
                        .param("username", "newuser")
                        .param("password", "password123")
                        .param("lastName", "Иванов")
                        .param("firstName", "Иван")
                        .param("middleName", "") // отчество не заполнено и браузер присылает пустую строку
                        .param("phone", "+79991112233")
                        .param("email", "ivan@test.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertTrue(userRepository.findByUsername("newuser").isPresent());

        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(view().name("login"));
    }

    @Test
    void existingClientContactsCannotBeUsedToRegisterAgain() throws Exception {
        client.setEmail("existing@example.com");
        rejectRegistration(client.getPhone(), "other@example.com", "Клиент с таким телефоном уже зарегистрирован");
        rejectRegistration("+79998887766", client.getEmail(), "Клиент с таким email уже зарегистрирован");
        assertTrue(userRepository.findByUsername("another").isEmpty());
    }

    private void rejectRegistration(String phone, String email, String expectedError) throws Exception {
        mvc.perform(post("/register").with(csrf())
                        .param("username", "another").param("password", "password123")
                        .param("lastName", "Иванов").param("firstName", "Иван")
                        .param("phone", phone).param("email", email))
                .andExpect(view().name("register")).andExpect(model().attribute("error", expectedError));
    }

    @Test
    void register_badPhone_fails() throws Exception {
        mvc.perform(post("/register").with(csrf())
                        .param("username", "u5").param("password", "password123")
                        .param("lastName", "Тестов").param("firstName", "Тест")
                        .param("phone", "8999").param("email", "t@test.com"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("error"));
    }

    @Test
    void register_shortPassword_fails() throws Exception {
        mvc.perform(post("/register").with(csrf())
                        .param("username", "u6").param("password", "123")
                        .param("lastName", "Тестов").param("firstName", "Тест")
                        .param("phone", "+79990000006").param("email", "t6@test.com"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("error"));
    }

    @Test
    void register_takenUsername_returnsFormWithError() throws Exception { // логин client1 уже занят: показываем форму с ошибкой клиент не создается
        long clientsBefore = clientRepository.count();

        mvc.perform(post("/register").with(csrf())
                        .param("username", "client1")
                        .param("password", "password123")
                        .param("lastName", "Петров")
                        .param("firstName", "Пётр")
                        .param("phone", "+79995554433"))
                .andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(model().attributeExists("error"));

        assertEquals(clientsBefore, clientRepository.count());
    }
}
