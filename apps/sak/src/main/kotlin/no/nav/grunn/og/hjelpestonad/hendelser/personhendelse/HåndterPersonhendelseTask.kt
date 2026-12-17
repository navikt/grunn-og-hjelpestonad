package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.hendelser.VurderKonsekvensForYtelseOppgaveService
import no.nav.grunn.og.hjelpestonad.pdl.PdlService
import no.nav.grunn.og.hjelpestonad.task.idempotensUuid
import no.nav.grunn.og.hjelpestonad.task.lagEksponentiellBackoffPolicy
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Håndterer en personhendelse fra PDL for én fagsak. Tasken kjører en stund etter hendelsen, så korrigeringer og
 * annulleringer rekker å komme. For dødsfall hentes gjeldende dødsfall fra PDL. Er personen ikke lenger registrert som
 * død, lages ingen oppgave. Mangler dødsdatoen, legges en ny task i kø [VENTETID_NÅR_DØDSDATO_MANGLER] fram, uten
 * grense for antall forsøk. Ellers oppretter den vurder konsekvens-oppgaven med [VurderKonsekvensForYtelseOppgaveService],
 * med dødsdatoen fra PDL og en UUID fra tasken. Se ADR-0024.
 */
@Service
class HåndterPersonhendelseTask(
    private val fagsakService: FagsakService,
    private val pdlService: PdlService,
    private val vurderKonsekvensForYtelseOppgaveService: VurderKonsekvensForYtelseOppgaveService,
) : TaskStep<HåndterPersonhendelseTaskData> {
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    override val type = TYPE
    override val retry = lagEksponentiellBackoffPolicy()

    override fun utfor(kontekst: TaskKontekst<HåndterPersonhendelseTaskData>) {
        when (kontekst.payload.personhendelsetype) {
            Personhendelsetype.DØDSFALL -> håndterDødsfall(kontekst)
        }
    }

    private fun håndterDødsfall(kontekst: TaskKontekst<HåndterPersonhendelseTaskData>) {
        val aktivIdent = fagsakService.hentAktivIdent(fagsakId = kontekst.payload.fagsakId)
        val gjeldendeDødsfall = pdlService.hentGjeldendeDødsfallMedMaskinToken(personident = aktivIdent).firstOrNull()
        if (gjeldendeDødsfall == null) {
            secureLogger.info(
                "Oppretter ikke vurder konsekvens-oppgave for dødsfall på fagsak={}, hendelseId={}: Personen er ikke registrert som død i PDL.",
                kontekst.payload.fagsakId,
                kontekst.payload.hendelseId,
            )
            return
        }

        val dødsdato = gjeldendeDødsfall.dødsdato
        if (dødsdato == null) {
            val nyTaskId =
                kontekst.opprettNesteTask(
                    type = TYPE,
                    payload = kontekst.payload,
                    triggerTid = Instant.now().plus(VENTETID_NÅR_DØDSDATO_MANGLER),
                )
            secureLogger.info(
                "Dødsfallet på fagsak={}, hendelseId={} mangler dødsdato i PDL. Prøver igjen i ny task={}.",
                kontekst.payload.fagsakId,
                kontekst.payload.hendelseId,
                nyTaskId,
            )
            return
        }

        vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
            fagsakId = kontekst.payload.fagsakId,
            dødsdato = dødsdato,
            beskrivelse = OPPGAVEBESKRIVELSE_DØDSFALL,
            idempotensUuid = kontekst.idempotensUuid(),
        )
    }

    companion object {
        val TYPE = lagTaskType<HåndterPersonhendelseTaskData>("HåndterPersonhendelseTask")
        val VENTETID_NÅR_DØDSDATO_MANGLER: Duration = Duration.ofDays(1)
        const val OPPGAVEBESKRIVELSE_DØDSFALL = "Bruker har fått endret opplysning om dødsfall i PDL"
    }
}

data class HåndterPersonhendelseTaskData(
    val hendelseId: String,
    val fagsakId: UUID,
    val personhendelsetype: Personhendelsetype,
)
