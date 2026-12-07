package no.nav.grunn.og.hjelpestonad.behandling

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt.IverksettingTaskData
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/** Siste steg i iverksettingen. Setter behandlingen til `FERDIGSTILT` når alle tidligere steg er fullført. */
@Service
class FerdigstillBehandlingTask(
    private val behandlingService: BehandlingService,
) : TaskStep<IverksettingTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<IverksettingTaskData>) {
        val behandlingId = kontekst.payload.behandlingId
        behandlingService.oppdaterBehandlingStatus(behandlingId, BehandlingStatus.FERDIGSTILT)
        logger.info("Behandling={} er ferdigstilt", behandlingId)
    }

    companion object {
        val TYPE = lagTaskType<IverksettingTaskData>("ferdigstillBehandling")
    }
}
