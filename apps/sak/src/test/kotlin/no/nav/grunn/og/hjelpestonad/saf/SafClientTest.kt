package no.nav.grunn.og.hjelpestonad.saf

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration
import no.nav.grunn.og.hjelpestonad.config.SafConfig
import no.nav.grunn.og.hjelpestonad.config.testRestClientBuilder
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.ManglerTilgangISafException
import no.nav.grunn.og.hjelpestonad.texas.StubTexasClient
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import java.net.URI

class SafClientTest {
    companion object {
        private lateinit var wireMockServer: WireMockServer

        @BeforeAll
        @JvmStatic
        fun startServer() {
            wireMockServer = WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort())
            wireMockServer.start()
        }

        @AfterAll
        @JvmStatic
        fun stopServer() {
            wireMockServer.stop()
        }
    }

    private lateinit var client: SafClient
    private lateinit var texasClient: StubTexasClient

    @BeforeEach
    fun setup() {
        texasClient = StubTexasClient()
        client =
            SafClient(
                safConfig =
                    SafConfig(
                        safBaseUri = URI.create("http://localhost:${wireMockServer.port()}"),
                        safScope = "api://saf/.default",
                    ),
                texasClient = texasClient,
                restClientBuilder = testRestClientBuilder(),
            )
    }

    @AfterEach
    fun resetServer() {
        wireMockServer.resetAll()
    }

    @Test
    fun `henter journalposter med OBO-token`() {
        wireMockServer.stubFor(
            post(urlEqualTo("/graphql"))
                .withHeader("Authorization", equalTo("Bearer obo-token"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"data":{"dokumentoversiktBruker":{"journalposter":[]}}}"""),
                ),
        )

        val journalpostliste =
            client.hentJournalpostlisteForBruker(
                JournalposterForBrukerRequest(
                    brukerId = Bruker(id = "12345678901", type = BrukerIdType.FNR),
                    tema = listOf(Arkivtema.GRU),
                    journalposttype = listOf(Journalposttype.I),
                    antall = 10,
                ),
            )

        assertTrue(journalpostliste.journalposter.isNullOrEmpty())
        assertEquals(listOf("api://saf/.default"), texasClient.requestedOboAudiences)
    }

    @Test
    fun `henter dokument med OBO-token`() {
        val dokument = "%PDF-test".encodeToByteArray()
        wireMockServer.stubFor(
            get(urlEqualTo("/rest/hentdokument/1/2/ARKIV"))
                .withHeader("Authorization", equalTo("Bearer obo-token"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/pdf")
                        .withBody(dokument),
                ),
        )

        assertArrayEquals(dokument, client.hentDokument(journalpostId = "1", dokumentInfoId = "2"))
        assertEquals(listOf("api://saf/.default"), texasClient.requestedOboAudiences)
    }

    @Test
    fun `kaster ManglerTilgangISafException når SAF svarer med forbidden`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Tilgang til ... ble avvist","extensions":{"code":"forbidden","classification":"DataFetchingException"}}]}""",
        )

        val manglerTilgangFeil =
            assertThrows(ManglerTilgangISafException::class.java) {
                client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
            }

        assertEquals("Du har ikke tilgang til dokumenter for denne personen", manglerTilgangFeil.melding)
    }

    @Test
    fun `kaster SafException når SAF svarer med annen feilkode`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Intern feil","extensions":{"code":"server_error","classification":"ExecutionAborted"}}]}""",
        )

        val safFeil =
            assertThrows(SafException::class.java) {
                client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
            }

        assertEquals("Feil ved hentJournalpostlisteForBruker: Intern feil", safFeil.message)
    }

    @Test
    fun `kaster SafException når SAF-feil mangler feilkode`() {
        stubSafSvar("""{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Noe gikk galt"}]}""")

        assertThrows(SafException::class.java) {
            client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
        }
    }

    @Test
    fun `kaster ManglerTilgangISafException når forbidden finnes blant flere feil`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Intern feil","extensions":{"code":"server_error"}},{"message":"Tilgang avvist","extensions":{"code":"forbidden"}}]}""",
        )

        assertThrows(ManglerTilgangISafException::class.java) {
            client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
        }
    }

    @Test
    fun `kaster SafException når server_error har høyere prioritet enn not_found`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Finner ikke","extensions":{"code":"not_found"}},{"message":"Intern feil","extensions":{"code":"server_error"}}]}""",
        )

        assertThrows(SafException::class.java) {
            client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
        }
    }

    @Test
    fun `kaster Feil med 404 når SAF svarer med not_found`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Finner ikke","extensions":{"code":"not_found"}}]}""",
        )

        val notFoundFeil =
            assertThrows(Feil::class.java) {
                client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
            }

        assertEquals(HttpStatus.NOT_FOUND, notFoundFeil.httpStatus)
        assertEquals("Fant ikke dokumenter i SAF", notFoundFeil.melding)
    }

    @Test
    fun `kaster Feil med 400 når SAF svarer med bad_request`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Ugyldig","extensions":{"code":"bad_request"}}]}""",
        )

        val badRequestFeil =
            assertThrows(Feil::class.java) {
                client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
            }

        assertEquals(HttpStatus.BAD_REQUEST, badRequestFeil.httpStatus)
        assertEquals("Ugyldig forespørsel mot SAF", badRequestFeil.melding)
    }

    @Test
    fun `kaster SafException når SAF svarer med ukjent feilkode uten å krasje deserialisering`() {
        stubSafSvar(
            """{"data":{"dokumentoversiktBruker":null},"errors":[{"message":"Noe nytt","extensions":{"code":"ukjent_kode"}}]}""",
        )

        val safFeil =
            assertThrows(SafException::class.java) {
                client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
            }

        assertEquals("Feil ved hentJournalpostlisteForBruker: Noe nytt", safFeil.message)
    }

    @Test
    fun `kaster SafException når SAF-svar mangler dokumentoversikt uten feil`() {
        stubSafSvar("""{"data":{"dokumentoversiktBruker":null}}""")

        assertThrows(SafException::class.java) {
            client.hentJournalpostlisteForBruker(journalposterForBrukerRequest())
        }
    }

    private fun stubSafSvar(body: String) {
        wireMockServer.stubFor(
            post(urlEqualTo("/graphql"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(body),
                ),
        )
    }

    private fun journalposterForBrukerRequest() =
        JournalposterForBrukerRequest(
            brukerId = Bruker(id = "12345678901", type = BrukerIdType.FNR),
            tema = listOf(Arkivtema.GRU),
            journalposttype = listOf(Journalposttype.I),
            antall = 10,
        )
}
