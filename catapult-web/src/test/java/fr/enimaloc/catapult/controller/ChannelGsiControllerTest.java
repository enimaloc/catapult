package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.CustomBindingSave;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChannelGsiControllerTest {

    private final ApiService api = mock(ApiService.class);
    private final ChannelGsiController controller = new ChannelGsiController(api);

    @Test
    void relaysTheSetup() {
        GsiSetupDto setup = new GsiSetupDto(true, Map.of("cs2", new GsiSetupDto.GsiGameStatusDto(Instant.EPOCH)));
        when(api.gsiSetup("me")).thenReturn(new CustomBindingSave<>(200, setup, null));

        assertThat(controller.setup("me").getBody()).isSameAs(setup);
    }

    @Test
    void relaysARefusalWithItsCode_and502WhenUnreachable() {
        when(api.gsiSetup("me")).thenReturn(new CustomBindingSave<>(403, null, ErrorCode.FEATURE_DISABLED));
        when(api.gsiSetup("gone")).thenReturn(new CustomBindingSave<>(502, null, null));

        ResponseEntity<?> refused = controller.setup("me");
        assertThat(refused.getStatusCode().value()).isEqualTo(403);
        assertThat(((ProblemDetail) refused.getBody()).getProperties())
                .containsEntry(ErrorCode.PROPERTY, "feature_disabled");
        assertThat(controller.setup("gone").getStatusCode().value()).isEqualTo(502);
    }

    @Test
    void regenerateAnswersCatapultApisOutcome() {
        when(api.regenerateGsiToken("me")).thenReturn(204);
        when(api.regenerateGsiToken("other")).thenReturn(403);

        assertThat(controller.regenerate("me").getStatusCode().value()).isEqualTo(204);
        assertThat(controller.regenerate("other").getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void theFileIsADownloadNamedAsTheGameExpects() {
        when(api.gsiConfigFile("me", "cs2")).thenReturn(new CustomBindingSave<>(200, "\"auth\" {}", null));

        ResponseEntity<?> file = controller.file("me", "cs2");

        assertThat(file.getStatusCode().value()).isEqualTo(200);
        assertThat(file.getBody()).isEqualTo("\"auth\" {}");
        assertThat(file.getHeaders().getContentDisposition().getFilename())
                .isEqualTo("gamestate_integration_catapult.cfg");
        assertThat(file.getHeaders().getContentDisposition().isAttachment()).isTrue();
        assertThat(file.getHeaders().getContentType().toString()).startsWith("text/plain");
    }

    @Test
    void aRefusedFileIsNotADownload() {
        when(api.gsiConfigFile("me", "cs2")).thenReturn(new CustomBindingSave<>(403, null, ErrorCode.FEATURE_DISABLED));

        ResponseEntity<?> file = controller.file("me", "cs2");

        assertThat(file.getStatusCode().value()).isEqualTo(403);
        assertThat(file.getHeaders().getContentDisposition().isAttachment()).isFalse();
    }
}
