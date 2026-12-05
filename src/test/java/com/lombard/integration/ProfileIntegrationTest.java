package com.lombard.integration;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProfileIntegrationTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @Test
    void customerCanUpdatePersonalDetailsAndPasswordTogether() throws Exception {
        MockHttpSession session = signIn();
        mvc.perform(post("/client/profile").session(session).with(csrf())
                        .param("lastName", "Иванов").param("firstName", "Иван")
                        .param("email", "client@example.com").param("phone", "+79991112233")
                        .param("currentPassword", "wrong").param("newPassword", "new-password")
                        .param("confirmPassword", "new-password"))
                .andExpect(flash().attribute("error", "Текущий пароль неверный"));
        entityManager.flush();
        entityManager.clear();
        assertThat(clientRepository.findById(client.getId()).orElseThrow().getPhone()).isEqualTo("+79990001122");

        mvc.perform(post("/client/profile").session(session).with(csrf())
                        .param("lastName", " Иванов ")
                        .param("firstName", " Иван ")
                        .param("middleName", " Иванович ")
                        .param("email", "client@example.com")
                        .param("phone", "+79991112233")
                        .param("currentPassword", "pass")
                        .param("newPassword", "new-password")
                        .param("confirmPassword", "new-password"))
                .andExpect(redirectedUrl("/client/profile"))
                .andExpect(flash().attributeExists("success"));

        entityManager.flush();
        entityManager.clear();

        var saved = clientRepository.findById(client.getId()).orElseThrow();
        assertThat(saved.getFullName()).isEqualTo("Иванов Иван Иванович");
        assertThat(saved.getEmail()).isEqualTo("client@example.com");
        assertThat(saved.getPhone()).isEqualTo("+79991112233");
        mvc.perform(formLogin().user("client1").password("new-password"))
                .andExpect(authenticated().withUsername("client1"));
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    void customerCanChangePasswordAndSignInAgain() throws Exception {
        MockHttpSession session = signIn();

        mvc.perform(get("/profile/password").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("profile_password"));
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", "pass")
                        .param("newPassword", "new-password")
                        .param("confirmPassword", "new-password"))
                .andExpect(redirectedUrl("/profile/password"))
                .andExpect(flash().attributeExists("success"));

        mvc.perform(formLogin().user("client1").password("pass"))
                .andExpect(unauthenticated());
        mvc.perform(formLogin().user("client1").password("new-password"))
                .andExpect(authenticated().withUsername("client1"));
    }

    @Test
    void rejectedPasswordChangesKeepOriginalCredentials() throws Exception {
        MockHttpSession session = signIn();
        rejectPasswordChange(session, "pass", "short", "short");
        rejectPasswordChange(session, "pass", "new-password", "different");
        rejectPasswordChange(session, "wrong", "new-password", "new-password");
        signIn();
    }

    private void rejectPasswordChange(MockHttpSession session, String current, String password, String confirmation)
            throws Exception {
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", current).param("newPassword", password)
                        .param("confirmPassword", confirmation))
                .andExpect(redirectedUrl("/profile/password")).andExpect(flash().attributeExists("error"));
    }

    private MockHttpSession signIn() throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user("client1").password("pass"))
                .andExpect(authenticated().withUsername("client1"))
                .andReturn().getRequest().getSession(false);
    }
}
