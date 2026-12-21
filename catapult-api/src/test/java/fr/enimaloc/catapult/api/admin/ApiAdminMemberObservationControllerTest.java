package fr.enimaloc.catapult.api.admin;

import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.security.ApiSecurityConfig;
import fr.enimaloc.catapult.service.experiment.observation.ExperimentObservationService;
import fr.enimaloc.catapult.service.experiment.observation.MemberObservationAdmin;
import fr.enimaloc.catapult.service.experiment.observation.ObservationRefusedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = ApiAdminMemberObservationController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiSecurityConfig.class, ApiAdminMemberObservationControllerTest.Keys.class})
@ActiveProfiles("test")
class ApiAdminMemberObservationControllerTest {

    private static final String XBOX = "xbox.realtime-presence";

    @MockitoBean fr.enimaloc.catapult.service.account.UserApiTokenService userApiTokenService;

    @org.springframework.boot.test.context.TestConfiguration
    static class Keys {
        @org.springframework.context.annotation.Bean
        SecretKey jwtSecretKey() {
            return new SecretKeySpec(new byte[32], "HmacSHA256");
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean ExperimentObservationService service;
    @MockitoBean MemberObservationAdmin admin;

    private final UUID member = UUID.randomUUID();
    private final String base = "/api/internal/admin/members/" + member + "/debug";

    private static RequestPostProcessor remote() {
        return r -> { r.setRemoteAddr("203.0.113.9"); return r; };
    }

    private static RequestPostProcessor adminJwt() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void listsTheObservations() throws Exception {
        when(admin.observations(member, null, null)).thenReturn(new MemberObservationsDto(List.of(
                new MemberObservationsDto.ExperimentEntry(XBOX, "ACTIVE", "enabled", List.of(), null))));

        mvc.perform(get(base + "/observations").with(remote()).with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiments[0].key").value(XBOX))
                .andExpect(jsonPath("$.experiments[0].effectiveVariant").value("enabled"));
    }

    @Test
    void putObservesAVariant() throws Exception {
        mvc.perform(put(base + "/observations/" + XBOX + "/friend").with(remote()).with(adminJwt()).with(csrf()))
                .andExpect(status().isNoContent());

        verify(service).add(member, XBOX, "friend");
    }

    @Test
    void aRefusal_is409WithItsReason() throws Exception {
        when(service.add(member, XBOX, "friend"))
                .thenThrow(new ObservationRefusedException("observation.refused.limit"));

        mvc.perform(put(base + "/observations/" + XBOX + "/friend").with(remote()).with(adminJwt()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("observation.refused.limit"));
    }

    @Test
    void deleteStopsTheObservation() throws Exception {
        mvc.perform(delete(base + "/observations/" + XBOX + "/friend").with(remote()).with(adminJwt()).with(csrf()))
                .andExpect(status().isNoContent());

        verify(service).remove(member, XBOX, "friend");
    }

    @Test
    void resumeLiftsTheSuspension() throws Exception {
        mvc.perform(post(base + "/observations/" + XBOX + "/friend/resume").with(remote()).with(adminJwt())
                        .with(csrf()))
                .andExpect(status().isNoContent());

        verify(service).resume(member, XBOX, "friend");
    }

    @Test
    void putTheEffectiveVariant() throws Exception {
        UUID variantId = UUID.randomUUID();

        mvc.perform(put(base + "/effective-variants/" + XBOX).with(remote()).with(adminJwt()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"variantId\":\"" + variantId + "\"}"))
                .andExpect(status().isNoContent());

        verify(service).setEffective(member, XBOX, variantId);
    }

    @Test
    void anEffectiveVariantWithoutId_is400() throws Exception {
        mvc.perform(put(base + "/effective-variants/" + XBOX).with(remote()).with(adminJwt()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verify(service, never()).setEffective(any(), any(), any());
    }

    @Test
    void nonAdminJwt_is403() throws Exception {
        RequestPostProcessor user = jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"));
        mvc.perform(get(base + "/observations").with(remote()).with(user)).andExpect(status().isForbidden());
        mvc.perform(put(base + "/observations/" + XBOX + "/friend").with(remote()).with(user).with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service, admin);
    }

    @Test
    void noJwt_is401() throws Exception {
        mvc.perform(get(base + "/observations").with(remote())).andExpect(status().isUnauthorized());
        verify(admin, never()).observations(any(), isNull(), isNull());
    }
}
