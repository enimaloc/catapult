package fr.enimaloc.catapult.simulation.panel;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonReport;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSamples;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSetup;
import fr.enimaloc.catapult.simulation.xbox.XboxSourceAccounts;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The control panel's Xbox comparison routes: the source account that holds a copied Xbox link, and which fictitious
 * accounts borrow it. Same access as {@link MockPanelApiController}: loopback only, writes with its header.
 */
@Slf4j
@RestController
@Profile("mock")
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
@DependsOn("mockGuard")
@RequestMapping(MockPanelApiController.PATH)
public class XboxComparisonPanelController {

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

    private final XboxSourceAccounts sources;
    private final SimulationRegistry registry;
    private final FictitiousAccountService accounts;
    private final XboxComparisonSetup setup;
    private final ObjectProvider<XboxComparisonSamples> samples;

    public XboxComparisonPanelController(XboxSourceAccounts sources, SimulationRegistry registry,
                                         FictitiousAccountService accounts, XboxComparisonSetup setup,
                                         ObjectProvider<XboxComparisonSamples> samples) {
        this.sources = sources;
        this.registry = registry;
        this.accounts = accounts;
        this.setup = setup;
        this.samples = samples;
    }

    @ModelAttribute
    void gate(HttpServletRequest request) {
        if (!MockPanelAccess.allowed(request)) {
            throw new ApiProblem(ErrorCode.NOT_FOUND, "Not found");
        }
        if (!READS.contains(request.getMethod()) && request.getHeader(MockPanelApiController.PANEL_HEADER) == null) {
            throw new ApiProblem(ErrorCode.FORBIDDEN, "Writes come from the mock control panel only");
        }
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    ResponseEntity<ProblemDetail> refused(RuntimeException e) {
        log.warn("Mock panel Xbox request refused: {}", e.toString());
        ApiProblem problem = new ApiProblem(ErrorCode.INVALID, e.getMessage() == null ? "Refused" : e.getMessage());
        return ResponseEntity.status(problem.getStatusCode()).body(problem.getBody());
    }

    record ImportSource(String refreshToken) {
        /** Never shows the token, should the record be logged. */
        @Override
        public String toString() {
            return "ImportSource[refreshToken=***]";
        }
    }

    record SourceView(UUID id) {}

    record Borrow(@Nullable UUID sourceId) {}

    record SetupRequest(@Nullable UUID sourceId) {}

    record ComparisonAccount(UUID id, String username, String variant) {}

    record Comparison(List<ComparisonAccount> accounts, List<XboxComparisonSamples.Sample> samples,
                      XboxComparisonReport.Report report) {}

    /** Stores a copied Xbox refresh token in the source account; answers its id only. */
    @PostMapping("/xbox-source")
    public SourceView importSource(@RequestBody ImportSource body) {
        return new SourceView(sources.importSource(body.refreshToken()));
    }

    /** Makes a fictitious account borrow the source's Xbox link, or stop with a null source. */
    @PutMapping("/accounts/{id}/xbox-borrow")
    public void borrow(@PathVariable UUID id, @RequestBody Borrow body) {
        if (accounts.account(id).isEmpty()) {
            throw new IllegalArgumentException("Unknown fictitious account " + id);
        }
        registry.setBorrowedXbox(id, body.sourceId());
    }

    /** Creates or updates the four comparison accounts on the source's link; answers their ids by variant. */
    @PostMapping("/xbox-comparison/setup")
    public Map<String, UUID> setUp(@RequestBody SetupRequest body) {
        return setup.setUp(body.sourceId());
    }

    /** The comparison accounts, their samples and the report over {@code [from, to]} (by default the last 24 h). */
    @GetMapping("/xbox-comparison")
    public Comparison comparison(@RequestParam(required = false) @Nullable Instant from,
                                 @RequestParam(required = false) @Nullable Instant to) {
        Instant end = to == null ? Instant.now() : to;
        Instant start = from == null ? end.minus(Duration.ofHours(24)) : from;
        Map<String, String> variantByUsername = new HashMap<>();
        XboxComparisonSetup.VARIANTS.forEach(v -> variantByUsername.put(XboxComparisonSetup.usernameOf(v), v.key()));
        List<ComparisonAccount> comparisonAccounts = accounts.list().stream()
            .filter(account -> variantByUsername.containsKey(account.getTwitchUsername()))
            .map(account -> new ComparisonAccount(account.getId(), account.getTwitchUsername(),
                variantByUsername.get(account.getTwitchUsername())))
            .toList();
        XboxComparisonSamples recorder = samples.getIfAvailable();
        List<XboxComparisonSamples.Sample> taken = recorder == null ? List.of() : recorder.between(start, end);
        return new Comparison(comparisonAccounts, taken,
            XboxComparisonReport.of(taken, XboxPresenceVariant.DEVICES.key()));
    }
}
