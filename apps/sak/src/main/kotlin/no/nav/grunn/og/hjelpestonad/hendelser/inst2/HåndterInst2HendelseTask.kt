package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.oppdrag.UtbetalingsoppdragService
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveService
import no.nav.grunn.og.hjelpestonad.task.idempotensUuid
import no.nav.grunn.og.hjelpestonad.task.lagEksponentiellBackoffPolicy
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.YearMonth
import java.util.UUID

/**
 * Håndterer en INST2-hendelse for én fagsak. Velger behandlingen med [Inst2HendelseRegler.finnSistOpprettedeÅpneBehandling] og
 * [Inst2HendelseRegler.harLøpendeYtelse], og oppretter vurder konsekvens-oppgaven med en UUID fra tasken.
 */
@Service
class HåndterInst2HendelseTask(
    private val behandlingService: BehandlingService,
    private val utbetalingsoppdragService: UtbetalingsoppdragService,
    private val oppgaveService: OppgaveService,
) : TaskStep<HåndterInst2HendelseTaskData> {
    override val type = TYPE
    override val retry = lagEksponentiellBackoffPolicy()
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    /**
     * Åpen behandling går foran løpende ytelse, se ADR-0022. Har fagsaken en åpen behandling, hentes verken siste
     * iverksatte behandling eller andelene.
     */
    override fun utfor(kontekst: TaskKontekst<HåndterInst2HendelseTaskData>) {
        val håndterInst2HendelseTaskData = kontekst.payload
        val fagsakId = håndterInst2HendelseTaskData.fagsakId

        val sistOpprettedeÅpneBehandling =
            Inst2HendelseRegler.finnSistOpprettedeÅpneBehandling(
                behandlingerPåFagsaken = behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId),
            )
        if (sistOpprettedeÅpneBehandling != null) {
            opprettVurderKonsekvensOppgave(behandling = sistOpprettedeÅpneBehandling, kontekst = kontekst)
            return
        }

        val sisteIverksatteBehandling = behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId)
        if (sisteIverksatteBehandling == null) {
            secureLogger.info(
                "Oppretter ikke vurder konsekvens-oppgave for inst2-hendelse på fagsak={}: Fagsaken har ingen åpen behandling og ingen iverksatt behandling.",
                fagsakId,
            )
            return
        }

        val utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsoppdragService.hentUtbetalingsandeler(sisteIverksatteBehandling.id)
        if (!Inst2HendelseRegler.harLøpendeYtelse(
                utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsandelerFraSisteIverksatteBehandling,
                publiseringsmåned = håndterInst2HendelseTaskData.publiseringsmåned,
            )
        ) {
            secureLogger.info(
                "Oppretter ikke vurder konsekvens-oppgave for inst2-hendelse på fagsak={}: Siste iverksatte behandling har ingen utbetalingsandel som er løpende.",
                fagsakId,
            )
            return
        }

        opprettVurderKonsekvensOppgave(behandling = sisteIverksatteBehandling, kontekst = kontekst)
    }

    private fun opprettVurderKonsekvensOppgave(
        behandling: Behandling,
        kontekst: TaskKontekst<HåndterInst2HendelseTaskData>,
    ) {
        oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
            behandlingId = behandling.id,
            idempotensUuid = kontekst.idempotensUuid(),
        )
    }

    companion object {
        val TYPE = lagTaskType<HåndterInst2HendelseTaskData>("HåndterInst2HendelseTask")
    }
}

data class HåndterInst2HendelseTaskData(
    val hendelseId: Long,
    val fagsakId: UUID,
    val publiseringsmåned: YearMonth,
)
