package fr.enimaloc.catapult.simulation.panel;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.xbox.XboxSourceAccounts;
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
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = standaloneSetup(new XboxComparisonPanelController(sources, registry, accounts)).build();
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
}
