package no.nav.grunn.og.hjelpestonad.oppgave

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.validation.constraints.Pattern
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

@Service
class OppgaveService(
    private val fagsakRepository: FagsakRepository,
    private val fagsakPersonRepository: FagsakPersonRepository,
    private val oppgaveClient: OppgaveClient,
    private val oppgaveRepository: OppgaveRepository,
    private val behandlingService: BehandlingService,
) {
    private val logger = LoggerFactory.getLogger(OppgaveService::class.java)

    fun opprettBehandleSakOppgave(
        behandling: Behandling,
        saksbehandler: String,
        tildeltEnhetsnr: String,
        idempotensUuid: UUID,
    ) {
        logger.info("Skal opprette behandle sak oppgave for behandling=${behandling.id} saksbehandler=$saksbehandler")

        val fagsak = fagsakRepository.findByIdOrNull(behandling.fagsakId) ?: throw IllegalStateException("Finner ikke fagsak med id=${behandling.fagsakId}")
        val fagsakPerson = fagsakPersonRepository.findByIdOrNull(fagsak.fagsakPersonId) ?: throw IllegalStateException("Finner ikke fagsakPerson med id=${fagsak.fagsakPersonId}")
        val personident: Personident = fagsakPerson.aktivIdent()

        val oppgaveRequest = lagOpprettBehandleSakOppgaveRequest(personident = personident, fagsak = fagsak, behandling = behandling, saksbehandler = saksbehandler, tildeltEnhetsnr = tildeltEnhetsnr, idempotensUuid = idempotensUuid)
        opprettOgLagreOppgave(behandling.id, oppgaveRequest)
    }

    fun fordelOppgave(
        behandlingId: UUID,
        saksbehandler: String,
    ): Long {
        logger.info("Fordeler oppgave for behandling=$behandlingId til saksbehandler=$saksbehandler")

        val oppgave =
            hentOppgaveForBehandling(behandlingId)
                ?: throw Feil(
                    melding = "Finner ikke oppgave for behandling=$behandlingId",
                    httpStatus = HttpStatus.NOT_FOUND,
                )

        val gosysOppgave = oppgaveClient.hentOppgaveM2M(oppgave.gsakOppgaveId)

        if (gosysOppgave.tilordnetRessurs == saksbehandler) {
            logger.info("Oppgave allerede tildelt saksbehandler=$saksbehandler")
            return gosysOppgave.id ?: throw IllegalStateException("Oppgave mangler id")
        }

        val versjon = gosysOppgave.versjon ?: throw IllegalStateException("Oppgave mangler versjon")

        return oppgaveClient.fordelOppgave(
            oppgaveId = oppgave.gsakOppgaveId,
            saksbehandler = saksbehandler,
            versjon = versjon,
        )
    }

    fun opprettBehandleVedtakOppgave(
        behandlingId: UUID,
        idempotensUuid: UUID,
    ) {
        logger.info("Oppretter behandle vedtak oppgave for behandling=$behandlingId")

        val fagsak = hentFagsakForBehandling(behandlingId)
        val fagsakPerson = fagsakPersonRepository.findByIdOrNull(fagsak.fagsakPersonId) ?: throw IllegalStateException("Finner ikke fagsakPerson")
        val personident = fagsakPerson.aktivIdent()
        val gosysOppgave = hentGosysOppgave(behandlingId)

        val oppgaveRequest =
            LagOppgaveRequest(
                personident = personident.ident,
                saksreferanse = fagsak.eksternId.toString(),
                prioritet = OppgavePrioritet.NORM,
                tema = Tema.GRU,
                behandlingstema = fagsak.stønadstype.tilBehandlingstema(),
                fristFerdigstillelse = OppgaveUtil.lagFristForOppgave().format(DateTimeFormatter.ISO_DATE),
                aktivDato = LocalDate.now().format(DateTimeFormatter.ISO_DATE),
                oppgavetype = OppgavetypeGRU.BEH_VED,
                beskrivelse = "Behandle vedtak for behandling=$behandlingId",
                tilordnetRessurs = null,
                behandlesAvApplikasjon = "grunn-og-hjelpestonad",
                tildeltEnhetsnr = gosysOppgave.tildeltEnhetsnr ?: throw IllegalStateException("Oppgave mangler tildeltEnhetsnr"),
                uuid = idempotensUuid,
            )

        opprettOgLagreOppgave(behandlingId, oppgaveRequest)
    }

    fun opprettBehandleUnderkjentVedtakOppgave(
        behandlingId: UUID,
        tilordnetSaksbehandler: String,
        idempotensUuid: UUID,
    ) {
        logger.info("Oppretter behandle underkjent vedtak oppgave for behandling=$behandlingId")

        val fagsak = hentFagsakForBehandling(behandlingId)
        val fagsakPerson = fagsakPersonRepository.findByIdOrNull(fagsak.fagsakPersonId) ?: throw IllegalStateException("Finner ikke fagsakPerson")
        val personident = fagsakPerson.aktivIdent()
        val gosysOppgave = hentGosysOppgave(behandlingId)

        val oppgaveRequest =
            LagOppgaveRequest(
                personident = personident.ident,
                saksreferanse = fagsak.eksternId.toString(),
                prioritet = OppgavePrioritet.NORM,
                tema = Tema.GRU,
                behandlingstema = fagsak.stønadstype.tilBehandlingstema(),
                fristFerdigstillelse = OppgaveUtil.lagFristForOppgave().format(DateTimeFormatter.ISO_DATE),
                aktivDato = LocalDate.now().format(DateTimeFormatter.ISO_DATE),
                oppgavetype = OppgavetypeGRU.BEH_SAK,
                beskrivelse = "Behandle underkjent vedtak for behandling=$behandlingId",
                tilordnetRessurs = tilordnetSaksbehandler,
                behandlesAvApplikasjon = "grunn-og-hjelpestonad",
                tildeltEnhetsnr = gosysOppgave.tildeltEnhetsnr ?: throw IllegalStateException("Oppgave mangler tildeltEnhetsnr"),
                uuid = idempotensUuid,
            )

        opprettOgLagreOppgave(behandlingId, oppgaveRequest)
    }

    fun opprettVurderKonsekvensForYtelseOppgave(
        behandlingId: UUID,
        idempotensUuid: UUID,
    ) {
        logger.info("Oppretter vurder konsekvens for ytelse oppgave for behandling=$behandlingId")

        val fagsak = hentFagsakForBehandling(behandlingId)
        val fagsakPerson = fagsakPersonRepository.findByIdOrNull(fagsak.fagsakPersonId) ?: throw IllegalStateException("Finner ikke fagsakPerson")
        val personident = fagsakPerson.aktivIdent()

        val oppgaveRequest =
            LagOppgaveRequest(
                personident = personident.ident,
                saksreferanse = fagsak.eksternId.toString(),
                prioritet = OppgavePrioritet.NORM,
                tema = Tema.GRU,
                behandlingstema = fagsak.stønadstype.tilBehandlingstema(),
                fristFerdigstillelse = OppgaveUtil.lagFristForOppgave().format(DateTimeFormatter.ISO_DATE),
                aktivDato = LocalDate.now().format(DateTimeFormatter.ISO_DATE),
                oppgavetype = OppgavetypeGRU.VUR_KONS_YTE,
                beskrivelse = "Bruker har fått registrert institusjonsopphold",
                tilordnetRessurs = null,
                behandlesAvApplikasjon = "grunn-og-hjelpestonad",
                tildeltEnhetsnr = null,
                uuid = idempotensUuid,
            )

        opprettOgLagreOppgave(behandlingId, oppgaveRequest)
    }

    private fun opprettOgLagreOppgave(
        behandlingId: UUID,
        oppgaveRequest: LagOppgaveRequest,
    ) {
        val oppgave = oppgaveClient.opprettOppgaveM2M(oppgaveRequest)
        oppgaveRepository.insert(
            Oppgave(
                behandlingId = behandlingId,
                gsakOppgaveId = oppgave.id ?: throw IllegalStateException("Oppgave-respons mangler id"),
                type = oppgaveRequest.oppgavetype.name,
            ),
        )
    }

    fun hentOppgaveForBehandling(behandlingId: UUID): Oppgave? =
        oppgaveRepository.finnSisteOppgaveForBehandling(
            behandlingId = behandlingId,
            types = listOf(OppgavetypeGRU.BEH_SAK.name, OppgavetypeGRU.BEH_VED.name),
        )

    fun ferdigstillOppgaveForType(
        behandlingId: UUID,
        oppgavetype: OppgavetypeGRU,
    ) {
        logger.info("Ferdigstiller oppgave av type=${oppgavetype.name} for behandling=$behandlingId")

        val oppgave =
            oppgaveRepository.findByBehandlingIdAndType(
                behandlingId = behandlingId,
                type = oppgavetype.name,
            ) ?: throw IllegalStateException("Finner ikke oppgave av type=${oppgavetype.name} for behandling=$behandlingId")

        val gosysOppgave = oppgaveClient.hentOppgaveM2M(oppgave.gsakOppgaveId)
        val versjon = gosysOppgave.versjon ?: throw IllegalStateException("Oppgave mangler versjon")

        oppgaveClient.ferdigstillOppgave(
            oppgaveId = oppgave.gsakOppgaveId,
            versjon = versjon,
        )
    }

    fun hentAktivOppgavetype(behandlingId: UUID): OppgavetypeGRU {
        val oppgave =
            hentOppgaveForBehandling(behandlingId)
                ?: throw IllegalStateException("Finner ikke oppgave for behandling=$behandlingId")
        return OppgavetypeGRU.valueOf(oppgave.type)
    }

    private fun hentGosysOppgave(behandlingId: UUID): OppgaveDto {
        val oppgave =
            hentOppgaveForBehandling(behandlingId)
                ?: throw IllegalStateException("Finner ikke oppgave for behandling=$behandlingId")
        return oppgaveClient.hentOppgaveM2M(oppgave.gsakOppgaveId)
    }

    private fun hentFagsakForBehandling(behandlingId: UUID): Fagsak {
        val behandling =
            behandlingService.hentBehandling(behandlingId)
                ?: throw IllegalStateException("Finner ikke behandling med id=$behandlingId")

        return fagsakRepository.findByIdOrNull(behandling.fagsakId)
            ?: throw IllegalStateException("Finner ikke fagsak for behandling=$behandlingId")
    }
}

