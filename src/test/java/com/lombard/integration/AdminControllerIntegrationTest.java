package com.lombard.integration;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import java.time.LocalDate;
import com.lombard.model.*;
import com.lombard.model.User;
import com.lombard.repository.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminControllerIntegrationTest extends IntegrationTestBase { // Интеграционные тесты админки: пользователи роли импорт и статистика

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void importCreatesValidStaffAndReportsMalformedRows() throws Exception {
        String csv = """
                username;password;role
                imported;password1;MANAGER
                incomplete
                ;password1;ADMIN
                shortPass;x;ADMIN
                badRole;password1;UNKNOWN
                """;
        var file = new MockMultipartFile("file", "users.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/admin/users/import")
                        .file(file).with(csrf()))
                .andExpect(redirectedUrl("/admin/users"))
                .andExpect(flash().attribute("success", "Импорт завершён: создано 1, пропущено 4"));
        assertThat(userService.findByUsername("imported").getRole()).isEqualTo("MANAGER");
        assertThat(userService.checkPassword("imported", "password1")).isTrue();
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void administratorFiltersStaffAndExportsUserDirectory() throws Exception {
        User first = userService.register("staff-b", "password1", "MANAGER");
        User second = userService.register("staff-a", "password2", "MANAGER");
        mvc.perform(get("/admin/users").param("role", "MANAGER").param("query", "staff")
                        .param("sort", "username").param("page", "99"))
                .andExpect(model().attribute("currentPage", 1))
                .andExpect(model().attribute("users", org.hamcrest.Matchers.contains(second, first)));
        mvc.perform(get("/admin/users/export"))
                .andExpect(content().string(containsString(second.getUsername())));
    }

    @BeforeEach
    void setUp() {
        createDefaultData();
    }

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void managerCannotDeleteUser() throws Exception {
        User target = new User("staff-to-keep", "p", "MANAGER");
        target.setUserNumber("M922");
        userRepository.save(target);

        mvc.perform(post("/admin/users/" + target.getId() + "/delete").with(csrf()))
                .andExpect(status().isForbidden());

        assertTrue(userRepository.existsById(target.getId()));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void createUserPersistsManagerRole() throws Exception {
        mvc.perform(post("/admin/users/new").with(csrf())
                        .param("username", "newuser")
                        .param("password", "password123")
                        .param("role", "MANAGER"))
                .andExpect(redirectedUrl("/admin/users"))
                .andExpect(flash().attributeExists("success"));

        User created = userRepository.findByUsername("newuser").orElseThrow();
        assertEquals("MANAGER", created.getRole());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deletionProtectsCurrentAdminAndClientProfileButRemovesFormerStaff() throws Exception {
        mvc.perform(post("/admin/users/{id}/delete", admin.getId()).with(csrf()))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/admin/users/{id}/delete", clientUser.getId()).with(csrf()))
                .andExpect(flash().attributeExists("error"));
        assertThat(userRepository.existsById(admin.getId())).isTrue();
        assertThat(userRepository.existsById(clientUser.getId())).isTrue();

        User manager = userService.register("former-manager", "password1", "MANAGER");
        notificationService.notifyUser(manager, "LOAN_CREATED_STAFF", "INFO", loan.getLoanNumber());
        mvc.perform(post("/admin/users/{id}/delete", manager.getId()).with(csrf()))
                .andExpect(redirectedUrl("/admin/users")).andExpect(flash().attributeExists("success"));
        userRepository.flush();
        assertThat(userRepository.existsById(manager.getId())).isFalse();
        assertThat(notificationService.findByUser(manager.getId())).isEmpty();
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void changeRole_redirects() throws Exception {
        User u = new User("bob", "p", "CLIENT"); u.setUserNumber("U1");
        userRepository.save(u);

        mvc.perform(post("/admin/users/" + u.getId() + "/role").with(csrf())
                        .param("role", "MANAGER"))
                .andExpect(status().is3xxRedirection());

        // вернуть роль «Клиент» нельзя: у bob нет профиля клиента
        mvc.perform(post("/admin/users/" + u.getId() + "/role").with(csrf())
                        .param("role", "CLIENT"))
                .andExpect(flash().attributeExists("error"));
        assertEquals("MANAGER", userRepository.findById(u.getId()).orElseThrow().getRole());
    }

    // среднее время ожидания считается по настоящей базе H2 (раньше тут было падение ClassCastException)
    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void statsPage_loanWithDecision_showsAverageWaitingDays() throws Exception {
        loan.setCreatedDate(LocalDate.now().minusDays(4));
        loan.setDecisionDate(LocalDate.now());
        loanRepository.save(loan);

        mvc.perform(get("/admin/stats"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin_stats"))
                .andExpect(model().attribute("avgWaitingDays", 4.0));
    }
}
