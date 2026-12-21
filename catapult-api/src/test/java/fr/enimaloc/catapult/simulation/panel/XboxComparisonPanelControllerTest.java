package fr.enimaloc.catapult.simulation.panel;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSamples;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSetup;
import fr.enimaloc.catapult.simulation.xbox.XboxSourceAccounts;
import fr.enimaloc.catapult.simulation.twitch.SimulationFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class XboxComparisonPanelControllerTest {

    private static final String API = "/api/internal/mock";

    private final XboxSourceAccounts sources = mock(XboxSourceAccounts.class);
    private final SimulationRegistry registry = mock(SimulationRegistry.class);
    private final FictitiousAccountService accounts = mock(FictitiousAccountService.class);
    private final XboxComparisonSetup setup = mock(XboxComparisonSetup.class);
    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path dir;
    private XboxComparisonSamples samples;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        samples = new XboxComparisonSamples(dir.resolve("samples.jsonl"), java.time.Clock.systemUTC());
        mvc = standaloneSetup(new XboxComparisonPanelController(sources, registry, accounts, setup,
            SimulationFixture.providerOf(samples))).build();
    }

    @Test
    void xboxSourceImport_neverEchoesTheToken() throws Exception {
        UUID id = UUID.randomUUID();
        when(sources.importSource("M.C123-secret")).thenReturn(id);

        String body = mvc.perform(post(API + "/xbox-source").header(MockPanelApiController.PANEL_HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"M.C123-secret\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(body).contains(id.toString()).doesNotContain("M.C123-secret");
    }

    @Test
    void writesNeedThePanelHeader() throws Exception {
        mvc.perform(post(API + "/xbox-source").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"x\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void borrowSetsTheSource() throws Exception {
        UUID borrower = UUID.randomUUID();
        UUID source = UUID.randomUUID();
        when(accounts.account(borrower)).thenReturn(Optional.of(new UserAccount()));

        mvc.perform(put(API + "/accounts/{id}/xbox-borrow", borrower).header(MockPanelApiController.PANEL_HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"sourceId\":\"" + source + "\"}"))
            .andExpect(status().isOk());

        verify(registry).setBorrowedXbox(borrower, source);
    }

    @Test
    void setupPinsTheAccounts() throws Exception {
        UUID source = UUID.randomUUID();
        UUID enabled = UUID.randomUUID();
        when(setup.setUp(source)).thenReturn(java.util.Map.of("enabled", enabled));

        String body = mvc.perform(post(API + "/xbox-comparison/setup").header(MockPanelApiController.PANEL_HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"sourceId\":\"" + source + "\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(body).contains(enabled.toString());
    }

    @Test
    void setupWithoutSourceIsRefused() throws Exception {
        when(setup.setUp(null)).thenThrow(new IllegalArgumentException("Unknown source account null"));

        mvc.perform(post(API + "/xbox-comparison/setup").header(MockPanelApiController.PANEL_HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void comparisonReturnsTheReport() throws Exception {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setTwitchUsername("xbox-richpresence");
        when(accounts.list()).thenReturn(java.util.List.of(account));
        java.time.Instant now = java.time.Instant.now();
        samples.record(new XboxComparisonSamples.Sample(now.minusSeconds(120), account.getId(), "richpresence",
            null, null, "rta-richpresence"));
        samples.record(new XboxComparisonSamples.Sample(now.minusSeconds(60), account.getId(), "richpresence",
            "1", "Halo", "rta-richpresence"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(API + "/xbox-comparison"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.accounts[0].username").value("xbox-richpresence"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.accounts[0].variant").value("richpresence"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.samples.length()").value(2))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.report.referenceVariant").value("enabled"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.report.transitions[0].kind").value("start"));
    }
}
