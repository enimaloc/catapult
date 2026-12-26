package fr.enimaloc.catapult.getter;

import fr.enimaloc.catapult.service.enrichment.EnrichmentUserAgent;
import fr.enimaloc.catapult.service.metrics.ExternalApiObservations;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A title's Microsoft Store Product ID, looked up in the public Store catalog by its Xbox Live titleId.
 * Titlehub's {@code AvailabilityId} is not that identifier: it names one offer of the product and changes with the
 * offers (pre-order, release, sales), which made each rotation look like a new game. The Product ID does not move.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxProductIdLookup {

    static final String LOOKUP_URL = "https://displaycatalog.mp.microsoft.com/v7.0/products/lookup"
        + "?alternateId=XboxTitleId&value={titleId}&market=US&languages=en-US";

    private final RestClient restClient;
    private final ExternalApiObservations apiObservations;

    /**
     * The Store Product ID of {@code titleId}; empty when the Store knows no product for it (legacy Win32 builds...).
     * When several products carry the titleId, games come first, then the smallest id, so the answer never moves.
     *
     * @throws RuntimeException when the Store could not answer: the caller must not mistake it for "no product"
     */
    @SuppressWarnings("unchecked")
    public Optional<String> productIdOf(String titleId) {
        return apiObservations.observe("xbox_store", "lookup_title", () -> {
            Map<String, Object> response;
            try {
                response = restClient.get()
                    .uri(LOOKUP_URL, titleId)
                    .header("User-Agent", EnrichmentUserAgent.VALUE)
                    .retrieve()
                    .body(Map.class);
            } catch (HttpClientErrorException.NotFound e) {
                return Optional.empty();
            }
            if (response == null || !(response.get("Products") instanceof List<?> products)) {
                return Optional.empty();
            }
            return products.stream()
                .filter(Map.class::isInstance)
                .map(product -> (Map<String, Object>) product)
                .filter(product -> product.get("ProductId") != null)
                .min(Comparator.comparing((Map<String, Object> product) -> !"Game".equalsIgnoreCase(
                        Objects.toString(product.get("ProductKind"), "")))
                    .thenComparing(product -> String.valueOf(product.get("ProductId"))))
                .map(product -> String.valueOf(product.get("ProductId")));
        });
    }
}
