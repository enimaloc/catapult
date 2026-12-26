package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminDropsController.class)
@Import({WebSecurityConfig.class, ModelFiller.class})
class AdminDropsControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;
    @MockitoBean fr.enimaloc.catapult.controller.twitchat.TwitchatEventForms twitchatEventForms;

    private static final AdminDropsDto STATE = new AdminDropsDto(List.of(), null, true, null, null);

    @Test
    void relays200Body() throws Exception {
        when(apiService.isAdmin()).thenReturn(true);
        when(apiService.adminRefreshDrops()).thenReturn(
                new ApiService.AdminCall<>(200, new AdminDropsRefreshDto(false, 0, "boom", STATE), null));

        mvc.perform(post("/admin/drops/refresh").with(csrf()).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.error").value("boom"));
    }

    @Test
    void relays409() throws Exception {
        when(apiService.isAdmin()).thenReturn(true);
        when(apiService.adminRefreshDrops()).thenReturn(new ApiService.AdminCall<>(409, null, null));

        mvc.perform(post("/admin/drops/refresh").with(csrf()).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isConflict());
    }

    @Test
    void refusedToNonAdmin() throws Exception {
        mvc.perform(post("/admin/drops/refresh").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post("/admin/drops/refresh").with(csrf()).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isForbidden());

        verify(apiService, never()).adminRefreshDrops();
    }
}
