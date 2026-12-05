package com.lombard.controller;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomErrorControllerTest { //Тесты контроллера /error: по коду ошибки выбирается нужный шаблон

    @Autowired private MockMvc mockMvc;

    @Test
    void errorDispatchRendersExpectedTemplate() throws Exception {
        checkErrorPage(404, "error/404");
        checkErrorPage(403, "error/403");
        checkErrorPage(500, "error");
        mockMvc.perform(get("/error")).andExpect(view().name("error"));
    }

    private void checkErrorPage(int code, String template) throws Exception {
        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, code))
                .andExpect(view().name(template));
    }
}
