package fr.enimaloc.catapult.service.debug;

import fr.enimaloc.catapult.domain.debug.MemberDebugSession;
import fr.enimaloc.catapult.repository.debug.MemberDebugSessionRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DebugMemberRegistryTest {

    /**
     * The scheduled tasks (the Xbox sockets' first subscription among them) start when the context is refreshed,
     * before the application is ready: the members in debug mode must be known by then, or those first exchanges are
     * lost.
     */
    @Test
    void membersInDebugModeAreKnownOnceTheBeanIsInitialized() throws Exception {
        MemberDebugSessionRepository sessions = mock(MemberDebugSessionRepository.class);
        MemberDebugSession session = new MemberDebugSession();
        session.setUserId(UUID.randomUUID());
        session.setActive(true);
        when(sessions.findByActiveTrue()).thenReturn(List.of(session));
        DebugMemberRegistry registry = new DebugMemberRegistry(sessions);

        registry.afterPropertiesSet();

        assertThat(registry.members()).containsExactly(session.getUserId());
    }
}
