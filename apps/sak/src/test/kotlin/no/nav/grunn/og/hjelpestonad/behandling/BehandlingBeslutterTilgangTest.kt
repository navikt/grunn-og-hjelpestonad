package no.nav.grunn.og.hjelpestonad.behandling

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.ApplicationLocalSetup
import no.nav.grunn.og.hjelpestonad.behandling.henleggBehandling.HenleggBehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.oppretteBehandling.OpprettBehandlingService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.util.UUID

/**
 * Beslutter henter behandlingen og behandlingene i fagsaken for å vise totrinnskontrollen. Lesetilgang henter det samme.
 * Kjører med ekte method security og sikkerhetsfilter.
 */
@WebMvcTest(controllers = [BehandlingController::class])
@ContextConfiguration(classes = [ApplicationLocalSetup::class])
@Import(BehandlingBeslutterTilgangTest.MetodesikkerhetConfig::class)
@AutoConfigureMockMvc
@ActiveProfiles("integrasjonstest")
class BehandlingBeslutterTilgangTest {
    @TestConfiguration
    @EnableMethodSecurity(prePostEnabled = true)
    open class MetodesikkerhetConfig

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean(relaxed = true)
    private lateinit var tilgangService: TilgangService

    @MockkBean
    private lateinit var behandlingService: BehandlingService

    @MockkBean
    private lateinit var opprettBehandlingService: OpprettBehandlingService

    @MockkBean
    private lateinit var henleggBehandlingService: HenleggBehandlingService

    @MockkBean
    private lateinit var endringshistorikkService: EndringshistorikkService

    private val fagsakId = UUID.randomUUID()
    private val behandling =
        Behandling(
            fagsakId = fagsakId,
            status = BehandlingStatus.FATTER_VEDTAK,
            resultat = BehandlingResultat.IKKE_SATT,
        )
    private val behandlingUrl = "/api/behandling/${behandling.id}"
    private val behandlingerIFagsakUrl = "/api/behandling/fagsak/$fagsakId"
    private val avslag = ManglerTilgangTilPersonFeil(avvisningskode = null)

    @BeforeEach
    fun stubbHentingAvBehandlinger() {
        every { behandlingService.hentBehandlingEllerKast(behandling.id) } returns behandling
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId) } returns listOf(behandling)
        every { endringshistorikkService.hentSisteEndring(behandling.id) } returns null
    }

    @Test
    @WithMockUser(roles = ["BESLUTTER"])
    fun `beslutter med tilgang får hente behandlingen`() {
        mockMvc.get(behandlingUrl).andExpect {
            status { isOk() }
            jsonPath("$.id") { value(behandling.id.toString()) }
        }

        verify(exactly = 1) { tilgangService.validerTilgangTilBehandling(behandling.id) }
    }

    @Test
    @WithMockUser(roles = ["BESLUTTER"])
    fun `beslutter med tilgang får hente behandlingene i fagsaken`() {
        mockMvc.get(behandlingerIFagsakUrl).andExpect {
            status { isOk() }
            jsonPath("$[0].id") { value(behandling.id.toString()) }
        }

        verify(exactly = 1) { tilgangService.validerTilgangTilFagsak(fagsakId) }
    }

    @Test
    @WithMockUser(roles = ["LESETILGANG"])
    fun `lesetilgang med tilgang får hente behandlingen og behandlingene i fagsaken`() {
        mockMvc.get(behandlingUrl).andExpect { status { isOk() } }
        mockMvc.get(behandlingerIFagsakUrl).andExpect { status { isOk() } }

        verify(exactly = 1) { tilgangService.validerTilgangTilBehandling(behandling.id) }
        verify(exactly = 1) { tilgangService.validerTilgangTilFagsak(fagsakId) }
    }

    @Test
    @WithMockUser(roles = ["BESLUTTER"])
    fun `personavslag gir 403 for beslutter og henter ikke behandlingen`() {
        every { tilgangService.validerTilgangTilBehandling(behandling.id) } throws avslag

        mockMvc.get(behandlingUrl).andExpect { status { isForbidden() } }

        verify(exactly = 0) { behandlingService.hentBehandlingEllerKast(any()) }
    }

    @Test
    @WithMockUser(roles = ["BESLUTTER"])
    fun `personavslag gir 403 for beslutter og henter ikke behandlingene i fagsaken`() {
        every { tilgangService.validerTilgangTilFagsak(fagsakId) } throws avslag

        mockMvc.get(behandlingerIFagsakUrl).andExpect { status { isForbidden() } }

        verify(exactly = 0) { behandlingService.hentBehandlingerFraFagsak(any()) }
    }

    @Test
    @WithMockUser
    fun `bruker uten rolle får ikke hente behandlinger`() {
        mockMvc.get(behandlingUrl).andExpect { status { isForbidden() } }
        mockMvc.get(behandlingerIFagsakUrl).andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilBehandling(any()) }
        verify(exactly = 0) { tilgangService.validerTilgangTilFagsak(any()) }
        verify(exactly = 0) { behandlingService.hentBehandlingEllerKast(any()) }
        verify(exactly = 0) { behandlingService.hentBehandlingerFraFagsak(any()) }
    }
}
