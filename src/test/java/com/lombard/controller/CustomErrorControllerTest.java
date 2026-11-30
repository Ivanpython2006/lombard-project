package com.lombard.controller;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//Тесты контроллера /error: по коду ошибки выбирается нужный шаблон

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomErrorControllerTest {

    @Autowired private MockMvc mockMvc;

    @ParameterizedTest
    @CsvSource({"404, error/404", "403, error/403", "500, error"})
    void errorDispatchRendersExpectedTemplate(int code, String template) throws Exception {
        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, code))
                .andExpect(view().name(template));
    }
    @Test
    void errorUrl_opensErrorPage() throws Exception {
        mockMvc.perform(get("/error"))
                .andExpect(status().isOk())
                .andExpect(view().name("error"));
    }
}
