package no.nav.grunn.og.hjelpestonad.oppgave

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.grunn.og.hjelpestonad.logging.gjeldendeTraceId
import no.nav.grunn.og.hjelpestonad.texas.TexasClient
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.client.body
import java.net.URI
import java.util.UUID

@Component
class OppgaveClient(
    private val texasClient: TexasClient,
    @Value("\${integrasjoner.oppgave.url}")
    oppgaveUrl: String,
    @Value("\${integrasjoner.oppgave.scope}")
    private val oppgaveScope: URI,
    restClientBuilder: RestClient.Builder,
) {
    private val logger = LoggerFactory.getLogger(OppgaveClient::class.java)
    private val secureLogger = LoggerFactory.getLogger("secureLogger")
    private val restClient = restClientBuilder.clone().baseUrl(oppgaveUrl).build()

    fun opprettOppgaveM2M(oppgaveRequest: LagOppgaveRequest): OppgaveDto {
        logger.info("Sender opprettOppgave request til Oppgave-service")
        val maskinToken = texasClient.hentMaskinToken(oppgaveScope.toString())

        return hentOppgaveRespons("opprette oppgave") {
            try {
                restClient
                    .post()
                    .uri(API_BASE_URL)
                    .headers { headers ->
                        headers.setBearerAuth(maskinToken)
                        headers.set("X-Correlation-ID", hentKorrelasjonsId())
                    }.body(oppgaveRequest)
                    .retrieve()
                    .body<OppgaveDto>()
            } catch (feil: RestClientResponseException) {
                if (feil.statusCode != HttpStatus.CONFLICT) throw feil
                hentOppgaveFraDuplikatsvar(oppgaveRequest, feil)
            }
        }.also { response ->
            logger.info("Oppgave opprettet med id: {}", response.id)
        }
    }

    private fun hentOppgaveFraDuplikatsvar(
        oppgaveRequest: LagOppgaveRequest,
        feil: RestClientResponseException,
    ): OppgaveDto {
        val duplikatsvar =
            checkNotNull(feil.getResponseBodyAs(OppgaveDuplikatsvar::class.java)) { "Oppgave returnerte et tomt konfliktsvar" }
        check(duplikatsvar.oppgaveId > 0) { "Konfliktsvaret fra Oppgave mangler en gyldig oppgave-ID" }

        val gosysOppgave = hentOppgaveM2M(duplikatsvar.oppgaveId)
        check(
            gosysOppgave.id == duplikatsvar.oppgaveId &&
                gosysOppgave.saksreferanse == oppgaveRequest.saksreferanse &&
                gosysOppgave.oppgavetype == oppgaveRequest.oppgavetype.name &&
                gosysOppgave.behandlesAvApplikasjon == oppgaveRequest.behandlesAvApplikasjon,
        ) { "Oppgaven fra duplikatsvaret samsvarer ikke med opprettelseskallet" }
        return gosysOppgave
    }

    // TODO: Dette må kanskje gjøres med OBO, vi ser på dette siden.
    fun hentOppgaveM2M(oppgaveId: Long): OppgaveDto {
        logger.info("Henter oppgave med id={} fra Oppgave-service", oppgaveId)
        val maskinToken = texasClient.hentMaskinToken(oppgaveScope.toString())

        return hentOppgaveRespons("hente oppgave med id=$oppgaveId") {
            restClient
                .get()
                .uri("$API_BASE_URL/{oppgaveId}", oppgaveId)
                .headers { headers ->
                    headers.setBearerAuth(maskinToken)
                    headers.set("X-Correlation-ID", hentKorrelasjonsId())
                }.retrieve()
                .body(OppgaveDto::class.java)
        }.also { response ->
            logger.info("Hentet oppgave med id: {}", response.id)
        }
    }

    fun fordelOppgave(
        oppgaveId: Long,
        saksbehandler: String,
        versjon: Int,
    ): Long {
        logger.info("Fordeler oppgave med id={} til saksbehandler={}", oppgaveId, saksbehandler)
        val oppdatertOppgave =
            oppdaterOppgave(
                oppgaveId = oppgaveId,
                body =
                    mapOf(
                        "id" to oppgaveId,
                        "tilordnetRessurs" to saksbehandler,
                        "versjon" to versjon,
                    ),
            )
        return oppdatertOppgave.id ?: throw RuntimeException("Oppdatert oppgave mangler id")
    }

    fun fjernTilordnetRessurs(
        oppgaveId: Long,
        versjon: Int,
    ) {
        logger.info("Fjerner tilordnetRessurs fra oppgave med id={}", oppgaveId)
        oppdaterOppgave(
            oppgaveId = oppgaveId,
            body =
                mapOf(
                    "id" to oppgaveId,
                    "tilordnetRessurs" to "",
                    "versjon" to versjon,
                ),
        )
    }

    fun ferdigstillOppgave(
        oppgaveId: Long,
        versjon: Int,
    ) {
        logger.info("Ferdigstiller oppgave med id={}", oppgaveId)
        oppdaterOppgave(
            oppgaveId = oppgaveId,
            body =
                mapOf(
                    "id" to oppgaveId,
                    "status" to "FERDIGSTILT",
                    "versjon" to versjon,
                    "tilordnetRessurs" to "",
                ),
        )
        logger.info("Oppgave ferdigstilt med id: {}", oppgaveId)
    }

    private fun oppdaterOppgave(
        oppgaveId: Long,
        body: Map<String, Any>,
    ): OppgaveDto {
        val maskinToken = texasClient.hentMaskinToken(oppgaveScope.toString())

        return hentOppgaveRespons("oppdatere oppgave med id=$oppgaveId") {
            restClient
                .patch()
                .uri("$API_BASE_URL/{oppgaveId}", oppgaveId)
                .headers { headers ->
                    headers.setBearerAuth(maskinToken)
                    headers.set("X-Correlation-ID", hentKorrelasjonsId())
                }.body(body)
                .retrieve()
                .body<OppgaveDto>()
        }.also { response ->
            logger.info("Oppgave oppdatert med id: {}", response.id)
        }
    }

    private fun hentOppgaveRespons(
        operasjon: String,
        kall: () -> OppgaveDto?,
    ): OppgaveDto =
        try {
            kall() ?: throw NoSuchElementException("Tom respons fra oppgave")
        } catch (e: Exception) {
            logger.error("Kall til Oppgave feilet")
            secureLogger.error("Feil: klarte ikke {}", operasjon, e)
            throw e
        }

    private fun hentKorrelasjonsId(): String = gjeldendeTraceId() ?: UUID.randomUUID().toString()

    companion object {
        private const val API_BASE_URL = "/api/v1/oppgaver"
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
private data class OppgaveDuplikatsvar(
    val oppgaveId: Long,
)

data class LagOppgaveRequest(
    val personident: String,
    val saksreferanse: String,
    val prioritet: OppgavePrioritet = OppgavePrioritet.NORM,
    val tema: Tema,
    val behandlingstema: String? = null,
    val behandlingstype: String? = null, // TODO Avklar og sett riktig behandlingstype for GRU.
    val fristFerdigstillelse: String,
    val aktivDato: String,
    val oppgavetype: OppgavetypeGRU,
    val beskrivelse: String,
    val tilordnetRessurs: String? = null,
    val behandlesAvApplikasjon: String,
    // Null betyr at Oppgave fordeler oppgaven etter arbeidsfordelingen i Norg2. Oppgave spør da arbeidsfordeling-facade,
    // som tar hensyn til geografi, skjerming og adressebeskyttelse. Sett enheten bare når den er kjent fra saksbehandler.
    // https://github.com/navikt/oppgave/blob/master/src/main/java/no/nav/oppgave/oppgave/json/OpprettOppgaveRequest.java
    // https://github.com/navikt/arbeidsfordeling-facade/blob/master/README.md
    val tildeltEnhetsnr: String? = null,
    // Idempotensnøkkel for duplikatkontroll i Oppgave v1, ikke oppgave-ID eller sporings-ID
    val uuid: UUID,
)
