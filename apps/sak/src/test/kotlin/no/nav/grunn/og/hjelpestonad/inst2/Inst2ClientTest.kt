package no.nav.grunn.og.hjelpestonad.inst2

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import io.mockk.every
import io.mockk.mockk
import no.nav.grunn.og.hjelpestonad.config.testRestClientBuilder
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.texas.TexasClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.time.LocalDateTime

class Inst2ClientTest {
    private val wireMockServer = WireMockServer(wireMockConfig().dynamicPort())

    @BeforeEach
    fun startWireMock() {
        wireMockServer.start()
    }

    @AfterEach
    fun stoppWireMock() {
        wireMockServer.stop()
    }

    @Test
    fun `deserialiserer institusjonsopphold fra en JSON-respons med nullverdier og ekstra felt`() {
        val scope = "api://test-inst2/.default"
        val texasClient = mockk<TexasClient>()
        every { texasClient.hentMaskinToken(scope) } returns "app-token"
        val inst2Client =
            Inst2Client(
                restClientBuilder = testRestClientBuilder(),
                texasClient = texasClient,
                url = wireMockServer.baseUrl(),
                scope = scope,
            )
        wireMockServer.stubFor(
            post(urlEqualTo("/api/v1/person/institusjonsopphold/soek")).willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        [
                          {
                            "oppholdId": 1001,
                            "institusjonstype": "HS",
                            "kategori": "H",
                            "varighet": "L",
                            "startdato": "2025-03-01",
                            "faktiskSluttdato": null,
                            "forventetSluttdato": "2026-12-31",
                            "kilde": "INNRAPPORTERING",
                            "endringstidspunkt": "2025-03-02T10:15:30",
                            "overfoert": false
                          }
                        ]
                        """.trimIndent(),
                    ),
            ),
        )
        val forventedeInstitusjonsopphold =
            listOf(
                Institusjonsopphold(
                    oppholdId = 1001L,
                    institusjonstype = "HS",
                    kategori = "H",
                    varighet = "L",
                    startdato = LocalDate.of(2025, 3, 1),
                    faktiskSluttdato = null,
                    forventetSluttdato = LocalDate.of(2026, 12, 31),
                    forventetGjenopptagelsesdato = null,
                    tilleggsinformasjon = null,
                    kilde = "INNRAPPORTERING",
                    endringstidspunkt = LocalDateTime.of(2025, 3, 2, 10, 15, 30),
                ),
            )

        val institusjonsopphold = inst2Client.hentInstitusjonsopphold("12345678910")

        assertEquals(forventedeInstitusjonsopphold, institusjonsopphold)
    }

    @Test
    fun `gir Feil med BAD_GATEWAY når inst2 svarer 200 uten body`() {
        val scope = "api://test-inst2/.default"
        val texasClient = mockk<TexasClient>()
        every { texasClient.hentMaskinToken(scope) } returns "app-token"
        val inst2Client =
            Inst2Client(
                restClientBuilder = testRestClientBuilder(),
                texasClient = texasClient,
                url = wireMockServer.baseUrl(),
                scope = scope,
            )
        wireMockServer.stubFor(
            post(urlEqualTo("/api/v1/person/institusjonsopphold/soek")).willReturn(
                aResponse().withStatus(200),
            ),
        )

        val feil = assertThrows<Feil> { inst2Client.hentInstitusjonsopphold("12345678910") }

        assertEquals(HttpStatus.BAD_GATEWAY, feil.httpStatus)
    }

    @Test
    fun `gir tom liste når inst2 svarer 200 med tom JSON-liste`() {
        val scope = "api://test-inst2/.default"
        val texasClient = mockk<TexasClient>()
        every { texasClient.hentMaskinToken(scope) } returns "app-token"
        val inst2Client =
            Inst2Client(
                restClientBuilder = testRestClientBuilder(),
                texasClient = texasClient,
                url = wireMockServer.baseUrl(),
                scope = scope,
            )
        wireMockServer.stubFor(
            post(urlEqualTo("/api/v1/person/institusjonsopphold/soek")).willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody("[]"),
            ),
        )

        val institusjonsopphold = inst2Client.hentInstitusjonsopphold("12345678910")

        assertEquals(emptyList<Institusjonsopphold>(), institusjonsopphold)
    }
}
