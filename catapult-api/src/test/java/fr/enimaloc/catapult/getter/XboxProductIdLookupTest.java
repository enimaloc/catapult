package fr.enimaloc.catapult.getter;

import fr.enimaloc.catapult.service.metrics.ExternalApiObservations;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
class XboxProductIdLookupTest {

    @Mock private RestClient restClient;
    @Mock private RestClient.RequestHeadersUriSpec getSpec;
    @Mock private RestClient.RequestHeadersSpec headersSpec;
    @Mock private RestClient.ResponseSpec responseSpec;

    private XboxProductIdLookup lookup;

    @BeforeEach
    void setup() {
        lookup = new XboxProductIdLookup(restClient,
            new ExternalApiObservations(ObservationRegistry.create(), new SimpleMeterRegistry()));
        doReturn(getSpec).when(restClient).get();
        doReturn(headersSpec).when(getSpec).uri(anyString(), any(Object[].class));
        doReturn(headersSpec).when(headersSpec).header(anyString(), anyString());
        doReturn(responseSpec).when(headersSpec).retrieve();
    }

    private void answer(Map<String, Object> response) {
        doReturn(response).when(responseSpec).body(Map.class);
    }

    @Test
    void givesTheProductIdOfTheTitle() {
        answer(Map.of("Products", List.of(Map.of("ProductId", "9P2N57MC619K", "ProductKind", "Game"))));

        assertThat(lookup.productIdOf("1717113201")).contains("9P2N57MC619K");
        verify(getSpec).uri(eq(XboxProductIdLookup.LOOKUP_URL), eq("1717113201"));
    }

    @Test
    void prefersAGameThenTheSmallestId() {
        answer(Map.of("Products", List.of(
            Map.of("ProductId", "9AAAAAAAAAAA", "ProductKind", "Durable"),
            Map.of("ProductId", "9ZZZZZZZZZZZ", "ProductKind", "Game"),
            Map.of("ProductId", "9MMMMMMMMMMM", "ProductKind", "Game"))));

        assertThat(lookup.productIdOf("1")).contains("9MMMMMMMMMMM");
    }

    @Test
    void noProductIsEmpty() {
        answer(Map.of("BigIds", List.of(), "Products", List.of(), "TotalResultCount", 0));

        assertThat(lookup.productIdOf("1791712750")).isEmpty();
    }

    @Test
    void notFoundIsEmpty() {
        doThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "nf", HttpHeaders.EMPTY, new byte[0], null))
            .when(responseSpec).body(Map.class);

        assertThat(lookup.productIdOf("1")).isEmpty();
    }

    @Test
    void anOutageIsThrown() {
        doThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "down", HttpHeaders.EMPTY,
            new byte[0], null)).when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> lookup.productIdOf("1")).isInstanceOf(HttpServerErrorException.class);
    }
}