private fun lagOpprettBehandleSakOppgaveRequest(
    personident: Personident,
    fagsak: Fagsak,
    behandling: Behandling,
    saksbehandler: String,
    tildeltEnhetsnr: String,
    idempotensUuid: UUID,
): LagOppgaveRequest =
    LagOppgaveRequest(
        personident = personident.ident,
        saksreferanse = fagsak.eksternId.toString(), // TODO sjekk om dette burde være "behandling-eksternid"?
        prioritet = OppgavePrioritet.NORM,
        tema = Tema.GRU,
        behandlingstema = fagsak.stønadstype.tilBehandlingstema(),
        fristFerdigstillelse = OppgaveUtil.lagFristForOppgave().format(DateTimeFormatter.ISO_DATE),
        aktivDato = LocalDate.now().format(DateTimeFormatter.ISO_DATE),
        oppgavetype = OppgavetypeGRU.BEH_SAK,
        beskrivelse = "Behandle sak for behandling=${behandling.id}-${fagsak.stønadstype.name}",
        tilordnetRessurs = saksbehandler,
        behandlesAvApplikasjon = "grunn-og-hjelpestonad", // Kan kun feilregistreres av saksbehandler i gosys? Må ferdigstilles av applikasjon?
        tildeltEnhetsnr = tildeltEnhetsnr,
        uuid = idempotensUuid,
    )

