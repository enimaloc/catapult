package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.simulation.SimulationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;
import java.time.Clock;

/** The Xbox comparison's samples, kept next to the simulation's state file. */
@Configuration
@ConditionalOnBooleanProperty(name = {"catapult.simulation.enabled", "xbox.enabled"})
public class XboxComparisonConfig {

    @Bean
    public XboxComparisonSamples xboxComparisonSamples(SimulationProperties properties) {
        Path state = Path.of(properties.getStateFile());
        return new XboxComparisonSamples(state.resolveSibling(state.getFileName() + ".xbox-samples.jsonl"),
            Clock.systemUTC());
    }
}
