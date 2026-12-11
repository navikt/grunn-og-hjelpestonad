package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.prosessering.ProsesseringSecurityConfig
import no.nav.grunn.og.hjelpestonad.prosessering.ProsesseringTilgang
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc

@SpringJUnitWebConfig(KonsistensavstemmingControllerTest.TestConfig::class)
class KonsistensavstemmingControllerTest {
    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(KonsistensavstemmingController::class, ProsesseringSecurityConfig::class, ProsesseringTilgang::class)
    open class TestConfig {
        @Bean
        open fun konsistensavstemmingPlanleggingService(): KonsistensavstemmingPlanleggingService = mockk()

        @Bean
        open fun jwtDecoder(): JwtDecoder = JwtDecoder { throw BadJwtException("Ugyldig token") }
    }

    @Autowired private lateinit var webApplicationContext: WebApplicationContext

    @Autowired private lateinit var konsistensavstemmingPlanleggingService: KonsistensavstemmingPlanleggingService

    private lateinit var mockMvc: MockMvc

    @BeforeEach
    fun settOpp() {
        clearMocks(konsistensavstemmingPlanleggingService)
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply<DefaultMockMvcBuilder>(springSecurity()).build()
    }

    @Test
    fun `delegert bruker med prosesseringsrollen kan aktivere avstemmingskjeden`() {
        every { konsistensavstemmingPlanleggingService.aktiver() } just runs

        mockMvc.post(AKTIVERINGSSTI) { with(brukertoken()) }.andExpect { status { isNoContent() } }

        verify(exactly = 1) { konsistensavstemmingPlanleggingService.aktiver() }
    }

    @Test
    fun `manglende token gir 401 uten aktivering`() {
        mockMvc.post(AKTIVERINGSSTI).andExpect { status { isUnauthorized() } }

        verify { konsistensavstemmingPlanleggingService wasNot Called }
    }

    @Test
    fun `bruker uten prosesseringsrollen og maskintoken avvises uten aktivering`() {
        mockMvc.post(AKTIVERINGSSTI) { with(brukertoken(gruppe = "annen-gruppe")) }.andExpect { status { isForbidden() } }
        mockMvc.post(AKTIVERINGSSTI) { with(brukertoken(identitetstype = "app")) }.andExpect { status { isForbidden() } }

        verify { konsistensavstemmingPlanleggingService wasNot Called }
    }

    private fun brukertoken(
        gruppe: String = "bbda72af-39ba-48bc-992b-341161bf21f1",
        identitetstype: String = "user",
    ) = jwt().jwt {
        it.subject("bruker-subjekt")
        it.claim("oid", "bruker-objekt")
        it.claim("idtyp", identitetstype)
        it.claim("scp", "access_as_user")
        it.claim("NAVident", "Z123456")
        it.claim("groups", listOf(gruppe))
    }

    private companion object {
        const val AKTIVERINGSSTI = "/api/prosessering/konsistensavstemming/aktiver"
    }
}
