package no.nav.grunn.og.hjelpestonad.hendelser.inst2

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
 * Håndterer en INST2-hendelse for én fagsak. Oppretter vurder konsekvens-oppgaven med
 * [VurderKonsekvensForYtelseOppgaveService] og en UUID fra tasken.
 */
@Service
class HåndterInst2HendelseTask(
    private val vurderKonsekvensForYtelseOppgaveService: VurderKonsekvensForYtelseOppgaveService,
) : TaskStep<HåndterInst2HendelseTaskData> {
    override val type = TYPE
    override val retry = lagEksponentiellBackoffPolicy()

    override fun utfor(kontekst: TaskKontekst<HåndterInst2HendelseTaskData>) {
        vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
            fagsakId = kontekst.payload.fagsakId,
            publiseringsmåned = kontekst.payload.publiseringsmåned,
            beskrivelse = OPPGAVEBESKRIVELSE,
            idempotensUuid = kontekst.idempotensUuid(),
        )
    }

    companion object {
        val TYPE = lagTaskType<HåndterInst2HendelseTaskData>("HåndterInst2HendelseTask")
        const val OPPGAVEBESKRIVELSE = "Bruker har fått registrert institusjonsopphold"
    }
}

data class HåndterInst2HendelseTaskData(
    val hendelseId: Long,
    val fagsakId: UUID,
    val publiseringsmåned: YearMonth,
)
