package no.nav.grunn.og.hjelpestonad.migrering

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.grunn.og.hjelpestonad.ApplicationLocalSetup
import no.nav.grunn.og.hjelpestonad.pdl.PdlException
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangsmaskinException
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.containsString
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
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.post

@WebMvcTest(MigreringController::class)
@ContextConfiguration(classes = [ApplicationLocalSetup::class])
@Import(MigreringValideringService::class, MigreringControllerTest.MetodesikkerhetConfig::class)
@AutoConfigureMockMvc
@ActiveProfiles("integrasjonstest")
class MigreringControllerTest {
    @TestConfiguration
    @EnableMethodSecurity(prePostEnabled = true)
    open class MetodesikkerhetConfig

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean(relaxed = true)
    private lateinit var tilgangService: TilgangService

    @MockkBean
    private lateinit var migreringPersonValideringService: MigreringPersonValideringService

    private val personident = "12345678901"

    @Test
    fun `uautentisert bruker får ikke utføre personvalidering`() {
        postJson().andExpect { status { isUnauthorized() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `saksbehandler får 200 med tomme blokkeringer og no-store når personkontrollen er bestått`() {
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = emptySet())

        postJson().andExpect {
            status { isOk() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            jsonPath("$.kanMigreres") { value(true) }
            jsonPath("$.blokkeringer") { isEmpty() }
            jsonPath("$.personident") { doesNotExist() }
        }

        verifyOrder {
            tilgangService.validerTilgangTilPerson(personident)
            migreringPersonValideringService.validerPersonForMigrering(personident)
        }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `faglige blokkeringer gir 200 med stabile koder og no-store`() {
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = PersonblokkeringForMigrering.entries.toSet())

        postJson().andExpect {
            status { isOk() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            jsonPath("$.kanMigreres") { value(false) }
            jsonPath("$.blokkeringer") { value(containsInAnyOrder("DØD", "FALSK_IDENTITET")) }
        }
    }

    @Test
    @WithMockUser(roles = ["LESETILGANG", "BESLUTTER", "PROSESSERING"])
    fun `andre roller uten saksbehandler får 403 før tilgangssjekk og personvalidering`() {
        postJson().andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `tilgangsavslag gir 403 uten personvalidering`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws ManglerTilgangTilPersonFeil(avvisningskode = null)

        postJson().andExpect { status { isForbidden() } }

        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `teknisk tilgangsfeil gir 503 uten personvalidering`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws TilgangsmaskinException("Teknisk feil")

        postJson().andExpect { status { isServiceUnavailable() } }

        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `ugyldig personident gir 400 uten tilgangssjekk eller personvalidering`() {
        postJson(personident = "ugyldig").andExpect { status { isBadRequest() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `PDL-feil gir 500 og ikke et godkjent eller blokkert migreringsresultat`() {
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } throws PdlException("Teknisk feil")

        postJson().andExpect {
            status { isInternalServerError() }
            jsonPath("$.kanMigreres") { doesNotExist() }
            jsonPath("$.blokkeringer") { doesNotExist() }
        }
    }

    private fun postJson(personident: String = this.personident): ResultActionsDsl =
        mockMvc.post("/api/migrering/valider") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"personident":"$personident"}"""
        }
}