fun StønadType.tilBehandlingstema(): String =
    when (this) {
        StønadType.GRUNNSTØNAD -> "ab0132"
        StønadType.HJELPESTØNAD -> "ab0138"
    }

fun FagsakPerson.aktivIdent(): Personident =
    this.identer.maxByOrNull { it.sporbar.endret.endretTid }
        ?: throw IllegalStateException("FagsakPerson har ingen identer")

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class OppgaveDto(
    val id: Long? = null,
    val identer: List<OppgavePersonident>? = null,
    val tildeltEnhetsnr: String? = null,
    val endretAvEnhetsnr: String? = null,
    val opprettetAvEnhetsnr: String? = null,
    val journalpostId: String? = null,
    val journalpostkilde: String? = null,
    val behandlesAvApplikasjon: String? = null,
    val saksreferanse: String? = null,
    val samhandlernr: String? = null,
    @field:Pattern(regexp = "[0-9]{13}")
    val aktoerId: String? = null,
    @field:Pattern(regexp = "[0-9]{11,13}")
    val personident: String? = null,
    val orgnr: String? = null,
    val tilordnetRessurs: String? = null,
    val beskrivelse: String? = null,
    val temagruppe: String? = null,
    val tema: Tema,
    val behandlingstema: String? = null,
    val oppgavetype: String,
    val behandlingstype: String? = null,
    val versjon: Int? = null,
    val mappeId: Long? = null,
    val fristFerdigstillelse: String? = null,
    val aktivDato: String? = null,
    val opprettetTidspunkt: String? = null,
    val opprettetAv: String? = null,
    val endretAv: String? = null,
    val ferdigstiltTidspunkt: String? = null,
    val endretTidspunkt: String? = null,
    val prioritet: OppgavePrioritet? = null,
    val status: StatusEnum? = null,
    private var metadata: MutableMap<String, String>? = null,
)

enum class StatusEnum {
    OPPRETTET,
    AAPNET,
    UNDER_BEHANDLING,
    FERDIGSTILT,
    FEILREGISTRERT,
}

enum class OppgavePrioritet {
    HOY,
    NORM,
    LAV,
}

enum class OppgavetypeGRU(
    val term: String,
) {
    BEH_SAK(
        term = "Behandle sak",
    ),
    BEH_VED(
        term = "Behandle vedtak",
    ),
    VURD_HENV(
        term = "Vurder henvendelse",
    ),
    VUR_KONS_YTE(
        term = "Vurder konsekvens for ytelse",
    ),
    KONT_BRUK(
        term = "Kontakt bruker",
    ),
    BEH_SED(
        term = "Behandle SED",
    ),
    FREM(
        term = "Fremlegg",
    ),
    VUR(
        term = "Vurder dokument",
    ),
}

data class OppgavePersonident(
    val ident: String?,
    val gruppe: IdentGruppe?,
)

enum class IdentGruppe {
    AKTOERID,
    FOLKEREGISTERIDENT,
    NPID,
    ORGNR,
    SAMHANDLERNR,
}

enum class Tema {
    GRU,
}
