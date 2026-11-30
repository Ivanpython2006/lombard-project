package com.lombard.integration;

import com.lombard.model.Client;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WithMockUser(username = "admin", roles = "ADMIN")
class ClientDirectoryIntegrationTest extends IntegrationTestBase {

    private Client second;

    @BeforeEach
    void setUp() {
        createDefaultData();
        client.setEmail("second@example.org");
        second = new Client("Анна", "+79990001111");
        second.setEmail("first@example.org");
        clientService.save(second);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "phone", "email"})
    void searchSortsMatchingClientsAndClampsPage(String sort) throws Exception {
        mvc.perform(get("/client/search").param("query", "+7999").param("sort", sort).param("page", "20"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("currentPage", 1))
                .andExpect(model().attribute("clients", contains(second, client)));
    }

    @Test
    void exportListsBothClientsAndDeletionPreservesBorrowers() throws Exception {
        mvc.perform(get("/client/export"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(second.getEmail())))
                .andExpect(content().string(containsString(client.getClientNumber())));
        mvc.perform(post("/client/{id}/delete", client.getId()).with(csrf()))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/client/{id}/delete", second.getId()).with(csrf()))
                .andExpect(flash().attributeExists("success"));
        assertThat(clientRepository.existsById(client.getId())).isTrue();
        assertThat(clientRepository.existsById(second.getId())).isFalse();
    }
}
