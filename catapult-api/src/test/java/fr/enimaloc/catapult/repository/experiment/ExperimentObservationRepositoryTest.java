package fr.enimaloc.catapult.repository.experiment;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=KEY,VALUE",
        "logging.level.org.hibernate.tool.schema=ERROR"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ExperimentObservationRepositoryTest {

    private static final String XBOX = "xbox.realtime-presence";
    private static final Instant T0 = Instant.parse("2026-12-20T18:00:00Z");

    @Autowired ExperimentObservationRepository observations;
    @Autowired ExperimentObservationSampleRepository samples;
    @Autowired TestEntityManager em;

    private UUID user(String login) {
        UserAccount user = new UserAccount();
        user.setTwitchUsername(login);
        user.setStatus(UserAccount.Status.ACTIVE);
        return em.persist(user).getId();
    }

    private ExperimentObservation observation(UUID user, String experiment, String variant, Instant stoppedAt) {
        ExperimentObservation o = new ExperimentObservation();
        o.setUserId(user);
        o.setExperimentKey(experiment);
        o.setVariantKey(variant);
        o.setStartedAt(T0);
        o.setStoppedAt(stoppedAt);
        return em.persist(o);
    }

    private void sample(UUID user, String variant, Instant at) {
        ExperimentObservationSample s = new ExperimentObservationSample();
        s.setUserId(user);
        s.setExperimentKey(XBOX);
        s.setVariantKey(variant);
        s.setAt(at);
        s.setPayload("{}");
        em.persist(s);
    }

    @Test
    void activeObservationsAreFoundByMemberAndExperiment() {
        UUID alice = user("alice");
        UUID bob = user("bob");
        observation(alice, XBOX, "friend", null);
        observation(alice, XBOX, "peoplehub", T0.plusSeconds(60));
        observation(alice, "other", "b", null);
        observation(bob, XBOX, "friend", null);
        em.flush();

        assertThat(observations.findByStoppedAtIsNull()).hasSize(3);
        assertThat(observations.findByUserIdAndStoppedAtIsNull(alice))
                .extracting(ExperimentObservation::getVariantKey).containsExactlyInAnyOrder("friend", "b");
        assertThat(observations.findByUserIdAndExperimentKeyAndStoppedAtIsNull(alice, XBOX))
                .extracting(ExperimentObservation::getVariantKey).containsExactly("friend");
    }

    @Test
    void samplesAreReadInOrderWithinTheWindow() {
        UUID alice = user("alice");
        sample(alice, "friend", T0.plusSeconds(20));
        sample(alice, "control", T0.plusSeconds(10));
        sample(alice, "friend", T0.plusSeconds(500));
        sample(alice, "friend", T0.minusSeconds(1));
        em.flush();

        List<ExperimentObservationSample> read =
                samples.findByUserIdAndExperimentKeyAndAtBetweenOrderByAt(alice, XBOX, T0, T0.plusSeconds(100));

        assertThat(read).extracting(ExperimentObservationSample::getAt)
                .containsExactly(T0.plusSeconds(10), T0.plusSeconds(20));
    }

    @Test
    void samplesAreDeletedByMember() {
        UUID alice = user("alice");
        UUID bob = user("bob");
        sample(alice, "friend", T0);
        sample(bob, "friend", T0);
        em.flush();

        samples.deleteByUserIdIn(List.of(alice));

        assertThat(samples.findAll()).extracting(ExperimentObservationSample::getUserId).containsExactly(bob);
    }
}
