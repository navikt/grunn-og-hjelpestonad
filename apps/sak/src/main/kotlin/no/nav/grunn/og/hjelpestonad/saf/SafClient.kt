package no.nav.grunn.og.hjelpestonad.saf

import no.nav.grunn.og.hjelpestonad.config.SafConfig
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.ManglerTilgangISafException
import no.nav.grunn.og.hjelpestonad.texas.TexasClient
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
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
                    .body<SafJournalpostResponse>()
                    ?: throw SafException("Ingen respons fra SAF for hentJournalpostlisteForBruker")

            håndterSafErrors(response.errors, "hentJournalpostlisteForBruker")

            response.data?.dokumentoversiktBruker
                ?: throw SafException("Mangler dokumentoversikt i svar fra SAF for brukerId")
        } catch (e: SafException) {
            throw e
        } catch (e: ManglerTilgangISafException) {
            throw e
        } catch (e: Feil) {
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

    private fun håndterSafErrors(
        errors: List<SafError>?,
        operasjon: String,
    ) {
        if (errors.isNullOrEmpty()) return

        val safErrorCode =
            errors
                .mapNotNull { it.extensions?.code }
                .maxByOrNull { it.priority }
                ?: SafErrorCode.SERVER_ERROR

        val feilSomKastes: RuntimeException =
            when (safErrorCode) {
                SafErrorCode.FORBIDDEN -> ManglerTilgangISafException(melding = "Du har ikke tilgang til dokumenter for denne personen")
                SafErrorCode.NOT_FOUND -> Feil(melding = "Fant ikke dokumenter i SAF", httpStatus = HttpStatus.NOT_FOUND)
                SafErrorCode.BAD_REQUEST -> Feil(melding = "Ugyldig forespørsel mot SAF", httpStatus = HttpStatus.BAD_REQUEST)
                SafErrorCode.SERVER_ERROR -> SafException("Feil ved $operasjon: ${errors.first().message ?: "Ukjent feil"}")
            }

        logger.warn("SAF returnerte {} feil ved {}, safErrorCode={}", errors.size, operasjon, safErrorCode)
        secureLogger.warn("SAF returnerte feil ved {}: {}", operasjon, errors, feilSomKastes)
        throw feilSomKastes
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
