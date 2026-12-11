package no.nav.grunn.og.hjelpestonad.saf

import no.nav.grunn.og.hjelpestonad.config.SafConfig
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.ManglerTilgangISafException
import no.nav.grunn.og.hjelpestonad.texas.TexasClient
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.util.UUID

@Service
class SafClient(
    val safConfig: SafConfig,
    private val texasClient: TexasClient,
    restClientBuilder: RestClient.Builder,
) {
    private val logger = LoggerFactory.getLogger(SafClient::class.java)
    private val secureLogger = LoggerFactory.getLogger("secureLogger")
    private val safGraphqlClient = restClientBuilder.clone().baseUrl(safConfig.safUri.toString()).build()
    private val safDocumentClient = restClientBuilder.clone().baseUrl(safConfig.safBaseUri.toString()).build()

    fun hentJournalpostlisteForBruker(
        variables: JournalposterForBrukerRequest,
    ): Journalpostliste {
        val request =
            SafJournalpostRequest(
                query = SafConfig.hentJournalposterBrukerQuery,
                variables = variables.tilSafRequestForBruker(),
            )

        logger.info("Utfører SAF-operasjon: hentJournalpostlisteForBruker")

        return try {
            val response =
                safGraphqlClient
                    .post()
                    .uri("")
                    .headers { it.addAll(lagSafHeaders(MediaType.APPLICATION_JSON)) }
                    .body(request)
                    .retrieve()
                    .body(SafJournalpostResponse::class.java)
                    ?: throw SafException("Ingen respons fra SAF for hentJournalpostlisteForBruker")

            håndterSafErrrors(response.errors, "hentJournalpostlisteForBruker")

            response.data?.dokumentoversiktBruker
                ?: throw SafException("Mangler dokumentoversikt i svar fra SAF for brukerId")
        } catch (e: SafException) {
            throw e
        } catch (e: ManglerTilgangISafException) {
            throw e
        } catch (e: Exception) {
            logger.error("Teknisk feil ved SAF-operasjon: hentJournalpostlisteForBruker")
            secureLogger.error("Teknisk feil ved SAF-operasjon: hentJournalpostlisteForBruker", e)
            throw SafException("Teknisk feil ved hentJournalpostlisteForBruker", e)
        }
    }

    fun hentDokument(
        journalpostId: String,
        dokumentInfoId: String,
    ): ByteArray {
        logger.info("Henter dokument fra SAF")

        return try {
            safDocumentClient
                .get()
                .uri("/rest/hentdokument/{journalpostId}/{dokumentInfoId}/ARKIV", journalpostId, dokumentInfoId)
                .headers { it.addAll(lagSafHeaders(MediaType.APPLICATION_PDF)) }
                .retrieve()
                .body(ByteArray::class.java)
                ?.also { logger.info("Hentet dokument fra SAF") }
                ?: throw NoSuchElementException("Tomt svar fra SAF")
        } catch (e: Exception) {
            logger.error("Feil ved henting av dokument fra SAF")
            secureLogger.error("Feil ved henting av dokument fra SAF", e)
            throw e
        }
    }

    private fun håndterSafErrrors(
        errors: List<SafError>?,
        operasjon: String,
    ) {
        if (!errors.isNullOrEmpty()) {
            val feil =
                if (errors.any { it.extensions?.code.equals("forbidden", ignoreCase = true) }) {
                    ManglerTilgangISafException(melding = "Du har ikke tilgang til dokumenter for denne personen")
                } else {
                    SafException(
                        "Feil ved $operasjon: ${errors.first().message ?: "Ukjent feil"}",
                    )
                }
            logger.warn("SAF returnerte {} feil ved {}", errors.size, operasjon)
            secureLogger.warn("SAF returnerte feil ved {}: {}", operasjon, errors, feil)
            throw feil
        }
    }

    private fun lagSafHeaders(accept: MediaType): HttpHeaders =
        HttpHeaders().apply {
            setBearerAuth(texasClient.hentOboToken(safConfig.safScope))
            contentType = MediaType.APPLICATION_JSON
            this.accept = listOf(accept)
            add(NAV_CALL_ID, UUID.randomUUID().toString())
        }

    companion object {
        private const val NAV_CALL_ID = "Nav-Callid"
    }
}
