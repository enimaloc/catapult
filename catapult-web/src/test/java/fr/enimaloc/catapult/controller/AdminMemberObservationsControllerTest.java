package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.config.I18nConfiguration;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Locale;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Member debug tab's observation actions, relayed to catapult-api. */
@WebMvcTest(controllers = AdminMemberObservationsController.class)
@Import({WebSecurityConfig.class, ModelFiller.class, I18nConfiguration.class})
class AdminMemberObservationsControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String XBOX = "xbox.realtime-presence";

    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;
    @MockitoBean fr.enimaloc.catapult.controller.twitchat.TwitchatEventForms twitchatEventForms;

    private MockHttpServletRequestBuilder action(String action, String body, boolean admin) {
        when(apiService.isAdmin()).thenReturn(admin);
        return post("/admin/members/" + ID + "/debug/observations/" + action).with(csrf())
                .sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt")
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String variant(String key) {
        return "{\"experimentKey\":\"" + XBOX + "\",\"variantKey\":\"" + key + "\"}";
    }

    @Test
    void observe_relaysTheVariant() throws Exception {
        when(apiService.observeMemberVariant(ID, XBOX, "friend")).thenReturn(new ApiClient.Result<>(204, null));

        mvc.perform(action("observe", variant("friend"), true)).andExpect(status().isNoContent());

        verify(apiService).observeMemberVariant(ID, XBOX, "friend");
    }

    @Test
    void aRefusal_isToldInTheAdminsLanguage() throws Exception {
        when(apiService.observeMemberVariant(ID, XBOX, "friend")).thenReturn(new ApiClient.Result<>(409,
                new MemberObservationsDto.Refusal("observation.refused.limit")));

        mvc.perform(action("observe", variant("friend"), true).locale(Locale.FRENCH))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("plafond")));
    }

    @Test
    void anUnknownRefusal_isToldAsSuch() throws Exception {
        when(apiService.observeMemberVariant(ID, XBOX, "friend")).thenReturn(new ApiClient.Result<>(409,
                new MemberObservationsDto.Refusal("observation.refused.someday")));

        mvc.perform(action("observe", variant("friend"), true).locale(Locale.ENGLISH))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This variant cannot be observed on this member."));
    }

    @Test
    void stop_andResume_areRelayed() throws Exception {
        when(apiService.stopMemberObservation(ID, XBOX, "friend")).thenReturn(204);
        when(apiService.resumeMemberObservation(ID, XBOX, "friend")).thenReturn(204);

        mvc.perform(action("stop", variant("friend"), true)).andExpect(status().isNoContent());
        mvc.perform(action("resume", variant("friend"), true)).andExpect(status().isNoContent());

        verify(apiService).stopMemberObservation(ID, XBOX, "friend");
        verify(apiService).resumeMemberObservation(ID, XBOX, "friend");
    }

    @Test
    void effective_relaysTheVariantId() throws Exception {
        UUID variantId = UUID.randomUUID();
        when(apiService.setMemberEffectiveVariant(ID, XBOX, variantId)).thenReturn(new ApiClient.Result<>(204, null));

        mvc.perform(action("effective", "{\"experimentKey\":\"" + XBOX + "\",\"variantId\":\"" + variantId + "\"}", true))
                .andExpect(status().isNoContent());

        verify(apiService).setMemberEffectiveVariant(ID, XBOX, variantId);
    }

    @Test
    void aMissingField_is400() throws Exception {
        mvc.perform(action("observe", "{\"experimentKey\":\"" + XBOX + "\"}", true)).andExpect(status().isBadRequest());
        mvc.perform(action("effective", "{\"experimentKey\":\"" + XBOX + "\"}", true)).andExpect(status().isBadRequest());
        mvc.perform(action("stop", "{\"experimentKey\":\"" + XBOX + "\"}", true)).andExpect(status().isBadRequest());
        mvc.perform(action("resume", "{\"variantKey\":\"friend\"}", true)).andExpect(status().isBadRequest());
    }

    @Test
    void aRefusalWithoutReason_isToldAsUnknown() throws Exception {
        when(apiService.observeMemberVariant(ID, XBOX, "friend")).thenReturn(new ApiClient.Result<>(409, null));

        mvc.perform(action("observe", variant("friend"), true).locale(Locale.ENGLISH))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This variant cannot be observed on this member."));
    }

    @Test
    void nonAdmins_areRefused() throws Exception {
        mvc.perform(action("observe", variant("friend"), false)).andExpect(status().isForbidden());

        verify(apiService, org.mockito.Mockito.never()).observeMemberVariant(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
