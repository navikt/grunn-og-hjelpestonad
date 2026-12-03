package no.nav.grunn.og.hjelpestonad.migrering

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import no.nav.grunn.og.hjelpestonad.ApplicationLocalSetup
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
import org.springframework.test.web.servlet.post

/** Kontrakten frontend bruker: JSON-svaret med kanMigreres og blokkeringskodene, og at svaret ikke caches. */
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

    private val personident = "12345678901"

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
}
