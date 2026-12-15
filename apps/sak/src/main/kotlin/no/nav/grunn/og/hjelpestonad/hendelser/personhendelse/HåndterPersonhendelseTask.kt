package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.hendelser.VurderKonsekvensForYtelseOppgaveService
import no.nav.grunn.og.hjelpestonad.task.idempotensUuid
import no.nav.grunn.og.hjelpestonad.task.lagEksponentiellBackoffPolicy
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import java.time.YearMonth
import java.util.UUID

/**
 * Håndterer en personhendelse fra PDL for én fagsak. For dødsfall oppretter den vurder konsekvens-oppgaven med
 * [VurderKonsekvensForYtelseOppgaveService] og en UUID fra tasken. Alle endringstyper gir samme oppgave, se ADR-0024.
 */
@Service
class HåndterPersonhendelseTask(
    private val vurderKonsekvensForYtelseOppgaveService: VurderKonsekvensForYtelseOppgaveService,
) : TaskStep<HåndterPersonhendelseTaskData> {
    override val type = TYPE
    override val retry = lagEksponentiellBackoffPolicy()

    override fun utfor(kontekst: TaskKontekst<HåndterPersonhendelseTaskData>) {
        when (kontekst.payload.personhendelsetype) {
            Personhendelsetype.DØDSFALL -> {
                vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
                    fagsakId = kontekst.payload.fagsakId,
                    publiseringsmåned = kontekst.payload.publiseringsmåned,
                    beskrivelse = OPPGAVEBESKRIVELSE_DØDSFALL,
                    idempotensUuid = kontekst.idempotensUuid(),
                )
            }
        }
    }

    companion object {
        val TYPE = lagTaskType<HåndterPersonhendelseTaskData>("HåndterPersonhendelseTask")
        const val OPPGAVEBESKRIVELSE_DØDSFALL = "Bruker har fått endret opplysning om dødsfall i PDL"
    }
}

data class HåndterPersonhendelseTaskData(
    val hendelseId: String,
    val fagsakId: UUID,
    val personhendelsetype: Personhendelsetype,
    val publiseringsmåned: YearMonth,
)
