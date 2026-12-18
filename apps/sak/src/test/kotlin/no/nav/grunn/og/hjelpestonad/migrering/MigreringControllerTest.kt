package no.nav.grunn.og.hjelpestonad.migrering

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.justRun
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.grunn.og.hjelpestonad.ApplicationLocalSetup
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import java.util.UUID

/** Kontraktene for validering, asynkron start og manuell opprettelse. */
@WebMvcTest(MigreringController::class)
@ContextConfiguration(classes = [ApplicationLocalSetup::class])
@Import(MigreringControllerTest.MetodesikkerhetConfig::class)
@AutoConfigureMockMvc
@ActiveProfiles("integrasjonstest")
class MigreringControllerTest {
    @TestConfiguration
    @EnableMethodSecurity(prePostEnabled = true)
    open class MetodesikkerhetConfig

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var migreringValideringService: MigreringValideringService

    @MockkBean
    private lateinit var startMigreringService: StartMigreringService

    @MockkBean
    private lateinit var migreringService: MigreringService

    @MockkBean
    private lateinit var tilgangService: TilgangService

    private val personident = "12345678901"

    @BeforeEach
    fun tillatTilgangTilPerson() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `svarer 200 med kanMigreres, blokkeringskodene og no-store`() {
        every { migreringValideringService.validerMigrering(personident) } returns
            MigreringValideringResponse(blokkeringer = listOf(MigreringBlokkering.INGEN_GRUNNSTØNAD))

        mockMvc
            .post("/api/migrering/valider") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect {
                status { isOk() }
                header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
                jsonPath("$.kanMigreres") { value(false) }
                jsonPath("$.blokkeringer") { value(containsInAnyOrder("INGEN_GRUNNSTØNAD")) }
            }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `opprettet migrering svarer 201 uten personident i svaret`() {
        val migrering = Migrering(personident = personident, status = MigreringStatus.STARTET, blokkeringer = emptySet(), opprettetAv = "Z123456")
        every { startMigreringService.start(personident) } returns OpprettMigreringResultat(migrering, opprettet = true)

        mockMvc
            .post("/api/migrering") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect {
                status { isCreated() }
                header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
                jsonPath("$.id") { value(migrering.id.toString()) }
                jsonPath("$.status") { value("STARTET") }
                jsonPath("$.personident") { doesNotExist() }
            }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `avvist migrering svarer 200 med blokkeringene`() {
        val migrering = Migrering(personident = personident, status = MigreringStatus.AVVIST, blokkeringer = setOf(MigreringBlokkering.DØD), opprettetAv = "Z123456")
        every { startMigreringService.start(personident) } returns OpprettMigreringResultat(migrering, opprettet = false)

        mockMvc
            .post("/api/migrering") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.blokkeringer[0]") { value("DØD") }
            }
    }

    @Test
    @WithMockUser(roles = ["LESETILGANG"])
    fun `krever saksbehandlerrolle for å starte migrering`() {
        mockMvc
            .post("/api/migrering") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect { status { isForbidden() } }

        verify(exactly = 0) { startMigreringService.start(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `tilgangsavslag stopper oppslag av eksisterende migrering`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws ManglerTilgangTilPersonFeil(null)

        mockMvc
            .post("/api/migrering") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect { status { isForbidden() } }

        verify(exactly = 0) { startMigreringService.start(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `ugyldig personident avvises før oppslag av migrering`() {
        val ugyldigPersonident = "123"

        mockMvc
            .post("/api/migrering") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$ugyldigPersonident"}"""
            }.andExpect { status { isBadRequest() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { startMigreringService.start(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `manuell migrering svarer 201 med behandlings-id etter personsjekk`() {
        val manuellMigreringRequest = ManuellMigreringRequest(personident = personident)
        val manuellMigreringResponse =
            ManuellMigreringResponse(
                fagsakPersonId = UUID.randomUUID(),
                behandlingId = UUID.randomUUID(),
                behandlingStatus = BehandlingStatus.UTREDES,
                gjeldendeSteg = BehandlingSteg.INNGANGSVILKÅR,
            )
        every { migreringService.opprettMigreringsbehandling(manuellMigreringRequest) } returns manuellMigreringResponse

        mockMvc
            .post("/api/migrering/manuell") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect {
                status { isCreated() }
                header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
                jsonPath("$.behandlingId") { value(manuellMigreringResponse.behandlingId.toString()) }
                jsonPath("$.personident") { doesNotExist() }
            }

        verifyOrder {
            tilgangService.validerTilgangTilPerson(personident)
            migreringService.opprettMigreringsbehandling(manuellMigreringRequest)
        }
    }

    @Test
    @WithMockUser(roles = ["LESETILGANG"])
    fun `krever saksbehandlerrolle for manuell migrering`() {
        mockMvc
            .post("/api/migrering/manuell") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringService.opprettMigreringsbehandling(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `tilgangsavslag stopper manuell opprettelse`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws ManglerTilgangTilPersonFeil(null)

        mockMvc
            .post("/api/migrering/manuell") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"personident":"$personident"}"""
            }.andExpect { status { isForbidden() } }

        verify(exactly = 0) { migreringService.opprettMigreringsbehandling(any()) }
    }
}
